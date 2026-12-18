// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.codeInsight.daemon.impl;

import consulo.language.editor.impl.internal.daemon.TrafficLightZombie;
import consulo.application.HeavyProcessLatch;
import consulo.application.PowerSaveMode;
import consulo.application.ReadAction;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.MarkupModelListener;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.compiler.ProblemsView;
import consulo.component.ProcessCanceledException;
import consulo.configurable.ConfigurationException;
import consulo.configurable.UnnamedConfigurable;
import consulo.diff.DiffUserDataKeys;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.language.Language;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.FileHighlightingSetting;
import consulo.language.editor.HectorComponentPanel;
import consulo.language.editor.HectorComponentPanelsProvider;
import consulo.language.editor.ProblemHighlightFilter;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.highlight.HighlightLevelUtil;
import consulo.language.editor.highlight.HighlightingLevelManager;
import consulo.language.editor.impl.internal.daemon.ConfigureInspectionsAction;
import consulo.language.editor.impl.internal.daemon.DaemonCodeAnalyzerImpl;
import consulo.language.editor.impl.internal.daemon.DaemonEditorPopup;
import consulo.language.editor.impl.internal.highlight.ProgressableTextEditorHighlightingPass;
import consulo.language.editor.impl.internal.markup.*;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.impl.internal.rawHighlight.SeverityRegistrarImpl;
import consulo.language.editor.internal.HighlightingSettingsPerFile;
import consulo.language.editor.localize.DaemonLocalize;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.editor.rawHighlight.SeverityRegistrar;
import consulo.language.file.FileViewProvider;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.ToggleAction;
import consulo.ui.ex.awt.GridBag;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.image.Image;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.util.lang.DeprecatedMethodException;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.*;
import java.util.stream.Collectors;

public class TrafficLightRenderer implements ErrorStripeRenderer, Disposable {
    private final Project myProject;
    private final Document myDocument;
    private final DaemonCodeAnalyzerImpl myDaemonCodeAnalyzer;
    private final SeverityRegistrarImpl mySeverityRegistrar;
    /**
     * {@link ProblemHighlightFilter} of the file, computed once with the first status: it runs plugin code which may need
     * the read lock, so it is never asked on the UI thread.
     */
    private volatile @Nullable Boolean myShouldHighlight;
    private Image icon;
    String statistics;
    LocalizeValue statusLabel = LocalizeValue.empty();
    LocalizeValue statusExtraLine = LocalizeValue.empty();
    boolean passStatusesVisible;
    Map<ProgressableTextEditorHighlightingPass, Pair<JProgressBar, JLabel>> passes = new LinkedHashMap<>();
    static final int MAX = 100;
    boolean progressBarsEnabled;
    Boolean progressBarsCompleted;

    /**
     * array filled with number of highlighters with a given severity.
     * errorCount[idx] == number of highlighters of severity with index idx in this markup model.
     * severity index can be obtained via consulo.ide.impl.idea.codeInsight.daemon.impl.SeverityRegistrar#getSeverityIdx(consulo.ide.impl.idea.lang.annotation.HighlightSeverity)
     */
    protected int[] errorCount;

    /**
     * @deprecated Please use {@link #TrafficLightRenderer(Project, Document)} instead
     */
    @Deprecated
    public TrafficLightRenderer(Project project, Document document, PsiFile psiFile) {
        this(project, document);
        DeprecatedMethodException.report("Please use TrafficLightRenderer(Project, Document) instead");
    }

    public TrafficLightRenderer(Project project, Document document) {
        myProject = project;
        myDaemonCodeAnalyzer = (DaemonCodeAnalyzerImpl) DaemonCodeAnalyzer.getInstance(project);
        myDocument = document;
        mySeverityRegistrar = (SeverityRegistrarImpl) SeverityRegistrar.getSeverityRegistrar(myProject);

        refresh(null);

        MarkupModelEx model = DocumentMarkupModel.forDocument(document, project, true);
        model.addMarkupModelListener(this, new MarkupModelListener() {
            @Override
            public void afterAdded(RangeHighlighterEx highlighter) {
                incErrorCount(highlighter, 1);
            }

            @Override
            public void beforeRemoved(RangeHighlighterEx highlighter) {
                incErrorCount(highlighter, -1);
            }
        });
        UIUtil.invokeLaterIfNeeded(() -> {
            for (RangeHighlighter rangeHighlighter : model.getAllHighlighters()) {
                incErrorCount(rangeHighlighter, 1);
            }
        });
    }

