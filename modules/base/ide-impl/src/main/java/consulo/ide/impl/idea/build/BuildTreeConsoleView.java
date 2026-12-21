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

import consulo.navigation.NavigationRunner;
import consulo.application.ApplicationPropertiesComponent;
import consulo.application.HelpManager;
import consulo.application.dumb.DumbAware;
import consulo.build.ui.BuildDescriptor;
import consulo.build.ui.event.BuildEvent;
import consulo.build.ui.event.BuildEventPresentationData;
import consulo.build.ui.event.Failure;
import consulo.codeEditor.Editor;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.SoftWrapAppliancePlaces;
import consulo.codeEditor.action.ToggleUseSoftWrapsToolbarAction;
import consulo.codeEditor.util.EditorUtil;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.execution.ui.ExecutionConsole;
import consulo.execution.ui.console.ConsoleView;
import consulo.execution.ui.console.Filter;
import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.ProgressBar;
import consulo.ui.TextAttribute;
import consulo.ui.Tree;
import consulo.ui.TreeExecutor;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ContextMenuEvent;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPopupMenu;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AsyncToggleAction;
import consulo.ui.ex.action.CommonActionsManager;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.EmptyAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.WrappedLayout;
import consulo.util.concurrent.coroutine.CoroutineStep;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The steps and the problems of one build as a tree, beside the console of whichever node is selected.
 *
 * @author VISTALL
 * @since 2026-09-23
 */
public class BuildTreeConsoleView extends BaseBuildTreeConsoleView implements OccurenceNavigator {
    private static final String PLACE = "BuildView";
    private static final String CONSOLE_PLACE = "BuildConsole";

    private static final String PROPORTION_PROPERTY = "BuildView.Tree.Proportion";
    private static final int DEFAULT_PROPORTION = 33;

    private static final int RUNNING_UPDATE_MILLIS = 1000;
    private static final int PROBLEMS_UPDATE_MILLIS = 200;

    private final ConsoleViewHandler myConsoleViewHandler;
    private final Tree<ExecutionNodeImpl> myTree;
    private final TwoComponentSplitLayout myRoot;

    /**
     * Which row of the tree stands for which node. A node changes long after the row was built, and the tree
     * is told to re-read that row rather than the whole of it.
     */
    private final Map<ExecutionNodeImpl, TreeNode<ExecutionNodeImpl>> myTreeNodes = new ConcurrentHashMap<>();

    /**
     * The nodes opened without being asked for. Each is opened once, so one the user closed stays closed.
     */
    private final Set<ExecutionNodeImpl> myAutoExpanded = ConcurrentHashMap.newKeySet();

    private final AtomicBoolean myProblemsUpdateQueued = new AtomicBoolean();
    private volatile Problems myProblems = new Problems(List.of(), Map.of());

    /**
     * The node the problems are gone through from. The tree selects a node a while after it is asked to, and a key pressed
     * meanwhile goes on from the problem it was asked for rather than from the one still selected.
     */
    private @Nullable ExecutionNodeImpl myOccurenceNode;

