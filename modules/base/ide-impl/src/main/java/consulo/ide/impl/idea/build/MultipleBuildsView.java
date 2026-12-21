/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.ide.impl.idea.build;

import consulo.build.ui.BuildContentManager;
import consulo.build.ui.BuildDescriptor;
import consulo.build.ui.event.BuildEvent;
import consulo.build.ui.event.FailureResult;
import consulo.build.ui.event.FinishBuildEvent;
import consulo.build.ui.event.FinishEvent;
import consulo.build.ui.event.MessageEvent;
import consulo.build.ui.event.ProgressBuildEvent;
import consulo.build.ui.event.StartBuildEvent;
import consulo.build.ui.event.StartEvent;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.ui.RunContentDescriptor;
import consulo.execution.ui.console.ConsoleView;
import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.process.ProcessOutputTypes;
import consulo.process.util.AnsiEscapeDecoder;
import consulo.project.Project;
import consulo.ui.ListBox;
import consulo.ui.TextAttribute;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.CommonActionsManager;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentFactory;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * The builds the Build tool window is holding, beside the view of whichever of them is selected. A build is shown by a view
 * of its own, so a build which runs again is not cleared - the view it had is dropped and the new one starts empty.
 *
 * @author Vladislav.Soroka
 */
public class MultipleBuildsView implements Disposable {
    private static final Logger LOG = Logger.getInstance(MultipleBuildsView.class);

    private static final String TOOLBAR_PLACE = "BuildView";

    private final Project myProject;
    private final BuildContentManager myBuildContentManager;
    private final AbstractViewManager myViewManager;

    /**
     * Filled where the event comes from, so the next event of the same build finds it; everything below belongs to the ui.
     */
    private final Map<Object, AbstractViewManager.BuildInfo> myBuildsMap = new ConcurrentHashMap<>();

    private final Map<AbstractViewManager.BuildInfo, BuildViewImpl> myViewMap = new ConcurrentHashMap<>();
    private final List<AbstractViewManager.BuildInfo> myBuilds = new ArrayList<>();

    private final DefaultActionGroup myToolbarActions = new DefaultActionGroup();
    private final BuildsNavigator myNavigator = new BuildsNavigator();

    private AbstractViewManager.@Nullable BuildInfo myShownBuild;
    private boolean myFirstErrorShown;

    private volatile @Nullable Content myContent;
    private volatile boolean myDisposed;

    private ListBox<AbstractViewManager.BuildInfo> myBuildsList;
    private TwoComponentSplitLayout mySplit;
    private ActionToolbar myToolbar;
    private DockLayout myRoot;

    public MultipleBuildsView(Project project, BuildContentManager buildContentManager, AbstractViewManager viewManager) {
        myProject = project;
        myBuildContentManager = buildContentManager;
        myViewManager = viewManager;
    }

    public @Nullable Content getContent() {
        return myContent;
    }

    public Set<BuildDescriptor> getBuildDescriptors() {
        return Set.copyOf(myViewMap.keySet());
    }

    public boolean shouldConsume(Object buildId) {
        return myBuildsMap.containsKey(buildId);
    }

    public @Nullable BuildViewImpl getBuildView(Object buildId) {
        AbstractViewManager.BuildInfo buildInfo = myBuildsMap.get(buildId);
        return buildInfo == null ? null : myViewMap.get(buildInfo);
    }

    public void onEvent(Object buildId, BuildEvent event) {
        AbstractViewManager.BuildInfo buildInfo;
        if (event instanceof StartBuildEvent startBuildEvent) {
            buildInfo = new AbstractViewManager.BuildInfo(startBuildEvent.getBuildDescriptor());
            myBuildsMap.put(buildId, buildInfo);
        }
        else {
            buildInfo = myBuildsMap.get(buildId);
        }

        if (buildInfo == null) {
            LOG.warn("Build can not be found for buildId: '" + buildId + "'");
            return;
        }

        myProject.getUIAccess().give(() -> {
            if (myDisposed || myProject.isDisposed()) {
                return;
            }

            if (event instanceof StartBuildEvent startBuildEvent) {
                startBuild(buildId, buildInfo, startBuildEvent);
            }
            else {
                processEvent(buildId, buildInfo, event);
            }
        });
    }

