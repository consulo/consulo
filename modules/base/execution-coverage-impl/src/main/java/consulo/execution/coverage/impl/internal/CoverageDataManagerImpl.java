package consulo.execution.coverage.impl.internal;

import consulo.execution.coverage.data.CoverageUnit;
import consulo.execution.coverage.data.LineStatus;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageLineImpl;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.data.CoverageProjectDataImpl;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.event.EditorFactoryEvent;
import consulo.codeEditor.event.EditorFactoryListener;
import consulo.colorScheme.event.EditorColorsListener;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.container.boot.ContainerPathManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.execution.configuration.RunnerSettings;
import consulo.execution.coverage.*;
import consulo.execution.coverage.impl.internal.view.CoverageViewManagerImpl;
import consulo.execution.coverage.impl.internal.view.CoverageViewSuiteListener;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.TextEditor;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.localize.CommonLocalize;
import consulo.process.ProcessHandler;
import consulo.process.event.ProcessEvent;
import consulo.process.event.ProcessListener;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.project.event.ProjectManagerListener;
import consulo.project.ui.view.ProjectView;
import consulo.ui.Component;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxRemember;
import consulo.ui.MessageBoxes;
import consulo.ui.MessageButtonRole;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.util.Alarm;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.Lists;
import consulo.util.io.FileUtil;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * @author ven
 */
