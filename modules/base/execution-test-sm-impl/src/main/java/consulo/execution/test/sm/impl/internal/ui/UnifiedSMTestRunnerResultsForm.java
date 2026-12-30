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
package consulo.execution.test.sm.impl.internal.ui;

import consulo.execution.test.action.ToggleModelActionProvider;
import consulo.navigation.NavigationRunner;
import consulo.execution.test.sm.ui.PropagateSelectionHandler;
import consulo.execution.test.sm.ui.SMTestRunnerResultsViewer;
import consulo.execution.test.sm.ui.TestResultsViewer;
import consulo.execution.test.sm.ui.TestsPresentationUtil;
import consulo.application.ReadAction;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.test.*;
import consulo.execution.test.action.TestFrameworkActions;
import consulo.execution.test.action.ToggleModelAction;
import consulo.execution.test.localize.ExecutionTestLocalize;
import consulo.execution.test.sm.runner.SMTestProxy;
import consulo.execution.test.ui.TestResultsPanel;
import consulo.execution.test.impl.internal.ui.TestToolbarActions;
import consulo.execution.test.impl.internal.ui.UnifiedTestStatusLine;
import consulo.execution.ui.console.ConsoleView;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.*;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.*;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.util.lang.Comparing;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The results of a test run drawn by the unified UI: the tree of the tests, the output of the selected one and the
 * status line of the run. What a run counts and how it ends is kept by the {@link SMTestRunnerResultsController}.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public class UnifiedSMTestRunnerResultsForm implements SMTestRunnerResultsViewer, TestResultsPanel {
    private final Project myProject;
    private final TestConsoleProperties myProperties;
    private final ConsoleView myConsole;
    private final AnAction[] myConsoleActions;
    private final SMTestRunnerResultsController myController;

    /**
     * Which row of the tree stands for which test. A test changes long after its row was built, and the tree is told
     * to re-read that row rather than the whole of it.
     */
    private final Map<SMTestProxy, TreeNode<SMTestProxy>> myTreeNodes = new ConcurrentHashMap<>();

    /**
     * The tests whose rows are to be re-read, with whether their children are to be re-read too - many events of a
     * run come at once, and the tree is updated once for all of them.
     */
    private final Map<SMTestProxy, Boolean> myPendingRefresh = new LinkedHashMap<>();
    private boolean myRefreshQueued;

    private final List<ToggleModelAction> myModelActions = new ArrayList<>();
    private final List<Consumer<@Nullable AbstractTestProxy>> mySelectionListeners = new CopyOnWriteArrayList<>();

    private Filter myFilter = Filter.NO_FILTER;
    private boolean mySortByDuration;
    private volatile SMTestRunnerResultsController.StatusColor myStatusColor = SMTestRunnerResultsController.StatusColor.PASSED;
    private @Nullable PropagateSelectionHandler myShowStatisticForProxyHandler;

    private @Nullable Tree<SMTestProxy> myTree;
    private @Nullable UnifiedTestStatusLine myStatusLine;
    private @Nullable TwoComponentSplitLayout myRoot;
    private boolean myDisposed;

    public UnifiedSMTestRunnerResultsForm(ConsoleView console, AnAction[] consoleActions, TestConsoleProperties consoleProperties) {
        myProject = consoleProperties.getProject();
        myProperties = consoleProperties;
        myConsole = console;
        myConsoleActions = consoleActions;
        myController = new SMTestRunnerResultsController(consoleProperties, this, new UnifiedView());
    }

    @Override
    @RequiredUIAccess
    public void initUI() {
        Tree<SMTestProxy> tree = Tree.create(null, new TestsTreeModel(), TreeExecutor.uiThread());
        myTree = tree;
        tree.addSelectListener(event -> {
            SMTestProxy selected = getSelectedTest();
            for (Consumer<@Nullable AbstractTestProxy> listener : mySelectionListeners) {
                listener.accept(selected);
            }
        });

        UnifiedTestStatusLine statusLine = new UnifiedTestStatusLine();
        myStatusLine = statusLine;

        DefaultActionGroup actionGroup = new DefaultActionGroup();
        TestToolbarActions.addFilterAndSortActions(actionGroup, myProperties, myModelActions);
        actionGroup.addSeparator();
        actionGroup.add(new ExpandAllAction());
        actionGroup.add(new CollapseAllAction());
        myProperties.getProject().getApplication().getExtensionPoint(ToggleModelActionProvider.class).forEach(provider -> {
            ToggleModelAction action = provider.createToggleModelAction(myProperties);
            myModelActions.add(action);
            actionGroup.add(action);
        });

        DefaultActionGroup secondaryGroup = new DefaultActionGroup();
        secondaryGroup.setPopup(true);
        secondaryGroup.getTemplatePresentation().setIcon(PlatformIconGroup.generalGearplain());
        TestToolbarActions.addTrackActions(secondaryGroup, myProperties);
        secondaryGroup.addSeparator();
        TestToolbarActions.addSelectFirstFailedAction(secondaryGroup, myProperties);
        actionGroup.add(secondaryGroup);

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.TESTTREE_VIEW_TOOLBAR, actionGroup, ActionToolbar.Style.HORIZONTAL);

        DockLayout left = DockLayout.create();
        left.top(toolbar.getUIComponent());
        left.center(tree);

        DockLayout right = DockLayout.create();
        right.top(statusLine.getComponent());
        Component console = myConsole.getUIComponent();
        if (console != null) {
            right.center(console);
        }
        if (myConsoleActions.length > 0) {
            ActionToolbar consoleToolbar = ActionToolbarFactory.getInstance()
                .createActionToolbar(ActionPlaces.UNKNOWN, new DefaultActionGroup(myConsoleActions), ActionToolbar.Style.VERTICAL);
            if (console != null) {
                consoleToolbar.setTargetUIComponent(console);
            }
            consoleToolbar.updateActionsAsync();
            right.right(consoleToolbar.getUIComponent());
        }

        TwoComponentSplitLayout root = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        root.setFirstComponent(left);
        root.setSecondComponent(right);
        root.setProportion(25);
        // the actions of the test runner read the model and the selected test from the context of the component
        root.putUserData(UiDataProvider.KEY, sink -> {
            sink.set(TestFrameworkRunningModel.KEY, this);
            SMTestProxy selected = getSelectedTest();
            if (selected != null) {
                TestsUIUtil.uiSnapshot(sink, selected, this);
            }
        });
        myRoot = root;

        toolbar.setTargetUIComponent(root);
        toolbar.updateActionsAsync();

        TestFrameworkActions.installFilterAction(this);
        for (ToggleModelAction action : myModelActions) {
            action.setModel(this);
        }
        TestFrameworkActions.addPropertyListener(TestConsoleProperties.SORT_ALPHABETICALLY, value -> rebuild(), this, false);
        TestFrameworkActions.addPropertyListener(
            TestConsoleProperties.SORT_BY_DURATION,
            value -> {
                mySortByDuration = value;
                rebuild();
            },
            this,
            true
        );
    }

    @Override
    public Component getUIComponent() {
        return Objects.requireNonNull(myRoot, "initUI() was not called");
    }

    @Override
    public @Nullable Component getPreferredFocusableComponent() {
        return myTree;
    }

    @Override
    public @Nullable SMTestProxy getSelectedTest() {
        Tree<SMTestProxy> tree = myTree;
        TreeNode<SMTestProxy> node = tree == null ? null : tree.getSelectedNode();
        return node == null ? null : node.getValue();
    }

    private class TestsTreeModel implements TreeModel<SMTestProxy> {
        @Override
        public void buildChildren(Function<SMTestProxy, TreeNode<SMTestProxy>> nodeFactory, @Nullable SMTestProxy parentValue) {
            List<? extends SMTestProxy> children;
            if (parentValue == null) {
                // the tree does not show its root, so the root of the run is the one row of the top level
                children = List.of(myController.getTestsRootNode());
            }
            else {
                children = sort(parentValue.getChildren(myFilter));
            }

            for (SMTestProxy child : children) {
                TreeNode<SMTestProxy> treeNode = nodeFactory.apply(child);
                treeNode.setLeaf(!child.isSuite() && !(child instanceof SMTestProxy.SMRootTestProxy));
                treeNode.setRenderer((value, presentation) -> TestsPresentationUtil.formatNode(value, myProperties, presentation));
                myTreeNodes.put(child, treeNode);
            }
        }

        @Override
        public boolean onDoubleClick(Tree<SMTestProxy> tree, TreeNode<SMTestProxy> node) {
            SMTestProxy test = node.getValue();
            if (test == null || !test.isLeaf()) {
                return true;
            }
            navigate(test);
            return false;
        }
    }

    private List<? extends SMTestProxy> sort(List<? extends SMTestProxy> children) {
        if (mySortByDuration) {
            List<SMTestProxy> sorted = new ArrayList<>(children);
            sorted.sort((o1, o2) -> Comparing.compare(o2.getDuration(), o1.getDuration()));
            return sorted;
        }
        if (TestConsoleProperties.SORT_ALPHABETICALLY.value(myProperties)) {
            List<SMTestProxy> sorted = new ArrayList<>(children);
            sorted.sort(Comparator.comparing(SMTestProxy::getName, String.CASE_INSENSITIVE_ORDER));
            return sorted;
        }
        return children;
    }

    /**
     * Opens the source of the test - where it is, is found under a read lock off the UI thread.
     */
    private void navigate(SMTestProxy test) {
        CompletableFuture.supplyAsync(
            () -> ReadAction.compute(() -> TestsUIUtil.getOpenFileDescriptor(test, this)),
            AppExecutorUtil.getAppExecutorService()
        ).whenComplete((navigatable, throwable) -> {
            if (navigatable != null) {
                myProject.getUIAccess().give(() -> {
                    if (navigatable.calcNavigateOptions().canNavigate()) {
                        NavigationRunner.navigate(myProject, navigatable, true);
                    }
                });
            }
        });
    }

    /**
     * Re-reads the row of the test and of its parents, which show how their children went.
     */
    private void refreshWithParents(SMTestProxy test, boolean children) {
        synchronized (myPendingRefresh) {
            SMTestProxy current = test;
            boolean withChildren = children;
            while (current != null) {
                myPendingRefresh.merge(current, withChildren, Boolean::logicalOr);
                current = current.getParent();
                withChildren = false;
            }
            if (myRefreshQueued) {
                return;
            }
            myRefreshQueued = true;
        }
        myProject.getUIAccess().give(this::flushRefresh);
    }

    @RequiredUIAccess
    private void flushRefresh() {
        Map<SMTestProxy, Boolean> pending;
        synchronized (myPendingRefresh) {
            pending = new LinkedHashMap<>(myPendingRefresh);
            myPendingRefresh.clear();
            myRefreshQueued = false;
        }

        Tree<SMTestProxy> tree = myTree;
        if (tree == null || myDisposed) {
            return;
        }

        for (Map.Entry<SMTestProxy, Boolean> entry : pending.entrySet()) {
            TreeNode<SMTestProxy> treeNode = myTreeNodes.get(entry.getKey());
            if (treeNode != null) {
                tree.refreshItem(treeNode, entry.getValue());
            }
        }

        TreeNode<SMTestProxy> rootNode = myTreeNodes.get(myController.getTestsRootNode());
        if (rootNode != null) {
            tree.expand(rootNode);
        }
    }

    private void rebuild() {
        myProject.getUIAccess().give(() -> {
            Tree<SMTestProxy> tree = myTree;
            if (tree == null || myDisposed) {
                return;
            }
            myTreeNodes.clear();
            tree.refreshAll().whenComplete((o, throwable) -> myProject.getUIAccess().give(() -> {
                TreeNode<SMTestProxy> rootNode = myTreeNodes.get(myController.getTestsRootNode());
                if (rootNode != null) {
                    tree.expand(rootNode);
                }
            }));
        });
    }

    /**
     * Opens the rows down to the test, one level after the other since a row is built when its parent opens.
     *
     * @param includeSelf whether the row of the test is opened too
     */
    @RequiredUIAccess
    private CompletableFuture<@Nullable TreeNode<SMTestProxy>> reveal(AbstractTestProxy test, boolean includeSelf) {
        Tree<SMTestProxy> tree = myTree;
        if (tree == null) {
            return CompletableFuture.completedFuture(null);
        }

        List<SMTestProxy> path = new ArrayList<>();
        AbstractTestProxy current = test;
        while (current instanceof SMTestProxy proxy) {
            path.add(0, proxy);
            current = proxy.getParent();
        }

        CompletableFuture<@Nullable TreeNode<SMTestProxy>> result = CompletableFuture.completedFuture(null);
        for (int i = 0; i < path.size(); i++) {
            SMTestProxy step = path.get(i);
            boolean open = i < path.size() - 1 || includeSelf;
            result = result.thenCompose(ignored -> {
                CompletableFuture<@Nullable TreeNode<SMTestProxy>> next = new CompletableFuture<>();
                myProject.getUIAccess().give(() -> {
                    TreeNode<SMTestProxy> node = myTreeNodes.get(step);
                    if (node == null) {
                        next.complete(null);
                    }
                    else if (open && !node.isLeaf()) {
                        tree.expand(node).whenComplete((o, throwable) -> next.complete(node));
                    }
                    else {
                        next.complete(node);
                    }
                });
                return next;
            });
        }
        return result;
    }

    @RequiredUIAccess
    private void selectWithoutNotify(@Nullable AbstractTestProxy test, @Nullable Runnable onDone) {
        if (test == null) {
            return;
        }
        reveal(test, false).whenComplete((node, throwable) -> myProject.getUIAccess().give(() -> {
            Tree<SMTestProxy> tree = myTree;
            if (node != null && tree != null && !myDisposed) {
                tree.select(node);
            }
            if (onDone != null) {
                onDone.run();
            }
        }));
    }

    /**
     * The tree and the status line of the unified UI. The events of a run come on whatever thread runs them, and
     * what they change is drawn on the UI thread.
     */
    private class UnifiedView implements SMTestRunnerResultsController.View {
        @Override
        public void updateFromRoot() {
            rebuild();
        }

        @Override
        public void queueUpdate() {
            refreshWithParents(myController.getTestsRootNode(), true);
        }

        @Override
        public void testOrSuiteAdded(SMTestProxy testOrSuite) {
            SMTestProxy parent = testOrSuite.getParent();
            refreshWithParents(parent == null ? testOrSuite : parent, true);
        }

        @Override
        public void expand(SMTestProxy test) {
            myProject.getUIAccess().give(() -> reveal(test, true));
        }

        @Override
        public void select(AbstractTestProxy test, @Nullable Runnable onDone) {
            myProject.getUIAccess().give(() -> selectWithoutNotify(test, onDone));
        }

        @Override
        public void sortByDuration(boolean sort) {
            mySortByDuration = sort;
            rebuild();
        }

        @Override
        public SMTestRunnerResultsController.StatusColor getStatusColor() {
            return myStatusColor;
        }

        @Override
        public void setStatusColor(SMTestRunnerResultsController.StatusColor color) {
            if (color == SMTestRunnerResultsController.StatusColor.NONE) {
                return;
            }
            // read back right after it is set, so it is kept here rather than asked of the UI
            myStatusColor = color;
            UnifiedTestStatusLine statusLine = myStatusLine;
            if (statusLine == null) {
                return;
            }
            ProgressBarStyle tone = switch (color) {
                case PASSED -> ProgressBarStyle.SUCCESS;
                case FAILED -> ProgressBarStyle.ERROR;
                case TERMINATED, NONE -> null;
            };
            myProject.getUIAccess().give(() -> statusLine.setTone(tone));
        }

        @Override
        public void setFraction(double fraction) {
            UnifiedTestStatusLine statusLine = myStatusLine;
            if (statusLine != null) {
                myProject.getUIAccess().give(() -> statusLine.setFraction(fraction));
            }
        }

        @Override
        public void formatTestMessage(int total, int finished, int failed, int ignored, @Nullable Long duration, long endTime) {
            UnifiedTestStatusLine statusLine = myStatusLine;
            if (statusLine != null) {
                myProject.getUIAccess().give(() -> statusLine.formatTestMessage(total, finished, failed, ignored, duration, endTime));
            }
        }

        @Override
        public void setStatusText(String text) {
            UnifiedTestStatusLine statusLine = myStatusLine;
            if (statusLine != null) {
                myProject.getUIAccess().give(() -> statusLine.setText(text));
            }
        }
    }

    private class ExpandAllAction extends DumbAwareAction {
        ExpandAllAction() {
            super(ExecutionTestLocalize.actionExpandTestText(), LocalizeValue.empty(), PlatformIconGroup.actionsExpandall());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            Tree<SMTestProxy> tree = myTree;
            if (tree != null) {
                tree.expandAll();
            }
        }
    }

    private class CollapseAllAction extends DumbAwareAction {
        CollapseAllAction() {
            super(ExecutionTestLocalize.actionCollapseTestText(), LocalizeValue.empty(), PlatformIconGroup.actionsCollapseall());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            Tree<SMTestProxy> tree = myTree;
            if (tree != null) {
                tree.collapseAll();
            }
        }
    }

    // region SMTRunnerEventsListener

    @Override
    public void onTestingStarted(SMTestProxy.SMRootTestProxy testsRoot) {
        myController.onTestingStarted(testsRoot, this);
    }

    @Override
    public void onTestingFinished(SMTestProxy.SMRootTestProxy testsRoot) {
        myController.onTestingFinished(testsRoot, this);
        refreshWithParents(testsRoot, false);
    }

    @Override
    public void onTestsCountInSuite(int count) {
        myController.onTestsCountInSuite(count);
    }

    @Override
    public void onTestStarted(SMTestProxy test) {
        myController.onTestStarted(test);
    }

    @Override
    public void onTestFinished(SMTestProxy test) {
        myController.onTestFinished(test);
        refreshWithParents(test, false);
    }

    @Override
    public void onTestFailed(SMTestProxy test) {
        myController.onTestFailed(test);
        refreshWithParents(test, false);
    }

    @Override
    public void onTestIgnored(SMTestProxy test) {
        myController.onTestIgnored(test);
        refreshWithParents(test, false);
    }

    @Override
    public void onSuiteFinished(SMTestProxy suite) {
        refreshWithParents(suite, false);
    }

    @Override
    public void onSuiteStarted(SMTestProxy suite) {
        myController.onSuiteStarted(suite);
    }

    @Override
    public void onSuiteTreeNodeAdded(SMTestProxy testProxy) {
        myController.onSuiteTreeNodeAdded(testProxy);
    }

    @Override
    public void onSuiteTreeStarted(SMTestProxy suite) {
    }

    @Override
    public void onCustomProgressTestsCategory(@Nullable String categoryName, int testCount) {
        myController.onCustomProgressTestsCategory(categoryName, testCount);
    }

    @Override
    public void onCustomProgressTestStarted() {
        myController.onCustomProgressTestStarted();
    }

    @Override
    public void onCustomProgressTestFailed() {
        myController.onCustomProgressTestFailed();
    }

    @Override
    public void onCustomProgressTestFinished() {
        myController.onCustomProgressTestFinished();
    }

    // endregion

    // region TestResultsViewer

    @Override
    public SMTestProxy.SMRootTestProxy getTestsRootNode() {
        return myController.getTestsRootNode();
    }

    @Override
    @RequiredUIAccess
    public void selectAndNotify(@Nullable AbstractTestProxy proxy) {
        selectWithoutNotify(proxy, null);
    }

    @Override
    public void addEventsListener(EventsListener listener) {
        myController.addEventsListener(listener);
        Tree<SMTestProxy> tree = Objects.requireNonNull(myTree, "initUI() was not called");
        tree.addSelectListener(event -> listener.onSelected(getSelectedTest(), this, this));
    }

    @Override
    public void setShowStatisticForProxyHandler(PropagateSelectionHandler handler) {
        myShowStatisticForProxyHandler = handler;
    }

    /**
     * The statistics of the tests are not drawn by the unified UI yet.
     */
    @Override
    public void showStatisticsForSelectedProxy() {
    }

    // endregion

    // region TestFrameworkRunningModel

    @Override
    public TestConsoleProperties getProperties() {
        return myProperties;
    }

    @Override
    public void setFilter(Filter filter) {
        myFilter = filter;
        rebuild();
    }

    @Override
    public boolean isRunning() {
        return myController.isRunning();
    }

    @Override
    public void addSelectionListener(Consumer<@Nullable AbstractTestProxy> listener, Disposable parentDisposable) {
        mySelectionListeners.add(listener);
        Disposer.register(parentDisposable, () -> mySelectionListeners.remove(listener));
    }

    @Override
    public boolean hasTestSuites() {
        return !getRoot().getChildren().isEmpty();
    }

    @Override
    public AbstractTestProxy getRoot() {
        return myController.getTestsRootNode();
    }

    // endregion

    @Override
    public void dispose() {
        myDisposed = true;
        myShowStatisticForProxyHandler = null;
        myController.dispose();
        myTreeNodes.clear();
    }
}
