package consulo.execution.coverage.view;

import consulo.project.ui.view.tree.ProjectViewNodeDecorator;
import consulo.execution.coverage.CoverageDataManager;

/**
 * @author Roman.Chernyatchik
 */
public abstract class AbstractCoverageProjectViewNodeDecorator implements ProjectViewNodeDecorator {
    private final CoverageDataManager myCoverageDataManager;

    public AbstractCoverageProjectViewNodeDecorator(CoverageDataManager coverageDataManager) {
        myCoverageDataManager = coverageDataManager;
    }

    protected CoverageDataManager getCoverageDataManager() {
        return myCoverageDataManager;
    }
}