    /**
     * @param executionConsole the console of the build as a whole, shown for its root
     */
    @RequiredUIAccess
    public BuildTreeConsoleView(Project project, BuildDescriptor buildDescriptor, ExecutionConsole executionConsole) {
        super(project, buildDescriptor);

        myTree = Tree.create(getRootElement(), new BuildTreeModel(), new InvokerTreeExecutor());
        myTree.setSpeedSearchConverter(node -> {
            ExecutionNodeImpl value = node.getValue();
            return value == null ? "" : value.getName();
        });
        myTree.addContextMenuListener(this::showContextMenu);
        // a node with nowhere to go to leaves the key to the tree
        EmptyAction.registerWithShortcutSet(IdeActions.ACTION_EDIT_SOURCE, CommonShortcuts.ENTER, myTree);

        myConsoleViewHandler = new ConsoleViewHandler(
            project,
            getBuildProgressRootNode(),
            executionConsole,
            myBuildDescriptor.getExecutionFilters()
        );
        Disposer.register(this, myConsoleViewHandler);

        myTree.addSelectListener(event -> {
            TreeNode<ExecutionNodeImpl> selected = myTree.getSelectedNode();
            myOccurenceNode = selected == null ? null : selected.getValue();
            myConsoleViewHandler.setNode(myOccurenceNode);
        });

        ApplicationPropertiesComponent properties = ApplicationPropertiesComponent.getInstance();

        myRoot = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        // the actions of a build read the project and the selected node from the context of the component
        // they sit next to, and a component answers for that only when it carries a provider
        myRoot.putUserData(UiDataProvider.KEY, this::fillData);
        myRoot.setFirstComponent(ScrollableLayout.create(myTree));
        myRoot.setSecondComponent(myConsoleViewHandler.getUIComponent());
        myRoot.setProportion(properties.getInt(PROPORTION_PROPERTY, DEFAULT_PROPORTION));
        myRoot.addSplitProportionChangedListener(
            event -> properties.setValue(PROPORTION_PROPERTY, event.getProportion(), DEFAULT_PROPORTION)
        );

        BuildTreeFilters.install(this);
    }

    protected void fillData(DataSink sink) {
        sink.set(HelpManager.HELP_ID, "reference.build.tool.window");
        sink.set(Project.KEY, myProject);
        sink.set(OccurenceNavigator.KEY, this);
        sink.lazy(Navigatable.KEY, () -> {
            List<Navigatable> navigatables = getSelectedNavigatables();
            return navigatables.size() == 1 ? navigatables.get(0) : null;
        });
        sink.lazy(Navigatable.KEY_OF_ARRAY, () -> {
            List<Navigatable> navigatables = getSelectedNavigatables();
            return navigatables.isEmpty() ? null : navigatables.toArray(Navigatable[]::new);
        });
    }

    private class BuildTreeModel implements TreeModel<ExecutionNodeImpl> {
        @Override
        public void buildChildren(
            Function<ExecutionNodeImpl, TreeNode<ExecutionNodeImpl>> nodeFactory,
            @Nullable ExecutionNodeImpl parentValue
        ) {
            ExecutionNodeImpl parent = parentValue == null ? getRootElement() : parentValue;

            for (ExecutionNodeImpl child : parent.getChildList()) {
                TreeNode<ExecutionNodeImpl> treeNode = nodeFactory.apply(child);
                treeNode.setLeaf(child.getChildList().isEmpty());
                treeNode.setRenderer((value, presentation) -> {
                    presentation.withIcon(value.getPresentableIcon());

                    String title = value.getTitle();
                    if (title != null && !title.isEmpty()) {
                        presentation.append(LocalizeValue.of(title + ": "), TextAttribute.REGULAR_BOLD);
                    }

                    String name = value.getName();
                    if (name != null && !name.isEmpty()) {
                        presentation.append(LocalizeValue.of(name));
                    }

                    String hint = value.getCurrentHint();
                    if (hint != null && !hint.isEmpty()) {
                        presentation.append(LocalizeValue.of((name == null || name.isEmpty() ? "" : " ") + hint), TextAttribute.GRAY);
                    }

                    String duration = value.getDuration();
                    if (duration != null) {
                        presentation.withSuffix(LocalizeValue.of(duration), null);
                    }
                });

                myTreeNodes.put(child, treeNode);
            }
        }

        @Override
        public boolean onDoubleClick(Tree<ExecutionNodeImpl> tree, TreeNode<ExecutionNodeImpl> node) {
            ExecutionNodeImpl value = node.getValue();
            List<Navigatable> navigatables = value == null ? List.of() : value.getNavigatables();
            if (navigatables.size() != 1 || !navigatables.get(0).calcNavigateOptions().canNavigateToSource()) {
                return true;
            }
            NavigationRunner.navigate(myProject, navigatables.get(0), true);
            return false;
        }
    }