    @RequiredUIAccess
    private void startBuild(Object buildId, AbstractViewManager.BuildInfo buildInfo, StartBuildEvent event) {
        Content content = ensureUi();

        clearOldBuilds(event);

        buildInfo.message = event.getMessage();
        buildInfo.content = content;

        Supplier<? extends RunContentDescriptor> descriptorSupplier = buildInfo.getContentDescriptorSupplier();
        RunContentDescriptor contentDescriptor = descriptorSupplier == null ? null : descriptorSupplier.get();
        Runnable activationCallback = null;
        if (contentDescriptor != null) {
            buildInfo.setActivateToolWindowWhenAdded(contentDescriptor.isActivateToolWindowWhenAdded());
            if (contentDescriptor instanceof BuildContentDescriptor buildContentDescriptor) {
                buildInfo.setActivateToolWindowWhenFailed(buildContentDescriptor.isActivateToolWindowWhenFailed());
            }
            buildInfo.setAutoFocusContent(contentDescriptor.isAutoFocusContent());
            activationCallback = contentDescriptor.getActivationCallback();
        }

        BuildViewImpl view = createBuildView(buildInfo, contentDescriptor);
        myViewMap.put(buildInfo, view);
        myBuilds.add(buildInfo);
        buildsModel().add(buildInfo);

        view.onEvent(buildId, event);

        myBuildContentManager.setSelectedContent(
            content,
            buildInfo.isAutoFocusContent(),
            buildInfo.isAutoFocusContent(),
            buildInfo.isActivateToolWindowWhenAdded(),
            activationCallback
        );

        // which build is shown once there is more than one of them is the first of the list
        if (myBuilds.size() > 1) {
            myBuildsList.setValueByIndex(0);
        }
        else {
            showBuild(buildInfo);
        }
        layoutShownBuild();

        myViewManager.onBuildStart(buildInfo);
        ((BuildContentManagerImpl) myBuildContentManager).startBuildNotified(buildInfo, content, buildInfo.getProcessHandler());
    }

    @RequiredUIAccess
    private void processEvent(Object buildId, AbstractViewManager.BuildInfo buildInfo, BuildEvent event) {
        BuildViewImpl view = myViewMap.get(buildInfo);
        if (view == null) {
            return;
        }

        if (!myFirstErrorShown && isError(event)) {
            myFirstErrorShown = true;
            if (myBuilds.size() > 1) {
                myBuildsList.setValueByIndex(myBuilds.indexOf(buildInfo));
            }
        }

        view.onEvent(buildId, event);

        if (event instanceof FinishBuildEvent finishBuildEvent) {
            buildInfo.endTime = event.getEventTime();
            buildInfo.message = event.getMessage();
            buildInfo.result = finishBuildEvent.getResult();

            ((BuildContentManagerImpl) myBuildContentManager).finishBuildNotified(buildInfo, buildInfo.content);
            myViewManager.onBuildFinish(buildInfo);
        }
        else if (event instanceof ProgressBuildEvent || event instanceof StartEvent || event instanceof FinishEvent) {
            buildInfo.statusMessage = event.getMessage();
        }
        else {
            return;
        }

        if (myBuilds.size() > 1) {
            buildsModel().update(buildInfo);
        }
    }

    private static boolean isError(BuildEvent event) {
        return event instanceof FinishEvent finishEvent && finishEvent.getResult() instanceof FailureResult
            || event instanceof MessageEvent messageEvent && messageEvent.getResult().getKind() == MessageEvent.Kind.ERROR;
    }

