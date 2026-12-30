package consulo.execution.coverage.impl.internal.view;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.view.SelectInContext;
import consulo.project.ui.view.SelectInTarget;
import consulo.project.ui.view.StandardTargetWeights;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2012-01-03
 */
@ExtensionImpl
public class SelectInCoverageView implements SelectInTarget {
    private final Project myProject;

    @Inject
    public SelectInCoverageView(Project project) {
        myProject = project;
    }

    
    @Override
    public LocalizeValue getActionText() {
        return ExecutionCoverageLocalize.coverageViewTitle();
    }

    @Override
    @RequiredReadAction
    public boolean canSelect(SelectInContext context) {
        UnifiedCoverageView coverageView = getView();
        VirtualFile file = context.getVirtualFile();
        return coverageView != null && !file.isDirectory() && coverageView.canSelect(file);
    }

    @Override
    @RequiredUIAccess
    public void selectIn(SelectInContext context, boolean requestFocus) {
        UnifiedCoverageView coverageView = getView();
        if (coverageView != null) {
            coverageView.select(context.getVirtualFile());
            CoverageViewManagerImpl.getInstance(myProject).activateToolwindow(coverageView, requestFocus);
        }
    }

    private @Nullable UnifiedCoverageView getView() {
        CoverageSuitesBundle suitesBundle = CoverageDataManager.getInstance(myProject).getCurrentSuitesBundle();
        return suitesBundle == null ? null : CoverageViewManagerImpl.getInstance(myProject).getToolwindow(suitesBundle);
    }

    @Override
    public String getToolWindowId() {
        return CoverageViewManager.TOOLWINDOW_ID;
    }

    @Override
    public String getMinorViewId() {
        return null;
    }

    @Override
    public float getWeight() {
        return StandardTargetWeights.STRUCTURE_WEIGHT + 0.5f;
    }
}