    /**
     * The tree reads its model on the same thread the nodes are built and changed on, which is what lets the
     * model be walked without locking.
     */
    private class InvokerTreeExecutor implements TreeExecutor {
        @Override
        public <T> CompletableFuture<T> execute(Tree<?> tree, Supplier<T> task) {
            CompletableFuture<T> result = new CompletableFuture<>();
            myInvoker.invokeLater(() -> {
                try {
                    result.complete(task.get());
                }
                catch (Throwable e) {
                    result.completeExceptionally(e);
                }
            });
            return result;
        }
    }

    @Override
    protected void scheduleUpdate(ExecutionNodeImpl executionNode, boolean parentStructureChanged) {
        ExecutionNodeImpl node =
            (executionNode.getParent() == null || !parentStructureChanged) ? executionNode : executionNode.getParent();
        // read here, on the thread of the nodes
        boolean autoExpand = parentStructureChanged
            && executionNode.isAutoExpandNode()
            && executionNode.getParent() != null
            && !executionNode.getChildList().isEmpty()
            && myAutoExpanded.add(executionNode);

        if (parentStructureChanged) {
            queueProblemsUpdate();
        }

        onUI(() -> {
            refresh(node, parentStructureChanged);
            if (autoExpand) {
                findTreeNode(executionNode).thenAccept(treeNode -> onUI(() -> {
                    if (treeNode != null) {
                        myTree.expand(treeNode);
                    }
                }));
            }
        });
    }

    @RequiredUIAccess
    private void refresh(ExecutionNodeImpl node, boolean structure) {
        // a node the tree built no row for yet is read along with the closest level which has one
        boolean refreshChildren = structure;
        for (ExecutionNodeImpl current = node; current != null && current.getParent() != null; current = current.getParent()) {
            TreeNode<ExecutionNodeImpl> treeNode = myTreeNodes.get(current);
            if (treeNode != null) {
                myTree.refreshItem(treeNode, refreshChildren);
                return;
            }
            refreshChildren = true;
        }

        TreeNode<ExecutionNodeImpl> rootNode = myTree.getRootNode();
        if (rootNode == null) {
            myTree.refreshAll();
        }
        else {
            myTree.refreshItem(rootNode, true);
        }
    }

    private void onUI(@RequiredUIAccess Runnable task) {
        myProject.getUIAccess().give(() -> {
            if (!myProject.isDisposed() && !isDisposed()) {
                task.run();
            }
        });
    }

    /**
     * Walks down to the row of the node, building the levels above it which were not opened yet.
     */
    private CompletableFuture<@Nullable TreeNode<ExecutionNodeImpl>> findTreeNode(ExecutionNodeImpl node) {
        Deque<ExecutionNodeImpl> path = new ArrayDeque<>();
        for (ExecutionNodeImpl current = node; current != null && current.getParent() != null; current = current.getParent()) {
            path.addFirst(current);
        }

        CompletableFuture<@Nullable TreeNode<ExecutionNodeImpl>> result = CompletableFuture.completedFuture(myTree.getRootNode());
        for (ExecutionNodeImpl step : path) {
            result = result.thenCompose(parent -> parent == null
                ? CompletableFuture.completedFuture(null)
                : parent.findChild(value -> value == step));
        }
        return result.exceptionally(error -> null);
    }

    @Override
    protected void invalidateAll(boolean structure, @Nullable Runnable after) {
        onUI(() -> {
            CompletableFuture<?> refreshed = myTree.refreshAll();
            if (after != null) {
                refreshed.whenComplete((ignored, throwable) -> after.run());
            }
        });
    }