    private PsiFile getPsiFile() {
        return ReadAction.compute(() -> PsiDocumentManager.getInstance(myProject).getPsiFile(myDocument));
    }

    public SeverityRegistrar getSeverityRegistrar() {
        return mySeverityRegistrar;
    }

    public void refresh(@Nullable EditorMarkupModel editorMarkupModel) {
        int maxIndex = mySeverityRegistrar.getSeverityMaxIndex();
        if (errorCount != null && maxIndex + 1 == errorCount.length) {
            return;
        }
        errorCount = new int[maxIndex + 1];
    }

    @Override
    public void dispose() {
    }

    private void incErrorCount(RangeHighlighter highlighter, int delta) {
        HighlightInfoImpl info = HighlightInfoImpl.fromRangeHighlighter(highlighter);
        if (info == null) {
            return;
        }
        HighlightSeverity infoSeverity = info.getSeverity();
        if (infoSeverity.myVal <= HighlightSeverity.INFORMATION.myVal) {
            return;
        }
        int severityIdx = mySeverityRegistrar.getSeverityIdx(infoSeverity);
        if (severityIdx != -1) {
            errorCount[severityIdx] += delta;
        }
    }

    public boolean isValid() {
        return getPsiFile() != null;
    }

    protected static final class DaemonCodeAnalyzerStatus {
        public boolean errorAnalyzingFinished; // all passes done
        List<ProgressableTextEditorHighlightingPass> passes = Collections.emptyList();
        public int[] errorCount = ArrayUtil.EMPTY_INT_ARRAY;
        // Used in Rider
        public LocalizeValue reasonWhyDisabled = LocalizeValue.empty();
        // Used in Rider
        public LocalizeValue reasonWhySuspended = LocalizeValue.empty();

        private HeavyProcessLatch.Type heavyProcessType;

        // by default, full inspect mode is expected
        FileHighlightingSetting minimumLevel = FileHighlightingSetting.FORCE_HIGHLIGHTING;

        public DaemonCodeAnalyzerStatus() {
        }

