// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.build;

import consulo.application.util.AtomicClearableLazyValue;
import consulo.build.ui.*;
import consulo.build.ui.event.*;
import consulo.build.ui.internal.BuildProgressObservableListener;
import consulo.build.ui.process.BuildProcessHandler;
import consulo.build.ui.progress.BuildProgressListener;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.execution.actions.StopProcessAction;
import consulo.ide.impl.idea.util.containers.DisposableWrapperList;
import consulo.ide.localize.IdeLocalize;
import consulo.language.localize.LanguageLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.notification.Notification;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.SystemNotifications;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.ui.ex.action.Toggleable;
import consulo.ui.ex.action.util.ActionUtil;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Sets;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static consulo.ide.impl.idea.build.ExecutionNodeImpl.getEventResultIcon;

/**
 * Provides base implementation of the {@link ViewManager}
 *
 * @author Vladislav.Soroka
 */
public abstract class AbstractViewManager implements ViewManager, BuildProgressListener, BuildProgressObservable, Disposable {
    private static final Logger LOG = Logger.getInstance(ViewManager.class);
    private static final Key<Boolean> PINNED_EXTRACTED_CONTENT = new Key<>("PINNED_EXTRACTED_CONTENT");

    protected final Project myProject;
    protected final BuildContentManager myBuildContentManager;
    private final AtomicClearableLazyValue<MultipleBuildsView> myBuildsViewValue;
    private final Set<MultipleBuildsView> myPinnedViews;
    private final AtomicBoolean isDisposed = new AtomicBoolean(false);
    private final DisposableWrapperList<BuildProgressListener> myListeners = new DisposableWrapperList<>();

    public AbstractViewManager(Project project, BuildContentManager buildContentManager) {
        myProject = project;
        myBuildContentManager = buildContentManager;
        myBuildsViewValue = new AtomicClearableLazyValue<>() {
            @Override
            protected MultipleBuildsView compute() {
                MultipleBuildsView buildsView = new MultipleBuildsView(myProject, myBuildContentManager, AbstractViewManager.this);
                Disposer.register(AbstractViewManager.this, buildsView);
                return buildsView;
            }
        };
        myPinnedViews = Sets.newConcurrentHashSet();

        BuildProgressObservableListener.listen(myProject, this);
    }

    public abstract String getViewId();

    protected abstract LocalizeValue getViewName();

    @Override
    public boolean isConsoleEnabledByDefault() {
        return false;
    }

    @Override
    public boolean isBuildContentView() {
        return true;
    }

    @Override
    public void addListener(BuildProgressListener listener, Disposable disposable) {
        myListeners.add(listener, disposable);
    }

    @Override
    public void onEvent(Object buildId, BuildEvent event) {
        if (isDisposed.get()) {
            return;
        }

        MultipleBuildsView buildsView;
        if (event instanceof StartBuildEvent) {
            configurePinnedContent();
            buildsView = myBuildsViewValue.getValue();
        }
        else {
            buildsView = getMultipleBuildsView(buildId);
        }
        if (buildsView != null) {
            buildsView.onEvent(buildId, event);
        }

        for (BuildProgressListener listener : myListeners) {
            try {
                listener.onEvent(buildId, event);
            }
            catch (Exception e) {
                LOG.warn(e);
            }
        }
    }

    private @Nullable MultipleBuildsView getMultipleBuildsView(Object buildId) {
        MultipleBuildsView buildsView = myBuildsViewValue.getValue();
        if (!buildsView.shouldConsume(buildId)) {
            buildsView = ContainerUtil.find(myPinnedViews, pinnedView -> pinnedView.shouldConsume(buildId));
        }
        return buildsView;
    }

    public @Nullable BuildViewImpl getBuildView(Object buildId) {
        MultipleBuildsView buildsView = getMultipleBuildsView(buildId);
        return buildsView == null ? null : buildsView.getBuildView(buildId);
    }

    void configureToolbar(DefaultActionGroup toolbarActions, MultipleBuildsView buildsView, BuildInfo buildInfo) {
        toolbarActions.removeAll();
        if (isBuildContentView()) {
            toolbarActions.addAll(createBuildActions(buildInfo));
        }
        toolbarActions.add(new PinBuildViewAction(buildsView));
    }

    /**
     * What runs the build again and stops it, and the actions it brings along.
     */
    private static AnAction[] createBuildActions(DefaultBuildDescriptor buildDescriptor) {
        DefaultActionGroup rerunActionGroup = new DefaultActionGroup();
        for (AnAction restartAction : buildDescriptor.getRestartActions()) {
            rerunActionGroup.add(restartAction);
        }

        BuildProcessHandler processHandler = buildDescriptor.getProcessHandler();
        if (processHandler != null) {
            AnAction stopAction = new StopProcessAction(
                IdeLocalize.actionDumbawareBuildviewTextStop(),
                IdeLocalize.actionDumbawareCopyrightprofilespanelDescriptionStop(),
                processHandler
            );
            ActionUtil.copyFrom(stopAction, IdeActions.ACTION_STOP_PROGRAM);
            rerunActionGroup.add(stopAction);
        }

        DefaultActionGroup otherActionGroup = new DefaultActionGroup();
        List<AnAction> otherActions = buildDescriptor.getActions();
        if (!otherActions.isEmpty()) {
            otherActionGroup.addSeparator();
            otherActionGroup.addAll(otherActions);
            otherActionGroup.addSeparator();
        }

        return new AnAction[]{rerunActionGroup, otherActionGroup};
    }