    @Override
    protected void makeNodeVisible(ExecutionNodeImpl node) {
        ExecutionNodeImpl parent = node.getParent();
        if (parent == null) {
            return;
        }
        onUI(() -> findTreeNode(parent).thenAccept(treeNode -> onUI(() -> {
            if (treeNode != null) {
                myTree.expand(treeNode);
            }
        })));
    }

    @Override
    protected void selectNode(ExecutionNodeImpl node) {
        onUI(() -> findTreeNode(node).thenAccept(treeNode -> onUI(() -> {
            if (treeNode != null) {
                myTree.select(treeNode);
            }
        })));
    }

    @Override
    protected void buildStarted() {
        if (!myProject.getUIAccess().isHeadless()) {
            myInvoker.invokeLater(this::updateRunning, RUNNING_UPDATE_MILLIS);
        }
    }

    /**
     * How long a running step takes changes without an event telling it.
     */
    private void updateRunning() {
        if (isDisposed() || myFinishedBuildEventReceived.get()) {
            return;
        }
        for (ExecutionNodeImpl node : nodesMap.values()) {
            if (node.isRunning()) {
                scheduleUpdate(node, false);
            }
        }
        myInvoker.invokeLater(this::updateRunning, RUNNING_UPDATE_MILLIS);
    }

    @RequiredUIAccess
    private void showContextMenu(ContextMenuEvent event) {
        DefaultActionGroup group = new DefaultActionGroup();

        List<AnAction> restartActions = myBuildDescriptor.getRestartActions();
        if (!restartActions.isEmpty()) {
            group.addAll(restartActions);
            group.addSeparator();
        }

        ActionManager actionManager = ActionManager.getInstance();
        group.add(actionManager.getAction(IdeActions.ACTION_EDIT_SOURCE));
        group.addSeparator();

        TreeNode<ExecutionNodeImpl> selected = myTree.getSelectedNode();
        ExecutionNodeImpl selectedNode = selected == null ? null : selected.getValue();
        if (selectedNode != null) {
            List<AnAction> contextActions = myBuildDescriptor.getContextActions(selectedNode);
            if (!contextActions.isEmpty()) {
                group.addAll(contextActions);
                group.addSeparator();
            }
        }

        group.addAll(BuildTreeFilters.createFilteringActionsGroup(this));
        group.addSeparator();

        CommonActionsManager commonActions = CommonActionsManager.getInstance();
        group.add(commonActions.createPrevOccurenceAction(this));
        group.add(commonActions.createNextOccurenceAction(this));

        ActionPopupMenu menu = actionManager.createActionPopupMenu(PLACE, group);
        menu.setTargetComponent(myTree);
        menu.show(event.getComponent(), event.getInputDetails().getX(), event.getInputDetails().getY());
    }

    private List<Navigatable> getSelectedNavigatables() {
        List<Navigatable> navigatables = new ArrayList<>();
        for (TreeNode<ExecutionNodeImpl> selected : myTree.getSelectedNodes()) {
            ExecutionNodeImpl node = selected.getValue();
            if (node != null) {
                navigatables.addAll(node.getNavigatables());
            }
        }
        return navigatables;
    }

    // region the problems of the build, one after another

    /**
     * @param positions for every node, the index of the first problem at it or after it
     */
    private record Problems(List<Problem> list, Map<ExecutionNodeImpl, Integer> positions) {
    }

    private record Problem(ExecutionNodeImpl node, Navigatable navigatable) {
    }

    private void queueProblemsUpdate() {
        if (myProblemsUpdateQueued.compareAndSet(false, true)) {
            myInvoker.invokeLater(() -> {
                myProblemsUpdateQueued.set(false);
                List<Problem> list = new ArrayList<>();
                Map<ExecutionNodeImpl, Integer> positions = new IdentityHashMap<>();
                collectProblems(getRootElement(), list, positions);
                myProblems = new Problems(list, positions);
            }, PROBLEMS_UPDATE_MILLIS);
        }
    }

