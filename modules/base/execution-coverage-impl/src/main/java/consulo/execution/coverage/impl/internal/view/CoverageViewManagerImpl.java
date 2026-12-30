package consulo.execution.coverage.impl.internal.view;

import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageOptionsProvider;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.icon.ExecutionCoverageIconGroup;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.toolWindow.ContentManagerWatcher;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * User: anna
 * Date: 1/2/12
 */
@Singleton
@State(name = "CoverageViewManager", storages = {@Storage(file = StoragePathMacros.WORKSPACE_FILE)})
@ServiceImpl
public class CoverageViewManagerImpl extends CoverageViewManager implements PersistentStateComponent<CoverageViewManager.StateBean> {
    private static final Logger LOG = Logger.getInstance(CoverageViewManagerImpl.class);

    private final Project myProject;
    private final CoverageDataManager myDataManager;
    private final ContentManager myContentManager;
    private StateBean myStateBean = new StateBean();
    private final Map<String, UnifiedCoverageView> myViews = new HashMap<>();

    @Inject
    @RequiredUIAccess
    public CoverageViewManagerImpl(Project project, ToolWindowManager toolWindowManager, CoverageDataManager dataManager) {
        myProject = project;
        myDataManager = dataManager;

        ToolWindow toolWindow = toolWindowManager.registerToolWindow(TOOLWINDOW_ID, true, ToolWindowAnchor.RIGHT, myProject);
        toolWindow.setDisplayName(ExecutionCoverageLocalize.toolwindowCoverageDisplayName());
        toolWindow.setIcon(ExecutionCoverageIconGroup.toolwindowcoverage());
        toolWindow.setSplitMode(true, null);
        myContentManager = toolWindow.getContentManager();
        ContentManagerWatcher.watchContentManager(toolWindow, myContentManager);
    }

    public static CoverageViewManagerImpl getInstance(Project project) {
        return (CoverageViewManagerImpl) CoverageViewManager.getInstance(project);
    }

    @Override
    public StateBean getState() {
        return myStateBean;
    }

    @Override
    public void loadState(StateBean state) {
        myStateBean = state;
    }

    public @Nullable UnifiedCoverageView getToolwindow(CoverageSuitesBundle suitesBundle) {
        return myViews.get(getDisplayName(suitesBundle));
    }

    @RequiredUIAccess
    public void activateToolwindow(UnifiedCoverageView view, boolean requestFocus) {
        ToolWindow toolWindow = ToolWindowManager.getInstance(myProject).getToolWindow(TOOLWINDOW_ID);
        Content content = findContent(view);
        if (requestFocus && content != null) {
            myContentManager.setSelectedContent(content);
            LOG.assertTrue(toolWindow != null);
            toolWindow.activate(null, false);
        }
    }

    @RequiredUIAccess
    void createToolWindow(CoverageSuitesBundle suitesBundle, boolean defaultFileProvider) {
        String displayName = getDisplayName(suitesBundle);
        closeView(displayName);

        UnifiedCoverageView view = new UnifiedCoverageView(myProject, suitesBundle, myStateBean, this::viewDisposed);
        myViews.put(displayName, view);
        Content content = myContentManager.getFactory().createUIContent(view.getUIComponent(), displayName, true);
        content.putUserData(UnifiedCoverageView.KEY, view);
        content.setDisposer(view);
        myContentManager.addContent(content);
        myContentManager.setSelectedContent(content);

        if (CoverageOptionsProvider.getInstance(myProject).activateViewOnRun() && defaultFileProvider) {
            activateToolwindow(view, true);
        }
    }

    void closeView(String displayName) {
        UnifiedCoverageView oldView = myViews.remove(displayName);
        if (oldView == null) {
            return;
        }
        myProject.getApplication().invokeLater(() -> {
            Content content = findContent(oldView);
            if (content != null) {
                myContentManager.removeContent(content, true);
            }
        });
    }

    /**
     * The coverage is calculated, or it is restricted to other tests.
     */
    @RequiredUIAccess
    public void updateView() {
        for (UnifiedCoverageView view : myViews.values()) {
            view.rebuild();
        }
    }

    /**
     * A view which is still known here was closed by its tab, and the coverage is hidden with it.
     */
    private void viewDisposed(UnifiedCoverageView view) {
        if (!myViews.values().remove(view) || !myProject.isOpen()) {
            return;
        }
        myProject.getApplication().invokeLater(() -> {
            if (myProject.isOpen() && myDataManager.getCurrentSuitesBundle() == view.getSuitesBundle()) {
                myDataManager.chooseSuitesBundle(null);
            }
        });
    }

    private @Nullable Content findContent(UnifiedCoverageView view) {
        for (Content content : myContentManager.getContents()) {
            if (content.getUserData(UnifiedCoverageView.KEY) == view) {
                return content;
            }
        }
        return null;
    }

    public static String getDisplayName(CoverageSuitesBundle suitesBundle) {
        RunConfigurationBase configuration = suitesBundle.getRunConfiguration();
        return configuration != null ? configuration.getName() : suitesBundle.getPresentableName();
    }
}
