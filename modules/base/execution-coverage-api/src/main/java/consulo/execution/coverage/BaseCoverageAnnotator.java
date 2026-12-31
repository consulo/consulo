package consulo.execution.coverage;

import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.project.Project;

import org.jspecify.annotations.Nullable;

/**
 * @author Roman.Chernyatchik
 */
public abstract class BaseCoverageAnnotator implements CoverageAnnotator {
    private final Project myProject;

    protected abstract @Nullable Runnable createRenewRequest(CoverageSuitesBundle suite, CoverageDataManager dataManager);

    public BaseCoverageAnnotator(Project project) {
        myProject = project;
    }

    @Override
    public void onSuiteChosen(CoverageSuitesBundle newSuite) {
    }

    @Override
    public void renewCoverageData(final CoverageSuitesBundle suite, CoverageDataManager dataManager) {
        final Runnable request = createRenewRequest(suite, dataManager);
        if (request != null) {
            if (myProject.isDisposed()) {
                return;
            }
            ProgressManager.getInstance().run(new Task.Backgroundable(myProject, ExecutionCoverageLocalize.coverageViewLoadingData(), false) {
                @Override
                public void run(ProgressIndicator indicator) {
                    request.run();
                }
            });
        }
    }

    public Project getProject() {
        return myProject;
    }

    public static class FileCoverageInfo {
        public int totalLineCount;
        public int coveredLineCount;
        /**
         * Those of the covered lines which have a branch that was not taken.
         */
        public int partiallyCoveredLineCount;
    }

    public static class DirCoverageInfo extends FileCoverageInfo {
        public int totalFilesCount;
        public int coveredFilesCount;
    }
}
