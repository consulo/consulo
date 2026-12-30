package consulo.execution.coverage.impl.internal.action;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.impl.internal.CoverageLinePopup;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.ui.navigation.PsiTargetNavigationService;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyAnAction;
import consulo.util.collection.ArrayUtil;
import consulo.util.io.FileUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.*;

/**
 * @author anna
 * @since 2008-05-29
 */
public class ShowCoveringTestsAction extends LegacyAnAction {
    private static final Logger LOG = Logger.getInstance(ShowCoveringTestsAction.class);

    private final String myClassFQName;
    private final CoverageLine myLineData;

    public ShowCoveringTestsAction(String classFQName, CoverageLine lineData) {
        super(
            ExecutionCoverageLocalize.actionShowTestsCoveringLineText(),
            ExecutionCoverageLocalize.actionShowTestsCoveringLineDescription(),
            PlatformIconGroup.modulesTestroot()
        );
        myClassFQName = classFQName;
        myLineData = lineData;
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        DataContext context = e.getDataContext();
        Project project = context.getRequiredData(Project.KEY);
        Editor editor = context.getRequiredData(Editor.KEY);

        CoverageSuitesBundle currentSuite = CoverageDataManager.getInstance(project).getCurrentSuitesBundle();
        LOG.assertTrue(currentSuite != null);

        File[] traceFiles = getTraceFiles(project);
        if (traceFiles == null) {
            return;
        }

        CompletableFuture.supplyAsync(() -> findTests(traceFiles), AppExecutorUtil.getAppExecutorService()).whenCompleteAsync(
            (testNames, throwable) -> {
                if (editor.isDisposed()) {
                    return;
                }
                if (throwable != null || testNames.length == 0) {
                    HintManager.getInstance().showErrorHint(editor, ExecutionCoverageLocalize.hintTextFailedToLoadCoveredTests());
                    return;
                }
                showTests(project, editor, currentSuite, testNames);
            },
            UIAccess.current()
        );
    }

    private String[] findTests(File[] traceFiles) {
        Set<String> tests = new TreeSet<>();
        for (File traceFile : traceFiles) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(traceFile)))) {
                extractTests(traceFile, in, tests);
            }
            catch (IOException e) {
                LOG.warn("Cannot read " + traceFile, e);
            }
        }
        return ArrayUtil.toStringArray(tests);
    }

    @RequiredUIAccess
    private void showTests(Project project, Editor editor, CoverageSuitesBundle suite, String[] testNames) {
        CoverageLinePopup.hide(editor);
        project.getApplication().getInstance(PsiTargetNavigationService.class)
            .newNavigator(() -> suite.getCoverageEngine().findTestsByNames(testNames, project))
            .title(ExecutionCoverageLocalize.popupTitleTestsCoveringLine(myClassFQName, myLineData.getLineNumber()))
            .emptyText(ExecutionCoverageLocalize.followingTestCouldNotBeFound1(
                testNames.length,
                StringUtil.join(testNames, ",").replace("_", ".")
            ))
            .navigate(editor, project);
    }

    private void extractTests(File traceFile, DataInputStream in, Set<String> tests) throws IOException {
        long traceSize = in.readInt();
        for (int i = 0; i < traceSize; i++) {
            String className = in.readUTF();
            int linesSize = in.readInt();
            for (int l = 0; l < linesSize; l++) {
                int line = in.readInt();
                if (Comparing.strEqual(className, myClassFQName)) {
                    if (myLineData.getLineNumber() == line) {
                        tests.add(FileUtil.getNameWithoutExtension(traceFile));
                        return;
                    }
                }
            }
        }
    }

    @Override
    public void update(AnActionEvent e) {
        // set once: the presentation belongs to a button which is being clicked, and it must not be off in between
        e.getPresentation().setEnabled(hasTests(e.getData(Project.KEY)));
    }

    private boolean hasTests(@Nullable Project project) {
        if (project == null || !CoverageLine.isSomewhatCovered(myLineData)) {
            return false;
        }
        CoverageSuitesBundle suite = CoverageDataManager.getInstance(project).getCurrentSuitesBundle();
        return suite != null && suite.isCoverageByTestEnabled() && getTraceFiles(project) != null;
    }

    private static @Nullable File[] getTraceFiles(Project project) {
        CoverageSuitesBundle currentSuite = CoverageDataManager.getInstance(project).getCurrentSuitesBundle();
        if (currentSuite == null) {
            return null;
        }
        List<File> files = new ArrayList<>();
        for (CoverageSuite coverageSuite : currentSuite.getSuites()) {
            String filePath = coverageSuite.getCoverageDataFileName();
            String dirName = FileUtil.getNameWithoutExtension(new File(filePath).getName());

            File parentDir = new File(filePath).getParentFile();
            File tracesDir = new File(parentDir, dirName);
            File[] suiteFiles = tracesDir.listFiles();
            if (suiteFiles != null) {
                Collections.addAll(files, suiteFiles);
            }
        }

        return files.isEmpty() ? null : files.toArray(new File[files.size()]);
    }
}