        @Override
        public String toString() {
            StringBuilder s = new StringBuilder("DS: finished=" + errorAnalyzingFinished);
            s.append("; pass statuses: ").append(passes.size()).append("; ");
            for (ProgressableTextEditorHighlightingPass passStatus : passes) {
                s.append(String.format(
                    "(%s %2.0f%% %b)",
                    passStatus.getPresentableName(),
                    passStatus.getProgress() * 100,
                    passStatus.isFinished()
                ));
            }
            s.append("; error count: ").append(errorCount.length).append(": ").append(IntLists.newArrayList(errorCount));
            return s.toString();
        }
    }

    
    protected DaemonCodeAnalyzerStatus getDaemonCodeAnalyzerStatus(SeverityRegistrar severityRegistrar) {
        DaemonCodeAnalyzerStatus status = new DaemonCodeAnalyzerStatus();
        PsiFile psiFile = getPsiFile();
        if (psiFile == null) {
            status.reasonWhyDisabled = DaemonLocalize.processTitleNoFile();
            status.errorAnalyzingFinished = true;
            return status;
        }
        if (myProject.isDisposed()) {
            status.reasonWhyDisabled = DaemonLocalize.processTitleProjectIsDisposed();
            status.errorAnalyzingFinished = true;
            return status;
        }
        if (!myDaemonCodeAnalyzer.isHighlightingAvailable(psiFile)) {
            if (!psiFile.isPhysical()) {
                status.reasonWhyDisabled = DaemonLocalize.processTitleFileIsGenerated();
                status.errorAnalyzingFinished = true;
                return status;
            }
            if (psiFile instanceof PsiCompiledElement) {
                status.reasonWhyDisabled = DaemonLocalize.processTitleFileIsDecompiled();
                status.errorAnalyzingFinished = true;
                return status;
            }
            FileType fileType = psiFile.getFileType();
            if (fileType.isBinary()) {
                status.reasonWhyDisabled = DaemonLocalize.processTitleFileIsBinary();
                status.errorAnalyzingFinished = true;
                return status;
            }
            status.reasonWhyDisabled = DaemonLocalize.processTitleHighlightingIsDisabledForThisFile();
            status.errorAnalyzingFinished = true;
            return status;
        }

        FileViewProvider provider = psiFile.getViewProvider();
        Set<Language> languages = provider.getLanguages();
        HighlightingSettingsPerFile levelSettings = HighlightingSettingsPerFile.getInstance(myProject);
        boolean shouldHighlight = languages.isEmpty();
        for (Language language : languages) {
            PsiFile root = provider.getPsi(language);
            FileHighlightingSetting level = levelSettings.getHighlightingSettingForRoot(root);
            shouldHighlight |= level != FileHighlightingSetting.SKIP_HIGHLIGHTING;
            status.minimumLevel = status.minimumLevel.compareTo(level) < 0 ? status.minimumLevel : level;
        }
        Boolean shouldHighlightFile = myShouldHighlight;
        if (shouldHighlightFile == null) {
            shouldHighlightFile = ProblemHighlightFilter.shouldHighlightFile(psiFile);
            myShouldHighlight = shouldHighlightFile;
        }
        shouldHighlight &= shouldHighlightFile;
        if (!shouldHighlight) {
            status.reasonWhyDisabled = DaemonLocalize.processTitleHighlightingLevelIsNone();
            status.errorAnalyzingFinished = true;
            return status;
        }

        if (HeavyProcessLatch.INSTANCE.isRunning()) {
            HeavyProcessLatch.Operation op =
                ContainerUtil.find(HeavyProcessLatch.INSTANCE.getRunningOperations(), o -> o.getType() != HeavyProcessLatch.Type.Syncing);
            if (op == null) {
                status.reasonWhySuspended = DaemonLocalize.processTitleHeavyOperationIsRunning();
                status.heavyProcessType = HeavyProcessLatch.Type.Processing;
            }
            else {
                status.reasonWhySuspended = op.getDisplayName();
                status.heavyProcessType = op.getType();
            }
            return status;
        }

        status.errorCount = errorCount.clone();

        List<ProgressableTextEditorHighlightingPass> passesToShowProgressFor = myDaemonCodeAnalyzer.getPassesToShowProgressFor(myDocument);
        status.passes =
            ContainerUtil.filter(passesToShowProgressFor, p -> !StringUtil.isEmpty(p.getPresentableName()) && p.getProgress() >= 0);

        status.errorAnalyzingFinished = myDaemonCodeAnalyzer.isAllAnalysisFinished(psiFile);
        status.reasonWhySuspended = myDaemonCodeAnalyzer.isUpdateByTimerEnabled()
            ? LocalizeValue.empty()
            : DaemonLocalize.processTitleHighlightingIsPausedTemporarily();
        fillDaemonCodeAnalyzerErrorsStatus(status, severityRegistrar);

        return status;
    }

    protected void fillDaemonCodeAnalyzerErrorsStatus(DaemonCodeAnalyzerStatus status, SeverityRegistrar severityRegistrar) {
    }

    protected final Project getProject() {
        return myProject;
    }

    @Override
    public void paint(Component c, Graphics g, Rectangle r) {
        DaemonCodeAnalyzerStatus status = getDaemonCodeAnalyzerStatus(mySeverityRegistrar);
        Icon icon = TargetAWT.to(getIcon(status));
        icon.paintIcon(c, g, r.x, r.y);
    }

    @Override
    public int getSquareSize() {
        return HighlightDisplayLevel.getEmptyIconDim();
    }

    private Image getIcon(DaemonCodeAnalyzerStatus status) {
        updatePanel(status);
        Image icon = this.icon;
        if (PowerSaveMode.isEnabled()
            || status.reasonWhySuspended.isNotEmpty()
            || status.reasonWhyDisabled.isNotEmpty()
            || status.errorAnalyzingFinished) {
            return icon;
        }
        return PlatformIconGroup.generalInspectionseye();
    }