    protected @Nullable Image getContentIcon() {
        return null;
    }

    protected void onBuildStart(BuildDescriptor buildDescriptor) {
    }

    protected void onBuildFinish(BuildDescriptor buildDescriptor) {
        BuildInfo buildInfo = (BuildInfo) buildDescriptor;
        if (buildInfo.result instanceof FailureResult) {
            boolean activate = buildInfo.isActivateToolWindowWhenFailed();
            myBuildContentManager.setSelectedContent(buildInfo.content, false, false, activate, null);
            List<? extends Failure> failures = ((FailureResult) buildInfo.result).getFailures();
            if (failures.isEmpty()) {
                return;
            }
            Failure failure = failures.get(0);
            Notification notification = failure.getNotification();
            if (notification != null) {
                String title = notification.getTitle();
                String content = notification.getContent();
                SystemNotifications.getInstance().notify(UILocalize.toolWindowNameBuild().get(), title, content);
            }
        }
    }

    @Override
    public void dispose() {
        isDisposed.set(true);
        myPinnedViews.clear();
        myBuildsViewValue.drop();
    }

    void onBuildsViewRemove(MultipleBuildsView buildsView) {
        if (isDisposed.get()) {
            return;
        }

        if (myBuildsViewValue.getValue() == buildsView) {
            myBuildsViewValue.drop();
        }
        else {
            myPinnedViews.remove(buildsView);
        }
    }

    static class BuildInfo extends DefaultBuildDescriptor {
        LocalizeValue message = LocalizeValue.empty();
        LocalizeValue statusMessage = LocalizeValue.empty();
        long endTime = -1;
        EventResult result;
        Content content;

        BuildInfo(BuildDescriptor descriptor) {
            super(descriptor);
        }

        public Image getIcon() {
            return getEventResultIcon(result);
        }

        public boolean isRunning() {
            return endTime == -1;
        }
    }

    private void configurePinnedContent() {
        MultipleBuildsView buildsView = myBuildsViewValue.getValue();
        Content content = buildsView.getContent();
        if (content != null && content.isPinned()) {
            String tabName = getPinnedTabName(buildsView);
            myProject.getUIAccess().giveIfNeed(() -> {
                content.setPinnable(false);
                if (content.getIcon() == null) {
                    content.setIcon(Image.empty(8));
                }
                content.putUserData(ToolWindow.SHOW_CONTENT_ICON, Boolean.TRUE);
                ((BuildContentManagerImpl) myBuildContentManager).updateTabDisplayName(content, tabName);
            });
            myPinnedViews.add(buildsView);
            myBuildsViewValue.drop();
            content.putUserData(PINNED_EXTRACTED_CONTENT, Boolean.TRUE);
        }
    }

    private String getPinnedTabName(MultipleBuildsView buildsView) {
        BuildDescriptor buildInfo = buildsView.getBuildDescriptors().stream()
            .reduce((b1, b2) -> b1.getStartTime() <= b2.getStartTime() ? b1 : b2)
            .orElse(null);
        if (buildInfo != null) {
            String title = buildInfo.getTitle().get();
            String viewName = getViewName().get().split(" ")[0];
            String tabName = viewName + ": " + StringUtil.trimStart(title, viewName);
            int buildCount = buildsView.getBuildDescriptors().size();
            if (buildCount > 1) {
                return LanguageLocalize.tabTitleMore(tabName, buildCount - 1).get();
            }
            return tabName;
        }
        return getViewName().get();
    }

    static class PinBuildViewAction extends LegacyDumbAwareAction implements Toggleable {
        private final Content myContent;

        PinBuildViewAction(MultipleBuildsView buildsView) {
            super(PlatformIconGroup.generalPin_tab());
            myContent = buildsView.getContent();
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            boolean selected = !myContent.isPinned();
            if (selected) {
                myContent.putUserData(ToolWindow.SHOW_CONTENT_ICON, Boolean.TRUE);
            }
            myContent.setPinned(selected);
            Toggleable.setSelected(e.getPresentation(), selected);
        }

        @Override
        public void update(AnActionEvent e) {
            if (!myContent.isValid()) {
                return;
            }
            Boolean isPinnedAndExtracted = myContent.getUserData(PINNED_EXTRACTED_CONTENT);
            if (Objects.equals(isPinnedAndExtracted, Boolean.TRUE)) {
                e.getPresentation().setEnabledAndVisible(false);
                return;
            }

            ContentManager contentManager = myContent.getManager();
            boolean isActiveTab = contentManager != null && contentManager.getSelectedContent() == myContent;
            boolean selected = myContent.isPinned();

            Toggleable.setSelected(e.getPresentation(), selected);

            LocalizeValue text;
            if (!isActiveTab) {
                text = selected ? IdeLocalize.actionUnpinActiveTab() : IdeLocalize.actionPinActiveTab();
            }
            else {
                text = selected ? IdeLocalize.actionUnpinTab() : IdeLocalize.actionPinTab();
            }
            e.getPresentation().setText(text);
            e.getPresentation().setEnabledAndVisible(true);
        }
    }
}