    /**
     * A build which is starting takes the place of the ones the window is done with - all of them when none is
     * still running and none finished a moment ago, and otherwise only the earlier runs of the same build.
     */
    @RequiredUIAccess
    private void clearOldBuilds(StartBuildEvent startBuildEvent) {
        if (myBuilds.isEmpty()) {
            return;
        }

        long currentTime = System.currentTimeMillis();
        boolean clearAll = true;
        List<AbstractViewManager.BuildInfo> buildsToClear = new ArrayList<>();
        for (AbstractViewManager.BuildInfo build : myBuilds) {
            boolean sameBuild = build.getWorkingDir().equals(startBuildEvent.getBuildDescriptor().getWorkingDir());
            if (!build.isRunning() && sameBuild) {
                buildsToClear.add(build);
            }
            boolean buildFinishedRecently = currentTime - build.endTime < TimeUnit.SECONDS.toMillis(1);
            if (build.isRunning() || !sameBuild && buildFinishedRecently) {
                clearAll = false;
            }
        }

        if (clearAll) {
            buildsToClear = List.copyOf(myBuilds);
            myFirstErrorShown = false;
            myToolbarActions.removeAll();
        }

        for (AbstractViewManager.BuildInfo build : buildsToClear) {
            if (myShownBuild == build) {
                myShownBuild = null;
            }
            myBuilds.remove(build);
            buildsModel().remove(build);
            myBuildsMap.values().remove(build);
            BuildViewImpl view = myViewMap.remove(build);
            if (view != null) {
                Disposer.dispose(view);
            }
        }
    }

    @RequiredUIAccess
    private BuildViewImpl createBuildView(AbstractViewManager.BuildInfo buildInfo, @Nullable RunContentDescriptor contentDescriptor) {
        ConsoleView console = contentDescriptor != null && contentDescriptor.getExecutionConsole() instanceof ConsoleView consoleView
            ? consoleView
            : BuildTextConsoleFactory.getInstance().create(myProject, false, buildInfo.getExecutionFilters());

        BuildViewImpl view = new BuildViewImpl(myProject, console, buildInfo);
        Disposer.register(this, view);
        if (contentDescriptor != null) {
            Disposer.register(view, contentDescriptor);
        }
        return view;
    }

    @RequiredUIAccess
    private void showBuild(AbstractViewManager.BuildInfo buildInfo) {
        BuildViewImpl view = myViewMap.get(buildInfo);
        if (view == null || myShownBuild == buildInfo) {
            return;
        }

        myShownBuild = buildInfo;
        layoutShownBuild();

        myViewManager.configureToolbar(myToolbarActions, this, buildInfo);
        CommonActionsManager commonActions = CommonActionsManager.getInstance();
        myToolbarActions.add(commonActions.createPrevOccurenceAction(myNavigator));
        myToolbarActions.add(commonActions.createNextOccurenceAction(myNavigator));
        myToolbarActions.add(view.createFilteringActions());
        myToolbar.updateActionsImmediately();
    }

    /**
     * A window holding one build gives the whole of itself to it - the list of builds, and the splitter which
     * would carry it, only appear once there is more than one to choose from.
     */
    @RequiredUIAccess
    private void layoutShownBuild() {
        AbstractViewManager.BuildInfo shown = myShownBuild;
        BuildViewImpl view = shown == null ? null : myViewMap.get(shown);
        if (view == null) {
            return;
        }

        if (myBuilds.size() > 1) {
            mySplit.setSecondComponent(view.getUIComponent());
            myRoot.center(mySplit);
        }
        else {
            myRoot.center(view.getUIComponent());
        }
    }

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private MutableFlatDataModel<AbstractViewManager.BuildInfo> buildsModel() {
        return (MutableFlatDataModel<AbstractViewManager.BuildInfo>) myBuildsList.getDataModel();
    }