    // return true if panel needs to be rebuilt
    boolean updatePanel(DaemonCodeAnalyzerStatus status) {
        progressBarsEnabled = false;
        progressBarsCompleted = null;
        statistics = "";
        passStatusesVisible = false;
        statusLabel = LocalizeValue.empty();
        statusExtraLine = LocalizeValue.empty();

        boolean result = false;
        if (!status.passes.equals(new ArrayList<>(passes.keySet()))) {
            // passes set has changed
            rebuildPassesMap(status);
            result = true;
        }

        if (PowerSaveMode.isEnabled()) {
            statusLabel = DaemonLocalize.labelCodeAnalysisIsDisabledInPowerSaveMode();
            status.errorAnalyzingFinished = true;
            icon = PlatformIconGroup.generalInspectionspowersavemode();
            return result;
        }
        if (status.reasonWhyDisabled.isNotEmpty()) {
            statusLabel = DaemonLocalize.labelNoAnalysisHasBeenPerformed();
            statusExtraLine = LocalizeValue.join(LocalizeValue.of("("), status.reasonWhyDisabled, LocalizeValue.of(")"));
            passStatusesVisible = true;
            progressBarsCompleted = Boolean.FALSE;
            icon = PlatformIconGroup.generalInspectionstrafficoff();
            return result;
        }
        if (status.reasonWhySuspended.isNotEmpty()) {
            statusLabel = DaemonLocalize.labelCodeAnalysisHasBeenSuspended();
            statusExtraLine = LocalizeValue.join(LocalizeValue.of("("), status.reasonWhySuspended, LocalizeValue.of(")"));
            passStatusesVisible = true;
            progressBarsCompleted = Boolean.FALSE;
            icon = PlatformIconGroup.generalInspectionspause();
            return result;
        }

        int lastNotNullIndex = ArrayUtil.lastIndexOfNot(status.errorCount, 0);
        Image icon = lastNotNullIndex == -1
            ? PlatformIconGroup.generalInspectionsok()
            : mySeverityRegistrar.getRendererIconByIndex(lastNotNullIndex);

        if (status.errorAnalyzingFinished) {
            boolean isDumb = DumbService.isDumb(myProject);
            if (isDumb) {
                statusLabel = DaemonLocalize.labelShallowAnalysisCompleted();
                statusExtraLine = DaemonLocalize.labelCompleteResultsWillBeAvailableAfterIndexing();
            }
            else {
                statusLabel = LocalizeValue.empty();
            }
            progressBarsCompleted = Boolean.TRUE;
        }
        else {
            statusLabel = DaemonLocalize.performingCodeAnalysis();
            passStatusesVisible = true;
            progressBarsEnabled = true;
            progressBarsCompleted = null;
        }

        int currentSeverityErrors = 0;
        StringBuilder text = new StringBuilder();
        for (int i = lastNotNullIndex; i >= 0; i--) {
            int count = status.errorCount[i];
            if (count > 0) {
                HighlightSeverity severity = mySeverityRegistrar.getSeverityByIndex(i);
                String name = count > 1
                    ? StringUtil.pluralize(StringUtil.toLowerCase(severity.getName()))
                    : StringUtil.toLowerCase(severity.getName());
                text.append(
                    status.errorAnalyzingFinished
                        ? DaemonLocalize.errorsFound(count, name).get()
                        : DaemonLocalize.errorsFoundSoFar(count, name).get()
                ).append("<br/>");
                currentSeverityErrors += count;
            }
        }
        if (currentSeverityErrors == 0) {
            text.append(
                status.errorAnalyzingFinished
                    ? DaemonLocalize.noErrorsOrWarningsFound().get()
                    : DaemonLocalize.noErrorsOrWarningsFoundSoFar().get()
            ).append("<br/>");
        }
        statistics = XmlStringUtil.wrapInHtml(text.toString());

        this.icon = icon;
        return result;
    }

    private void rebuildPassesMap(DaemonCodeAnalyzerStatus status) {
        passes.clear();
        for (ProgressableTextEditorHighlightingPass pass : status.passes) {
            JProgressBar progressBar = new JProgressBar(0, MAX);
            progressBar.setMaximum(MAX);
            UIUtil.applyStyle(UIUtil.ComponentStyle.MINI, progressBar);
            JLabel percentLabel = new JLabel();
            percentLabel.setText(TrafficProgressPanel.MAX_TEXT);
            passes.put(pass, Pair.create(progressBar, percentLabel));
        }
    }

    /**
     * Finds the icon of the severity by the type of a status item, which is the lower cased name of the severity
     * in the singular or in the plural
     */
    private @Nullable Image findSeverityIcon(String type) {
        for (int i = mySeverityRegistrar.getSeveritiesCount() - 1; i >= 0; i--) {
            HighlightSeverity severity = mySeverityRegistrar.getSeverityByIndex(i);
            if (severity == null) {
                continue;
            }
            String name = StringUtil.toLowerCase(severity.getName());
            if (type.equals(name) || type.equals(StringUtil.pluralize(name))) {
                return mySeverityRegistrar.getRendererIconByIndex(i);
            }
        }
        return null;
    }