    private static void collectProblems(ExecutionNodeImpl node, List<Problem> list, Map<ExecutionNodeImpl, Integer> positions) {
        positions.put(node, list.size());
        List<ExecutionNodeImpl> children = node.getChildList();
        if (children.isEmpty()) {
            List<Navigatable> navigatables = node.hasWarnings() || node.isFailed() ? node.getNavigatables() : List.of();
            if (!navigatables.isEmpty()) {
                list.add(new Problem(node, navigatables.get(0)));
            }
            return;
        }
        for (ExecutionNodeImpl child : children) {
            collectProblems(child, list, positions);
        }
    }

    private int getOccurenceIndex(Problems problems, boolean next) {
        ExecutionNodeImpl node = myOccurenceNode;
        int position = node == null ? 0 : problems.positions().getOrDefault(node, 0);
        if (!next) {
            return position - 1;
        }
        boolean atProblem = position < problems.list().size() && problems.list().get(position).node() == node;
        return atProblem ? position + 1 : position;
    }

    private boolean hasOccurence(boolean next) {
        Problems problems = myProblems;
        int index = getOccurenceIndex(problems, next);
        return index >= 0 && index < problems.list().size();
    }

    private @Nullable OccurenceInfo goOccurence(boolean next) {
        Problems problems = myProblems;
        int index = getOccurenceIndex(problems, next);
        if (index < 0 || index >= problems.list().size()) {
            return null;
        }
        Problem problem = problems.list().get(index);
        myOccurenceNode = problem.node();
        selectNode(problem.node());
        return new OccurenceInfo(problem.navigatable(), index + 1, problems.list().size());
    }

    @Override
    public boolean hasNextOccurence() {
        return hasOccurence(true);
    }

    @Override
    public boolean hasPreviousOccurence() {
        return hasOccurence(false);
    }

    @Override
    public @Nullable OccurenceInfo goNextOccurence() {
        return goOccurence(true);
    }

    @Override
    public @Nullable OccurenceInfo goPreviousOccurence() {
        return goOccurence(false);
    }

    @Override
    public String getNextOccurenceActionName() {
        return IdeLocalize.actionNextProblem().get();
    }

    @Override
    public String getPreviousOccurenceActionName() {
        return IdeLocalize.actionPreviousProblem().get();
    }

    // endregion

    @Override
    protected BuildNodeConsoleHandler getConsoleHandler() {
        return myConsoleViewHandler;
    }

    @Override
    public AnAction[] createConsoleActions() {
        return AnAction.EMPTY_ARRAY;
    }

    @Override
    public @Nullable Component getUIComponent() {
        return myRoot;
    }

    @Override
    public @Nullable Component getUIPreferredFocusableComponent() {
        return myTree;
    }

    @Override
    public void clear() {
        myConsoleViewHandler.clear();
    }

    @Override
    public void dispose() {
        super.dispose();
        myTreeNodes.clear();
        myAutoExpanded.clear();
    }

    /**
     * The consoles of the nodes, one per node, of which the selected one is on screen.
     */
    private static class ConsoleViewHandler implements BuildNodeConsoleHandler {
        private final Project myProject;
        private final List<Filter> myExecutionConsoleFilters;

        /**
         * Guards what a node printed against its console being created: nothing may land between the two.
         */
        private final Object myLock = new Object();
        private final Map<ExecutionNodeImpl, ExecutionConsole> myConsoles = new HashMap<>();
        private final Map<ExecutionNodeImpl, List<Consumer<? super BuildTextConsole>>> myDeferredOutput = new HashMap<>();
        private final Map<ExecutionNodeImpl, ActionGroup> myCustomActions = new ConcurrentHashMap<>();

        private final DockLayout myRoot;
        private final WrappedLayout myConsoleHolder;
        private final ProgressBar myProgressBar;
        private final DefaultActionGroup myTextConsoleActions = new DefaultActionGroup();
        private final DefaultActionGroup myToolbarActions = new DefaultActionGroup();
        private final ActionToolbar myToolbar;