@Singleton
@State(name = "CoverageDataManager", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
@ServiceImpl
public class CoverageDataManagerImpl extends CoverageDataManager implements PersistentStateComponent<CoverageDataManagerState> {
    private static final LocalizeValue REPLACE_ACTIVE_SUITES = ExecutionCoverageLocalize.coverageReplaceActiveSuites();
    private static final LocalizeValue ADD_TO_ACTIVE_SUITES = ExecutionCoverageLocalize.coverageAddToActiveSuites();
    private static final LocalizeValue DO_NOT_APPLY_COLLECTED_COVERAGE = ExecutionCoverageLocalize.coverageDoNotApplyCollectedCoverage();

    private final List<CoverageSuiteListener> myListeners = Lists.newLockFreeCopyOnWriteList();
    private static final Logger LOG = Logger.getInstance(CoverageDataManagerImpl.class);

    public static final String DELETE_DATA_QUESTION_ID = "coverage.delete.data";
    private final Project myProject;
    private final Set<CoverageSuite> myCoverageSuites = ConcurrentHashMap.newKeySet();
    private boolean myIsProjectClosing = false;

    private final Object myLock = new Object();
    private boolean mySubCoverageIsActive;

    @Override
    public CoverageSuitesBundle getCurrentSuitesBundle() {
        return myCurrentSuitesBundle;
    }

    private CoverageSuitesBundle myCurrentSuitesBundle;

    private final Object ANNOTATORS_LOCK = new Object();
    private final Map<Editor, SrcFileAnnotator> myAnnotators = new HashMap<>();

    @Inject
    public CoverageDataManagerImpl(Project project) {
        myProject = project;
        if (project.isDefault()) {
            return;
        }

        project.getMessageBus().connect().subscribe(EditorColorsListener.class, scheme -> chooseSuitesBundle(myCurrentSuitesBundle));

        EditorFactory.getInstance().addEditorFactoryListener(new CoverageEditorFactoryListener(), myProject);
        ProjectManagerListener projectManagerListener = new ProjectManagerListener() {
            @Override
            public void projectClosing(Project project) {
                synchronized (myLock) {
                    myIsProjectClosing = true;
                }
            }
        };
        ProjectManager.getInstance().addProjectManagerListener(myProject, projectManagerListener);

        addSuiteListener(new CoverageViewSuiteListener(this, myProject), myProject);
        addSuiteListener(new CoverageReportWatcher(this, myProject), myProject);
    }

    @Override
    public void loadState(CoverageDataManagerState state) {
        for (CoverageSuiteState suiteState : state.suites) {
            CoverageRunner coverageRunner = CoverageRunner.findById(suiteState.runner);
            // the plugin of the runner is gone
            if (coverageRunner == null) {
                continue;
            }

            CoverageSuite suite = myProject.getApplication().getExtensionPoint(CoverageEngine.class).computeSafeIfAny(
                engine -> coverageRunner.acceptsCoverageEngine(engine) ? engine.createEmptyCoverageSuite(coverageRunner) : null
            );
            if (suite != null) {
                if (suite instanceof BaseCoverageSuite baseSuite) {
                    baseSuite.setProject(myProject);
                }
                suite.loadState(suiteState);
                myCoverageSuites.add(suite);
            }
        }
    }

    @Override
    public CoverageDataManagerState getState() {
        CoverageDataManagerState state = new CoverageDataManagerState();
        for (CoverageSuite suite : myCoverageSuites) {
            CoverageSuiteState suiteState = new CoverageSuiteState();
            suite.saveState(suiteState);
            state.suites.add(suiteState);
        }
        return state;
    }

    @Override
    @RequiredUIAccess
    public CoverageSuite addCoverageSuite(
        String name,
        CoverageFileProvider fileProvider,
        String[] filters,
        long lastCoverageTimeStamp,
        @Nullable String suiteToMergeWith,
        CoverageRunner coverageRunner,
        boolean collectLineInfo,
        boolean tracingEnabled
    ) {
        CoverageSuite suite = createCoverageSuite(
            coverageRunner,
            name,
            fileProvider,
            filters,
            lastCoverageTimeStamp,
            suiteToMergeWith,
            collectLineInfo,
            tracingEnabled
        );
        if (suiteToMergeWith == null || !name.equals(suiteToMergeWith)) {
            removeReplacedSuite(suite);
        }
        myCoverageSuites.remove(suite); // remove previous instance
        myCoverageSuites.add(suite); // add new instance
        return suite;
    }

    @Override
    public CoverageSuite addExternalCoverageSuite(
        String selectedFileName,
        long timeStamp,
        CoverageRunner coverageRunner,
        CoverageFileProvider fileProvider
    ) {
        CoverageSuite suite = createCoverageSuite(
            coverageRunner,
            selectedFileName,
            fileProvider,
            ArrayUtil.EMPTY_STRING_ARRAY,
            timeStamp,
            null,
            false,
            false
        );
        // the same file may be opened again after it was changed
        myCoverageSuites.remove(suite);
        myCoverageSuites.add(suite);
        return suite;
    }

    @Override
    @RequiredUIAccess
    public CoverageSuite addCoverageSuite(CoverageEnabledConfiguration config) {
        String name = config.getName() + " Coverage Results";
        String covFilePath = config.getCoverageFilePath();
        assert covFilePath != null; // Shouldn't be null here!

        CoverageRunner coverageRunner = config.getCoverageRunner();
        LOG.assertTrue(coverageRunner != null, "Coverage runner id = " + config.getRunnerId());

        DefaultCoverageFileProvider fileProvider = new DefaultCoverageFileProvider(new File(covFilePath));
        CoverageSuite suite = createCoverageSuite(config, name, coverageRunner, fileProvider);

        // remove previous instance
        removeReplacedSuite(suite);

        // add new instance
        myCoverageSuites.add(suite);
        return suite;
    }

    @Override
    public void removeCoverageSuite(CoverageSuite suite) {
        removeCoverageSuite(suite, null);
    }

    /**
     * The suite is gone at once. A data file outside of the caches is deleted only if the user agrees to that.
     *
     * @param parent what the question is shown over, the window of the project if null
     */
    public void removeCoverageSuite(CoverageSuite suite, @Nullable Component parent) {
        String fileName = suite.getCoverageDataFileName();
        boolean deleteTraces = suite.isTracingEnabled();
        if (isCachedData(fileName)) {
            deleteCachedCoverage(fileName, deleteTraces);
        }
        else if (new File(fileName).exists()) {
            myProject.getUIAccess().giveIfNeed(() -> askToDeleteData(fileName, deleteTraces, parent));
        }
        forgetSuite(suite);
    }

    /**
     * Drops a suite another one takes the place of, a data file of the user is left to be overwritten.
     */
    private void removeReplacedSuite(CoverageSuite suite) {
        String fileName = suite.getCoverageDataFileName();
        if (isCachedData(fileName)) {
            deleteCachedCoverage(fileName, suite.isTracingEnabled());
        }
        forgetSuite(suite);
    }

    static boolean isCachedData(String fileName) {
        return FileUtil.isAncestor(ContainerPathManager.get().getSystemPath(), fileName, false);
    }

    @RequiredUIAccess
    private void askToDeleteData(String fileName, boolean deleteTraces, @Nullable Component parent) {
        LocalizeValue message = deleteTraces
            ? ExecutionCoverageLocalize.dialogMessageWouldYouLikeToDeleteFileAndTracesOnDisk(
                fileName,
                getTracesDirectory(fileName).getName()
            )
            : ExecutionCoverageLocalize.dialogMessageWouldYouLikeToDeleteFileOnDisk(fileName);
        MessageBoxBuilder<Boolean> question = MessageBoxes.yesNo()
            .id(DELETE_DATA_QUESTION_ID)
            .asWarning()
            .title(CommonLocalize.titleWarning())
            .text(message);
        CompletableFuture<Boolean> answer = parent == null ? question.showAsync(myProject) : question.showAsync(parent);
        answer.whenComplete((delete, error) -> {
            if (Boolean.TRUE.equals(delete)) {
                deleteCachedCoverage(fileName, deleteTraces);
            }
        });
    }

    private void forgetSuite(CoverageSuite suite) {
        myCoverageSuites.remove(suite);
        if (myCurrentSuitesBundle != null && myCurrentSuitesBundle.contains(suite)) {
            CoverageSuite[] suites = myCurrentSuitesBundle.getSuites();
            suites = ArrayUtil.remove(suites, suite);
            chooseSuitesBundle(suites.length > 0 ? new CoverageSuitesBundle(suites) : null);
        }
    }

    private void deleteCachedCoverage(String coverageDataFileName, boolean deleteTraces) {
        FileUtil.delete(new File(coverageDataFileName));
        if (deleteTraces) {
            FileUtil.delete(getTracesDirectory(coverageDataFileName));
        }
    }

    @Override
    public CoverageSuite[] getSuites() {
        return myCoverageSuites.toArray(new CoverageSuite[myCoverageSuites.size()]);
    }

    @Override
    public void chooseSuitesBundle(CoverageSuitesBundle suite) {
        if (myCurrentSuitesBundle == suite && suite == null) {
            return;
        }

        LOG.assertTrue(!myProject.isDefault());

        fireBeforeSuiteChosen();

        mySubCoverageIsActive = false;
        if (myCurrentSuitesBundle != null) {
            myCurrentSuitesBundle.getCoverageEngine().getCoverageAnnotator(myProject).onSuiteChosen(suite);
        }

        myCurrentSuitesBundle = suite;
        disposeAnnotators();

        if (suite == null) {
            triggerPresentationUpdate();
            return;
        }

        for (CoverageSuite coverageSuite : myCurrentSuitesBundle.getSuites()) {
            boolean suiteFileExists = coverageSuite.getCoverageDataFileProvider().ensureFileExists();
            if (!suiteFileExists) {
                chooseSuitesBundle(null);
                return;
            }
        }

        renewCoverageData(suite);

        fireAfterSuiteChosen();
    }

    @Override
    public void coverageGathered(CoverageSuite suite) {
        myProject.getApplication().invokeLater(() -> {
            if (myProject.isDisposed()) {
                return;
            }
            CoverageSuitesBundle currentBundle = myCurrentSuitesBundle;
            if (currentBundle == null) {
                chooseSuitesBundle(new CoverageSuitesBundle(suite));
                return;
            }
            // suites of different engines cannot be shown together
            boolean canAdd = currentBundle.getCoverageEngine() == suite.getCoverageEngine();
            askHowToApply(suite, canAdd).whenCompleteAsync(
                (option, throwable) -> {
                    if (throwable != null || option == null || myProject.isDisposed()) {
                        return;
                    }
                    applySuite(suite, option);
                },
                UIAccess.current()
            );
        });
    }

    @RequiredUIAccess
    private void applySuite(CoverageSuite suite, int option) {
        if (option == CoverageOptionsProvider.REPLACE_SUITE) {
            chooseSuitesBundle(new CoverageSuitesBundle(suite));
        }
        else if (option == CoverageOptionsProvider.ADD_SUITE) {
            CoverageSuitesBundle bundle = myCurrentSuitesBundle;
            // the active suite may be closed, or replaced, while the question was shown
            chooseSuitesBundle(
                bundle != null && bundle.getCoverageEngine() == suite.getCoverageEngine()
                    ? new CoverageSuitesBundle(ArrayUtil.append(bundle.getSuites(), suite))
                    : new CoverageSuitesBundle(suite)
            );
        }
    }

    @RequiredUIAccess
    private CompletableFuture<Integer> askHowToApply(CoverageSuite suite, boolean canAdd) {
        CoverageOptionsProvider options = CoverageOptionsProvider.getInstance(myProject);
        MessageBoxBuilder<Integer> builder = MessageBoxBuilder.<Integer>create()
            .id("coverage.apply.suite")
            .asQuestion()
            .title(CodeInsightLocalize.codeCoverage())
            .text(CodeInsightLocalize.displayCoveragePrompt(suite.getPresentableName()))
            .button(MessageButtonRole.YES, REPLACE_ACTIVE_SUITES, CoverageOptionsProvider.REPLACE_SUITE);
        if (canAdd) {
            builder.button(MessageButtonRole.NO, ADD_TO_ACTIVE_SUITES, CoverageOptionsProvider.ADD_SUITE);
        }
        return builder.asDefaultButton()
            .button(MessageButtonRole.CANCEL, DO_NOT_APPLY_COLLECTED_COVERAGE, CoverageOptionsProvider.IGNORE_SUITE)
            .asExitButton()
            .remember(new MessageBoxRemember<>() {
                @Override
                public void setValue(Integer value) {
                    options.setOptionsToReplace(value);
                }

                @Override
                public @Nullable Integer getValue() {
                    int option = options.getOptionToReplace();
                    return switch (option) {
                        case CoverageOptionsProvider.REPLACE_SUITE, CoverageOptionsProvider.IGNORE_SUITE -> option;
                        case CoverageOptionsProvider.ADD_SUITE -> canAdd ? option : null;
                        default -> null;
                    };
                }

                @Override
                public LocalizeValue getMessageText() {
                    return CommonLocalize.dialogOptionsDoNotShow();
                }
            })
            .showAsync(myProject);
    }

    @Override
    public void triggerPresentationUpdate() {
        renewInformationInEditors();
        myProject.getUIAccess().giveIfNeed(() -> {
            if (myProject.isDisposed()) {
                return;
            }
            CoverageViewManagerImpl.getInstance(myProject).updateView();
            ProjectView projectView = myProject.getInstanceIfCreated(ProjectView.class);
            if (projectView != null) {
                projectView.refresh();
            }
        });
    }

    @Override
    public void attachToProcess(
        ProcessHandler handler,
        RunConfigurationBase configuration,
        RunnerSettings runnerSettings
    ) {
        handler.addProcessListener(new ProcessListener() {
            @Override
            public void processTerminated(ProcessEvent event) {
                processGatheredCoverage(configuration, runnerSettings);
            }
        });
    }

    @Override
    public void processGatheredCoverage(RunConfigurationBase configuration, RunnerSettings runnerSettings) {
        if (runnerSettings instanceof CoverageRunnerData) {
            processGatheredCoverage(configuration);
        }
    }

    public static void processGatheredCoverage(RunConfigurationBase configuration) {
        Project project = configuration.getProject();
        if (project.isDisposed()) {
            return;
        }
        CoverageDataManager coverageDataManager = CoverageDataManager.getInstance(project);
        CoverageEnabledConfiguration coverageEnabledConfiguration = CoverageEnabledConfiguration.getOrCreate(configuration);
        //noinspection ConstantConditions
        CoverageSuite coverageSuite = coverageEnabledConfiguration.getCurrentCoverageSuite();
        if (coverageSuite != null) {
            ((BaseCoverageSuite) coverageSuite).setConfiguration(configuration);
            coverageDataManager.coverageGathered(coverageSuite);
        }
    }

    protected void renewCoverageData(CoverageSuitesBundle suite) {
        if (myCurrentSuitesBundle != null) {
            myCurrentSuitesBundle.getCoverageEngine().getCoverageAnnotator(myProject).renewCoverageData(suite, this);
        }
    }

    /**
     * Shows the data of the active suites which were read again.
     */
    @RequiredUIAccess
    void suitesReloaded(CoverageSuitesBundle bundle) {
        if (myCurrentSuitesBundle != bundle) {
            return;
        }
        mySubCoverageIsActive = false;
        bundle.restoreCoverageData();
        bundle.getAnnotator(myProject).onSuiteChosen(bundle);
        disposeAnnotators();
        renewCoverageData(bundle);
    }

    private void renewInformationInEditors() {
        FileEditorManager fileEditorManager = FileEditorManager.getInstance(myProject);
        VirtualFile[] openFiles = fileEditorManager.getOpenFiles();
        for (VirtualFile openFile : openFiles) {
            FileEditor[] allEditors = fileEditorManager.getAllEditors(openFile);
            applyInformationToEditor(allEditors, openFile);
        }
    }

    private void applyInformationToEditor(FileEditor[] editors, VirtualFile file) {
        PsiFile psiFile = doInReadActionIfProjectOpen(() -> PsiManager.getInstance(myProject).findFile(file));
        if (psiFile != null && myCurrentSuitesBundle != null && psiFile.isPhysical()) {
            CoverageEngine engine = myCurrentSuitesBundle.getCoverageEngine();
            if (!engine.coverageEditorHighlightingApplicableTo(psiFile)) {
                return;
            }

            for (FileEditor fileEditor : editors) {
                if (fileEditor instanceof TextEditor textEditor) {
                    Editor editor = textEditor.getEditor();
                    SrcFileAnnotator annotator;
                    synchronized (ANNOTATORS_LOCK) {
                        annotator = myAnnotators.remove(editor);
                    }
                    if (annotator != null) {
                        Disposer.dispose(annotator);
                    }
                    break;
                }
            }

            for (FileEditor fileEditor : editors) {
                if (fileEditor instanceof TextEditor textEditor) {
                    Editor editor = textEditor.getEditor();
                    SrcFileAnnotator annotator = getAnnotator(editor);
                    if (annotator == null) {
                        annotator = new SrcFileAnnotator(psiFile, editor);
                        synchronized (ANNOTATORS_LOCK) {
                            myAnnotators.put(editor, annotator);
                        }
                    }

                    if (myCurrentSuitesBundle != null && engine.acceptedByFilters(psiFile, myCurrentSuitesBundle)) {
                        annotator.showCoverageInformation(myCurrentSuitesBundle);
                    }
                }
            }
        }
    }

    @Override
    public <T> T doInReadActionIfProjectOpen(@RequiredReadAction Supplier<T> computation) {
        synchronized (myLock) {
            if (myIsProjectClosing) {
                return null;
            }
        }
        return myProject.getApplication().runReadAction(computation);
    }

    @Override
    public void selectSubCoverage(CoverageSuitesBundle suite, List<String> testNames) {
        suite.restoreCoverageData();
        CoverageProjectData data = suite.getCoverageData();
        if (data == null) {
            return;
        }
        mySubCoverageIsActive = true;
        Map<String, Set<Integer>> executionTrace = new HashMap<>();
        for (CoverageSuite coverageSuite : suite.getSuites()) {
            String fileName = coverageSuite.getCoverageDataFileName();
            File tracesDir = getTracesDirectory(fileName);
            for (String testName : testNames) {
                File file = new File(tracesDir, FileUtil.sanitizeFileName(testName) + ".tr");
                if (file.exists()) {
                    DataInputStream in = null;
                    try {
                        in = new DataInputStream(new FileInputStream(file));
                        int traceSize = in.readInt();
                        for (int i = 0; i < traceSize; i++) {
                            String className = in.readUTF();
                            int linesSize = in.readInt();
                            Set<Integer> lines = executionTrace.get(className);
                            if (lines == null) {
                                lines = new HashSet<>();
                                executionTrace.put(className, lines);
                            }
                            for (int l = 0; l < linesSize; l++) {
                                lines.add(in.readInt());
                            }
                        }
                    }
                    catch (Exception e) {
                        LOG.error(e);
                    }
                    finally {
                        try {
                            in.close();
                        }
                        catch (IOException e) {
                            LOG.error(e);
                        }
                    }
                }
            }
        }
        CoverageProjectData projectData = new CoverageProjectDataImpl();
        for (String className : executionTrace.keySet()) {
            CoverageUnit loadedClassData = projectData.getUnit(className);
            if (loadedClassData == null) {
                loadedClassData = projectData.getOrCreateUnit(className);
            }
            Set<Integer> lineNumbers = executionTrace.get(className);
            CoverageUnit oldData = data.getUnit(className);
            LOG.assertTrue(oldData != null, "missed className: \"" + className + "\"");
            List<CoverageLine> oldLines = oldData.getLines();
            LOG.assertTrue(oldLines != null);
            int maxNumber = oldLines.size();
            for (Integer lineNumber : lineNumbers) {
                if (lineNumber >= maxNumber) {
                    maxNumber = lineNumber + 1;
                }
            }
            List<CoverageLine> lines = new ArrayList<>(Collections.nCopies(maxNumber, (CoverageLine)null));
            for (Integer line : lineNumbers) {
                String methodSig = null;
                if (line < oldLines.size()) {
                    CoverageLine oldLineData = oldData.getLine(line);
                    if (oldLineData != null) {
                        methodSig = oldLineData.getMethodSignature();
                    }
                }
                CoverageLineImpl lineData = new CoverageLineImpl(line, methodSig);
                if (methodSig != null) {
                    loadedClassData.registerMethodSignature(lineData);
                }
                lineData.setStatus(LineStatus.COVERED);
                lines.set(line, lineData);
            }
            loadedClassData.setLines(lines);
        }
        suite.setCoverageData(projectData);
        renewCoverageData(suite);
    }

    private File getTracesDirectory(String fileName) {
        return new File(new File(fileName).getParentFile(), FileUtil.getNameWithoutExtension(new File(fileName)));
    }

    @Override
    public void restoreMergedCoverage(CoverageSuitesBundle suite) {
        mySubCoverageIsActive = false;
        suite.restoreCoverageData();
        renewCoverageData(suite);
    }

    @Override
    public void addSuiteListener(CoverageSuiteListener listener, Disposable parentDisposable) {
        myListeners.add(listener);
        Disposer.register(parentDisposable, () -> myListeners.remove(listener));
    }

    public void fireBeforeSuiteChosen() {
        for (CoverageSuiteListener listener : myListeners) {
            listener.beforeSuiteChosen();
        }
    }

    public void fireAfterSuiteChosen() {
        for (CoverageSuiteListener listener : myListeners) {
            listener.afterSuiteChosen();
        }
    }

    @Override
    public boolean isSubCoverageActive() {
        return mySubCoverageIsActive;
    }

    public @Nullable SrcFileAnnotator getAnnotator(Editor editor) {
        synchronized (ANNOTATORS_LOCK) {
            return myAnnotators.get(editor);
        }
    }

    public void disposeAnnotators() {
        synchronized (ANNOTATORS_LOCK) {
            for (SrcFileAnnotator annotator : myAnnotators.values()) {
                if (annotator != null) {
                    Disposer.dispose(annotator);
                }
            }
            myAnnotators.clear();
        }
    }

    private CoverageSuite createCoverageSuite(
        CoverageEnabledConfiguration config,
        String name,
        CoverageRunner coverageRunner,
        DefaultCoverageFileProvider fileProvider
    ) {
        CoverageSuite suite = myProject.getApplication().getExtensionPoint(CoverageEngine.class).computeSafeIfAny(
            engine -> coverageRunner.acceptsCoverageEngine(engine) && engine.isApplicableTo(config.getConfiguration())
                ? engine.createCoverageSuite(coverageRunner, name, fileProvider, config)
                : null
        );
        LOG.assertTrue(suite != null, "Cannot create coverage suite for runner: " + coverageRunner.getPresentableName());
        return suite;
    }

    private CoverageSuite createCoverageSuite(
        CoverageRunner coverageRunner,
        String name,
        CoverageFileProvider fileProvider,
        String[] filters,
        long lastCoverageTimeStamp,
        String suiteToMergeWith,
        boolean collectLineInfo,
        boolean tracingEnabled
    ) {
        CoverageSuite suite = myProject.getApplication().getExtensionPoint(CoverageEngine.class).computeSafeIfAny(
            engine -> coverageRunner.acceptsCoverageEngine(engine)
                ? engine.createCoverageSuite(
                coverageRunner,
                name,
                fileProvider,
                filters,
                lastCoverageTimeStamp,
                suiteToMergeWith,
                collectLineInfo,
                tracingEnabled,
                false,
                myProject
            )
                : null
        );
        LOG.assertTrue(suite != null, "Cannot create coverage suite for runner: " + coverageRunner.getPresentableName());
        return suite;
    }

    private class CoverageEditorFactoryListener implements EditorFactoryListener {
        private final Alarm myAlarm = new Alarm(Alarm.ThreadToUse.POOLED_THREAD, myProject);
        private final Map<Editor, Runnable> myCurrentEditors = new HashMap<>();

        @Override
        public void editorCreated(EditorFactoryEvent event) {
            synchronized (myLock) {
                if (myIsProjectClosing) {
                    return;
                }
            }

            Editor editor = event.getEditor();
            if (editor.getProject() != myProject) {
                return;
            }

            ReadAction.nonBlocking(() -> {
                    if (myProject.isDisposed()) {
                        return null;
                    }
                    PsiDocumentManager documentManager = PsiDocumentManager.getInstance(myProject);
                    Document document = editor.getDocument();
                    return documentManager.getPsiFile(document);
                })
                .expireWith(myProject)
                .finishOnUiThread(Application::getAnyModalityState, psiFile -> {
                    if (psiFile != null && myCurrentSuitesBundle != null && psiFile.isPhysical()) {
                        CoverageEngine engine = myCurrentSuitesBundle.getCoverageEngine();
                        if (!engine.coverageEditorHighlightingApplicableTo(psiFile)) {
                            return;
                        }

                        SrcFileAnnotator annotator = getAnnotator(editor);
                        if (annotator == null) {
                            annotator = new SrcFileAnnotator(psiFile, editor);
                        }

                        SrcFileAnnotator finalAnnotator = annotator;

                        synchronized (ANNOTATORS_LOCK) {
                            myAnnotators.put(editor, finalAnnotator);
                        }

                        Runnable request = () -> {
                            if (myProject.isDisposed()) {
                                return;
                            }
                            if (myCurrentSuitesBundle != null) {
                                if (engine.acceptedByFilters(psiFile, myCurrentSuitesBundle)) {
                                    finalAnnotator.showCoverageInformation(myCurrentSuitesBundle);
                                }
                            }
                        };
                        myCurrentEditors.put(editor, request);
                        myAlarm.addRequest(request, 100);
                    }
                })
                .submitDefault();
        }

        @Override
        public void editorReleased(EditorFactoryEvent event) {
            Editor editor = event.getEditor();
            if (editor.getProject() != myProject) {
                return;
            }
            try {
                SrcFileAnnotator fileAnnotator;
                synchronized (ANNOTATORS_LOCK) {
                    fileAnnotator = myAnnotators.remove(editor);
                }
                if (fileAnnotator != null) {
                    Disposer.dispose(fileAnnotator);
                }
            }
            finally {
                Runnable request = myCurrentEditors.remove(editor);
                if (request != null) {
                    myAlarm.cancelRequest(request);
                }
            }
        }
    }
}