    @Override
    
    public AnalyzerStatus getStatus(Editor editor) {
        if (PowerSaveMode.isEnabled()) {
            return new AnalyzerStatus(
                PlatformIconGroup.generalInspectionspowersavemode(),
                DaemonLocalize.labelCodeAnalysisIsDisabledInPowerSaveMode(),
                LocalizeValue.empty(),
                () -> createUIController(editor)
            );
        }
        else {
            DaemonCodeAnalyzerStatus status = getDaemonCodeAnalyzerStatus(mySeverityRegistrar);

            // the status the editor had when it was closed is shown until the first analysis of the file is done
            TrafficLightZombie zombie = TrafficLightZombie.get(editor);
            if (zombie != null) {
                if (status.errorAnalyzingFinished) {
                    TrafficLightZombie.set(editor, null);
                }
                else {
                    return zombie.toStatus(() -> createUIController(editor), this::findSeverityIcon);
                }
            }

            List<StatusItem> statusItems = new ArrayList<>();
            Image mainIcon = null;

            LocalizeValue title = LocalizeValue.empty();
            LocalizeValue details = LocalizeValue.empty();
            boolean isDumb = DumbService.isDumb(myProject);
            if (status.errorAnalyzingFinished) {
                if (isDumb) {
                    title = DaemonLocalize.shallowAnalysisCompleted();
                    details = DaemonLocalize.shallowAnalysisCompletedDetails();
                }
            }
            else {
                title = DaemonLocalize.performingCodeAnalysis();
            }

            int[] errorCount = status.errorCount;
            for (int i = errorCount.length - 1; i >= 0; i--) {
                int count = errorCount[i];
                if (count > 0) {
                    HighlightSeverity severity = mySeverityRegistrar.getSeverityByIndex(i);
                    String name = StringUtil.toLowerCase(severity.getName());
                    if (count > 1) {
                        name = StringUtil.pluralize(name);
                    }

                    Image icon = mySeverityRegistrar.getRendererIconByIndex(i);
                    statusItems.add(new StatusItem(LocalizeValue.of(Integer.toString(count)), icon, name));

                    if (mainIcon == null) {
                        mainIcon = icon;
                    }
                }
            }

            if (!statusItems.isEmpty()) {
                if (mainIcon == null) {
                    mainIcon = PlatformIconGroup.generalInspectionsok();
                }
                AnalyzerStatus result = new AnalyzerStatus(mainIcon, title, LocalizeValue.empty(), () -> createUIController(editor))
                    .withNavigation()
                    .withExpandedStatus(statusItems);

                //noinspection ConstantConditions
                return status.errorAnalyzingFinished
                    ? result
                    : result.withAnalyzingType(AnalyzingType.PARTIAL)
                        .withPasses(ContainerUtil.map(
                            status.passes,
                            p -> new PassWrapper(p.getPresentableName(), p.getProgress(), p.isFinished())
                        ));
            }
            if (status.reasonWhyDisabled.isNotEmpty()) {
                return new AnalyzerStatus(
                    PlatformIconGroup.generalInspectionstrafficoff(),
                    DaemonLocalize.noAnalysisPerformed(),
                    status.reasonWhyDisabled,
                    () -> createUIController(editor)
                ).withTextStatus(DaemonLocalize.iwStatusOff());
            }
            if (status.reasonWhySuspended.isNotEmpty()) {
                return new AnalyzerStatus(
                    PlatformIconGroup.generalInspectionspause(),
                    DaemonLocalize.analysisSuspended(),
                    status.reasonWhySuspended,
                    () -> createUIController(editor)
                ).withTextStatus(
                    status.heavyProcessType != null ? status.heavyProcessType.getDisplayName() : DaemonLocalize.iwStatusPaused()
                );
            }
            if (status.errorAnalyzingFinished) {
                Image inspectionsCompletedIcon = status.minimumLevel == FileHighlightingSetting.FORCE_HIGHLIGHTING
                    ? PlatformIconGroup.generalInspectionsok()
                    : PlatformIconGroup.generalInspectionsokempty();
                return isDumb
                    ? new AnalyzerStatus(
                        PlatformIconGroup.generalInspectionspause(),
                        title,
                        details,
                        () -> createUIController(editor)
                    ).withTextStatus(DaemonLocalize.heavyprocessTypeIndexing())
                    : new AnalyzerStatus(
                        inspectionsCompletedIcon,
                        DaemonLocalize.noErrorsOrWarningsFound(),
                        details,
                        () -> createUIController(editor)
                    );
            }

            //noinspection ConstantConditions
            return new AnalyzerStatus(PlatformIconGroup.generalInspectionseye(), title, details, () -> createUIController(editor))
                .withTextStatus(DaemonLocalize.iwStatusAnalyzing())
                .withAnalyzingType(AnalyzingType.EMPTY)
                .withPasses(ContainerUtil.map(
                    status.passes,
                    p -> new PassWrapper(p.getPresentableName(), p.getProgress(), p.isFinished())
                ));
        }
    }

    
    protected UIController createUIController(Editor editor) {
        boolean mergeEditor = Objects.equals(editor.getUserData(DiffUserDataKeys.MERGE_EDITOR_FLAG), Boolean.TRUE);
        return editor.getEditorKind() == EditorKind.DIFF && !mergeEditor ? new SimplifiedUIController() : new DefaultUIController();
    }