        private volatile @Nullable ExecutionNodeImpl myExecutionNode;
        private volatile ExecutionConsole myCurrentConsole;

        @RequiredUIAccess
        private ConsoleViewHandler(
            Project project,
            ExecutionNodeImpl buildProgressRootNode,
            ExecutionConsole executionConsole,
            List<Filter> executionConsoleFilters
        ) {
            myProject = project;
            myExecutionConsoleFilters = executionConsoleFilters;

            myConsoles.put(buildProgressRootNode, executionConsole);
            myCurrentConsole = executionConsole;

            myTextConsoleActions.add(new ToggleUseSoftWrapsToolbarAction(SoftWrapAppliancePlaces.CONSOLE) {
                @Override
                protected @Nullable Editor getEditor(AnActionEvent e) {
                    return getCurrentEditor();
                }
            });
            myTextConsoleActions.add(new ScrollToTheEndAction());
            myToolbarActions.addAll(myTextConsoleActions);

            myConsoleHolder = WrappedLayout.create();
            myConsoleHolder.set(executionConsole.getUIComponent());

            myProgressBar = ProgressBar.create();
            myProgressBar.setMinimum(0);
            myProgressBar.setMaximum(100);
            myProgressBar.setVisible(false);

            myToolbar = ActionToolbarFactory.getInstance()
                .createActionToolbar(CONSOLE_PLACE, myToolbarActions, ActionToolbar.Style.VERTICAL);

            myRoot = DockLayout.create();
            myRoot.top(myProgressBar);
            myRoot.center(myConsoleHolder);
            myRoot.right(myToolbar.getUIComponent());
            myToolbar.setTargetUIComponent(myRoot);
        }

        private Component getUIComponent() {
            return myRoot;
        }

        private @Nullable Editor getCurrentEditor() {
            return myCurrentConsole instanceof ConsoleView consoleView ? consoleView.getEditor() : null;
        }

        @Override
        public boolean setNode(@Nullable ExecutionNodeImpl node) {
            if (myProject.isDisposed() || node == null) {
                return false;
            }
            if (node == myExecutionNode) {
                return true;
            }

            myExecutionNode = node;

            myProject.getUIAccess().give(() -> {
                if (myProject.isDisposed() || Disposer.isDisposed(this) || myExecutionNode != node) {
                    return;
                }

                ExecutionConsole console = getOrCreateConsole(node);
                myCurrentConsole = console;
                myConsoleHolder.set(console.getUIComponent());

                myToolbarActions.removeAll();
                if (console instanceof ConsoleView) {
                    myToolbarActions.addAll(myTextConsoleActions);
                }
                ActionGroup customActions = myCustomActions.get(node);
                if (customActions != null) {
                    myToolbarActions.removeAll();
                    myToolbarActions.add(customActions);
                }
                myToolbar.updateActionsImmediately();
            });

            return true;
        }

        private ExecutionConsole getOrCreateConsole(ExecutionNodeImpl node) {
            synchronized (myLock) {
                ExecutionConsole console = myConsoles.get(node);
                if (console != null) {
                    return console;
                }

                BuildTextConsole textConsole = BuildTextConsoleFactory.getInstance().create(myProject, true, myExecutionConsoleFilters);
                Disposer.register(this, textConsole);
                myConsoles.put(node, textConsole);

                List<Consumer<? super BuildTextConsole>> deferred = myDeferredOutput.remove(node);
                if (deferred != null) {
                    deferred.forEach(consumer -> consumer.accept(textConsole));
                }

                return textConsole;
            }
        }

        @Override
        public boolean hasNode() {
            return myExecutionNode != null;
        }

        @Override
        public void addOutput(ExecutionNodeImpl node, Object buildId, BuildEvent event) {
            addOutput(node, view -> view.onEvent(buildId, event));
        }