    @RequiredUIAccess
    private Content ensureUi() {
        Content existing = myContent;
        if (existing != null) {
            return existing;
        }

        AnsiEscapeDecoder ansiEscapeDecoder = new AnsiEscapeDecoder();
        myBuildsList = ListBox.create(List.<AbstractViewManager.BuildInfo>of());
        myBuildsList.setRenderer((presentation, item) -> {
            AbstractViewManager.BuildInfo buildInfo = item.getValue();
            if (buildInfo == null) {
                return;
            }
            presentation.withIcon(buildInfo.getIcon());
            presentation.append(LocalizeValue.of(buildInfo.getTitle().get() + ": "), TextAttribute.REGULAR_BOLD);
            presentation.append(buildInfo.message);
            if (buildInfo.isRunning() && buildInfo.statusMessage.isNotEmpty()) {
                presentation.append(" ");
                ansiEscapeDecoder.escapeText(
                    buildInfo.statusMessage.get(),
                    ProcessOutputTypes.STDOUT,
                    (text, attributes) -> presentation.append(text, TextAttribute.GRAY)
                );
            }
        });
        myBuildsList.addValueListener(event -> {
            AbstractViewManager.BuildInfo selected = event.getValue();
            if (selected != null) {
                showBuild(selected);
            }
        });

        mySplit = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        mySplit.setProportion(25);
        mySplit.setFirstComponent(myBuildsList);

        myToolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(TOOLBAR_PLACE, myToolbarActions, ActionToolbar.Style.VERTICAL);

        myRoot = DockLayout.create();
        myRoot.putUserData(UiDataProvider.KEY, sink -> {
            sink.set(Project.KEY, myProject);
            sink.set(OccurenceNavigator.KEY, myNavigator);
        });
        myRoot.left(myToolbar.getUIComponent());

        myToolbar.setTargetUIComponent(myRoot);

        Content content = ContentFactory.getInstance().createUIContent(myRoot, myViewManager.getViewName().get(), true);
        myContent = content;

        Image contentIcon = myViewManager.getContentIcon();
        if (contentIcon != null) {
            content.setIcon(contentIcon);
            content.putUserData(ToolWindow.SHOW_CONTENT_ICON, Boolean.TRUE);
        }

        // closing the tab is what ends the view and every build it is holding
        Disposer.register(content, () -> Disposer.dispose(this));
        Disposer.register(content, () -> myViewManager.onBuildsViewRemove(this));

        myBuildContentManager.addContent(content);
        return content;
    }

    @Override
    public void dispose() {
        myDisposed = true;
    }

    /**
     * The problems of the builds of the window, carried on from one build to the next.
     */
    private class BuildsNavigator implements OccurenceNavigator {
        private AbstractViewManager.@Nullable BuildInfo find(boolean next) {
            int step = next ? 1 : -1;
            int start = Math.max(myBuilds.indexOf(myShownBuild), 0);
            for (int i = start; i >= 0 && i < myBuilds.size(); i += step) {
                BuildViewImpl view = myViewMap.get(myBuilds.get(i));
                if (view != null && (next ? view.hasNextOccurence() : view.hasPreviousOccurence())) {
                    return myBuilds.get(i);
                }
            }
            return null;
        }

        private @Nullable OccurenceInfo go(boolean next) {
            AbstractViewManager.BuildInfo build = find(next);
            BuildViewImpl view = build == null ? null : myViewMap.get(build);
            if (view == null) {
                return null;
            }
            if (build != myShownBuild) {
                myBuildsList.setValueByIndex(myBuilds.indexOf(build));
            }
            return next ? view.goNextOccurence() : view.goPreviousOccurence();
        }

        @Override
        public boolean hasNextOccurence() {
            return find(true) != null;
        }

        @Override
        public boolean hasPreviousOccurence() {
            return find(false) != null;
        }

        @Override
        public @Nullable OccurenceInfo goNextOccurence() {
            return go(true);
        }

        @Override
        public @Nullable OccurenceInfo goPreviousOccurence() {
            return go(false);
        }

        @Override
        public String getNextOccurenceActionName() {
            return IdeLocalize.actionNextProblem().get();
        }

        @Override
        public String getPreviousOccurenceActionName() {
            return IdeLocalize.actionPreviousProblem().get();
        }
    }
}