    protected abstract class AbstractUIController implements UIController {
        private final boolean inLibrary;
        private final List<LanguageHighlightLevel> myLevelsList;
        private List<HectorComponentPanel> myAdditionalPanels = Collections.emptyList();

        AbstractUIController() {
            PsiFile psiFile = getPsiFile();
            if (psiFile != null) {
                ProjectFileIndex fileIndex = ProjectRootManager.getInstance(getProject()).getFileIndex();
                VirtualFile virtualFile = psiFile.getVirtualFile();
                assert virtualFile != null;
                inLibrary = fileIndex.isInLibrary(virtualFile) && !fileIndex.isInContent(virtualFile);
            }
            else {
                inLibrary = false;
            }

            myLevelsList = initLevels();
        }

        private
        
        List<LanguageHighlightLevel> initLevels() {
            List<LanguageHighlightLevel> result = new ArrayList<>();
            PsiFile psiFile = getPsiFile();
            if (psiFile != null && !getProject().isDisposed()) {
                FileViewProvider viewProvider = psiFile.getViewProvider();
                HighlightingLevelManager hlManager = HighlightingLevelManager.getInstance(getProject());
                for (Language language : viewProvider.getLanguages()) {
                    PsiFile psiRoot = viewProvider.getPsi(language);
                    result.add(new LanguageHighlightLevel(
                        language.getID(),
                        getHighlightLevel(hlManager.shouldHighlight(psiRoot), hlManager.shouldInspect(psiRoot))
                    ));
                }
            }
            return result;
        }

        @Override
        
        public List<InspectionsLevel> getAvailableLevels() {
            return inLibrary ? Arrays.asList(InspectionsLevel.NONE, InspectionsLevel.ERRORS) : Arrays.asList(InspectionsLevel.values());
        }

        
        @Override
        public List<LanguageHighlightLevel> getHighlightLevels() {
            return Collections.unmodifiableList(myLevelsList);
        }

        @Override
        public void setHighLightLevel(LanguageHighlightLevel level) {
            PsiFile psiFile = getPsiFile();
            if (psiFile != null && !getProject().isDisposed() && !myLevelsList.contains(level)) {
                FileViewProvider viewProvider = psiFile.getViewProvider();

                Language language = Language.findLanguageByID(level.getLangID());
                if (language != null) {
                    PsiElement root = viewProvider.getPsi(language);
                    if (level.getLevel() == InspectionsLevel.NONE) {
                        HighlightLevelUtil.forceRootHighlighting(root, FileHighlightingSetting.SKIP_HIGHLIGHTING);
                    }
                    else if (level.getLevel() == InspectionsLevel.ERRORS) {
                        HighlightLevelUtil.forceRootHighlighting(root, FileHighlightingSetting.SKIP_INSPECTION);
                    }
                    else {
                        HighlightLevelUtil.forceRootHighlighting(root, FileHighlightingSetting.FORCE_HIGHLIGHTING);
                    }

                    myLevelsList.replaceAll(l -> l.getLangID().equals(level.getLangID()) ? level : l);

                    InjectedLanguageManager.getInstance(getProject()).dropFileCaches(psiFile);
                    myDaemonCodeAnalyzer.restart();
                }
            }
        }