        @Override
        public void addOutput(ExecutionNodeImpl node, String text, boolean stdOut) {
            addOutput(node, view -> view.append(text, stdOut));
        }

        @Override
        public void addOutput(ExecutionNodeImpl node, Failure failure) {
            addOutput(node, view -> view.append(failure));
        }

        private void addOutput(ExecutionNodeImpl node, Consumer<? super BuildTextConsole> consumer) {
            synchronized (myLock) {
                ExecutionConsole console = myConsoles.get(node);
                if (console instanceof BuildTextConsole textConsole) {
                    consumer.accept(textConsole);
                }
                else if (console == null) {
                    // the console of a node is built when the node is first shown, so what it printed before that
                    // is kept until there is something to print it into
                    myDeferredOutput.computeIfAbsent(node, key -> new ArrayList<>()).add(consumer);
                }
            }
        }

        @Override
        public void maybeAddExecutionConsole(ExecutionNodeImpl node, BuildEventPresentationData presentationData) {
            ExecutionConsole executionConsole = presentationData.getExecutionConsole();
            if (executionConsole == null) {
                return;
            }

            Disposer.register(this, executionConsole);
            ActionGroup actions = presentationData.consoleToolbarActions();
            if (actions != null) {
                myCustomActions.put(node, actions);
            }
            synchronized (myLock) {
                myConsoles.put(node, executionConsole);
            }
        }

        @Override
        public void updateProgressBar(long total, long progress) {
            myProject.getUIAccess().give(() -> {
                if (total == progress) {
                    myProgressBar.setVisible(false);
                    return;
                }
                boolean determinate = total > 0 && progress > 0;
                myProgressBar.setIndeterminate(!determinate);
                if (determinate) {
                    myProgressBar.setValue((int) (progress * 100 / total));
                    myProgressBar.setVisible(true);
                }
            });
        }

        @Override
        public void stopProgressBar() {
            myProject.getUIAccess().give(() -> myProgressBar.setVisible(false));
        }

        @Override
        public void clear() {
            myProject.getUIAccess().give(() -> myConsoleHolder.set((Component) null));
        }

        @Override
        public @Nullable ExecutionConsole getCurrentConsole() {
            return myCurrentConsole;
        }

        @Override
        public void dispose() {
            synchronized (myLock) {
                myDeferredOutput.clear();
                myConsoles.clear();
            }
            myCustomActions.clear();
        }

        private class ScrollToTheEndAction extends AsyncToggleAction implements DumbAware {
            private ScrollToTheEndAction() {
                super(
                    ActionLocalize.actionEditorconsolescrolltotheendText(),
                    LocalizeValue.empty(),
                    PlatformIconGroup.runconfigurationsScroll_down()
                );
            }

            @Override
            public CoroutineStep<Object, Boolean> isSelectedAsync(AnActionEvent e) {
                return UIAction.apply((input, continuation) -> {
                    Editor editor = getCurrentEditor();
                    if (editor == null || editor.isDisposed()) {
                        return false;
                    }
                    Document document = editor.getDocument();
                    return document.getLineCount() == 0
                        || document.getLineNumber(editor.getCaretModel().getOffset()) == document.getLineCount() - 1;
                });
            }

            @Override
            @RequiredUIAccess
            public void setSelected(AnActionEvent e, boolean state) {
                Editor editor = getCurrentEditor();
                if (editor == null) {
                    return;
                }
                if (state) {
                    EditorUtil.scrollToTheEnd(editor);
                    return;
                }
                int lastLine = Math.max(0, editor.getDocument().getLineCount() - 1);
                LogicalPosition current = editor.getCaretModel().getLogicalPosition();
                editor.getCaretModel()
                    .moveToLogicalPosition(new LogicalPosition(Math.max(0, Math.min(current.line, lastLine - 1)), current.column));
            }
        }
    }
}