        @Override
        @RequiredUIAccess
        public void fillHectorPanels(Container container, GridBag gc) {
            PsiFile psiFile = getPsiFile();
            if (psiFile != null) {
                myAdditionalPanels = HectorComponentPanelsProvider.EP_NAME.getExtensionList(getProject()).stream()
                    .map(hp -> hp.createConfigurable(psiFile)).filter(Objects::nonNull)
                    .collect(Collectors.toList());

                for (HectorComponentPanel p : myAdditionalPanels) {
                    Component c;
                    try {
                        p.reset();
                        c = TargetAWT.to(p.createUIComponent(TrafficLightRenderer.this));
                    }
                    catch (ProcessCanceledException e) {
                        throw e;
                    }
                    catch (Throwable e) {
                        Logger.getInstance(TrafficLightRenderer.class).error(e);
                        continue;
                    }

                    if (c != null) {
                        container.add(c, gc.nextLine().next().fillCellHorizontally().coverLine().weightx(1.0));
                    }
                }
            }
        }

        @Override
        public boolean canClosePopup() {
            if (myAdditionalPanels.isEmpty()) {
                return true;
            }
            if (myAdditionalPanels.stream().allMatch(HectorComponentPanel::canClose)) {
                long count = myAdditionalPanels.stream()
                    .filter(UnnamedConfigurable::isModified)
                    .peek(TrafficLightRenderer::applyPanel)
                    .count();
                if (count > 0) {
                    PsiFile psiFile = getPsiFile();
                    if (psiFile != null) {
                        InjectedLanguageManager.getInstance(getProject()).dropFileCaches(psiFile);
                    }
                    myDaemonCodeAnalyzer.restart();
                }
                return true;
            }
            return false;
        }

        @Override
        public void onClosePopup() {
            myAdditionalPanels.forEach(UnnamedConfigurable::disposeUIResources);
            myAdditionalPanels = Collections.emptyList();
        }

        @Override
        public void openProblemsView() {
            ProblemsView.showCurrentFileProblems(getProject());
        }
    }

    @RequiredUIAccess
    private static void applyPanel(HectorComponentPanel panel) {
        try {
            panel.apply();
        }
        catch (ConfigurationException ignored) {
        }
    }

    
    private static InspectionsLevel getHighlightLevel(boolean highlight, boolean inspect) {
        if (!highlight && !inspect) {
            return InspectionsLevel.NONE;
        }
        else if (highlight && !inspect) {
            return InspectionsLevel.ERRORS;
        }
        else {
            return InspectionsLevel.ALL;
        }
    }

    public class DefaultUIController extends AbstractUIController {
        private final List<AnAction> myMenuActions = initActions();

        private
        
        List<AnAction> initActions() {
            List<AnAction> result = new ArrayList<>();
            result.add(new ConfigureInspectionsAction());
            result.add(DaemonEditorPopup.createGotoGroup());

            result.add(AnSeparator.create());
            result.add(new ToggleAction(CodeEditorLocalize.iwShowImportTooltip()) {
                @Override
                public boolean isSelected(AnActionEvent e) {
                    PsiFile psiFile = getPsiFile();
                    return psiFile != null && myDaemonCodeAnalyzer.isImportHintsEnabled(psiFile);
                }

                @Override
                @RequiredUIAccess
                public void setSelected(AnActionEvent e, boolean state) {
                    PsiFile psiFile = getPsiFile();
                    if (psiFile != null) {
                        myDaemonCodeAnalyzer.setImportHintsEnabled(psiFile, state);
                    }
                }

                @Override
                public void update(AnActionEvent e) {
                    super.update(e);
                    e.getPresentation().setEnabled(myDaemonCodeAnalyzer.isAutohintsAvailable(getPsiFile()));
                }

                @Override
                public boolean isDumbAware() {
                    return true;
                }
            });

            return result;
        }

        @Override
        public
        
        List<AnAction> getActions() {
            return myMenuActions;
        }

        @Override
        public boolean enableToolbar() {
            return true;
        }
    }

    public class SimplifiedUIController extends AbstractUIController {
        @Override
        public boolean enableToolbar() {
            return false;
        }

        
        @Override
        public List<AnAction> getActions() {
            return Collections.emptyList();
        }
    }
}
