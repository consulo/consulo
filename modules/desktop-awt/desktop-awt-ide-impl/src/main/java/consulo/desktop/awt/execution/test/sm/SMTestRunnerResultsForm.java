/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.desktop.awt.execution.test.sm;

import consulo.desktop.awt.execution.test.TrackRunningTestUtil;
import consulo.desktop.awt.execution.test.AWTTestResultsPanel;
import consulo.execution.test.sm.impl.internal.ui.SMTestRunnerResultsController;
import consulo.execution.test.sm.ui.PropagateSelectionHandler;
import consulo.execution.test.sm.ui.SMTestRunnerResultsViewer;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.test.*;
import consulo.execution.test.action.ScrollToTestSourceAction;
import consulo.execution.test.sm.SMRunnerUtil;
import consulo.execution.test.sm.runner.SMTRunnerEventsAdapter;
import consulo.execution.test.sm.runner.SMTRunnerEventsListener;
import consulo.execution.test.sm.runner.SMTestProxy;
import consulo.desktop.awt.execution.test.sm.statistic.StatisticsPanel;

import consulo.desktop.awt.execution.test.TestTreeView;
import consulo.desktop.awt.execution.test.ToolbarPanel;
import consulo.navigation.Navigatable;
import consulo.project.Project;
import consulo.project.ui.internal.ProjectIdeFocusManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.JBColor;
import consulo.ui.ex.OpenSourceUtil;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.awt.ProgressBarColors;
import consulo.ui.ex.awt.util.Alarm;
import consulo.ui.ex.awt.util.Update;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.TreeSelectionListener;
import java.awt.*;
import java.util.List;
import java.util.*;
import java.util.function.Consumer;

/**
 * @author Roman Chernyatchik
 */
public class SMTestRunnerResultsForm extends AWTTestResultsPanel implements SMTestRunnerResultsViewer {
    private static final String DEFAULT_SM_RUNNER_SPLITTER_PROPERTY = "SMTestRunner.Splitter.Proportion";

    private SMTRunnerTestTreeView myTreeView;

    private SMTRunnerTreeBuilder myTreeBuilder;

    private PropagateSelectionHandler myShowStatisticForProxyHandler;

    private final Project myProject;

    private final SMTestRunnerResultsController myController;

    private StatisticsPanel myStatisticsPane;
    private SMTRunnerEventsListener myStatisticsListener = new SMTRunnerEventsAdapter();

    private Alarm myUpdateQueue;
    private Set<Update> myRequests = Collections.synchronizedSet(new HashSet<Update>());

    public SMTestRunnerResultsForm(JComponent console, TestConsoleProperties consoleProperties) {
        this(console, AnAction.EMPTY_ARRAY, consoleProperties, null);
    }

    public SMTestRunnerResultsForm(
        JComponent console,
        AnAction[] consoleActions,
        TestConsoleProperties consoleProperties,
        @Nullable String splitterPropertyName
    ) {
        super(
            console,
            consoleActions,
            consoleProperties,
            StringUtil.notNullize(splitterPropertyName, DEFAULT_SM_RUNNER_SPLITTER_PROPERTY),
            0.2f
        );
        myProject = consoleProperties.getProject();
        myController = new SMTestRunnerResultsController(consoleProperties, this, new SwingView());
    }

    @Override
    protected ToolbarPanel createToolbarPanel() {
        return new SMTRunnerToolbarPanel(myProperties, this, this);
    }

    @Override
    protected JComponent createTestTreeView() {
        myTreeView = new SMTRunnerTestTreeView();

        myTreeView.setLargeModel(true);
        myTreeView.attachToModel(this);
        myTreeView.setTestResultsViewer(this);

        SMTRunnerTreeStructure structure = new SMTRunnerTreeStructure(myProject, myController.getTestsRootNode());
        myTreeBuilder = new SMTRunnerTreeBuilder(myTreeView, structure);
        myTreeBuilder.setTestsComparator(TestConsoleProperties.SORT_ALPHABETICALLY.value(myProperties));
        Disposer.register(this, myTreeBuilder);

        TrackRunningTestUtil.installStopListeners(
            myTreeView,
            myProperties,
            testProxy -> {
                if (testProxy == null) {
                    return;
                }
                AbstractTestProxy selectedProxy = testProxy;
                //drill to the first leaf
                while (!testProxy.isLeaf()) {
                    List<? extends AbstractTestProxy> children = testProxy.getChildren();
                    if (!children.isEmpty()) {
                        AbstractTestProxy firstChild = children.get(0);
                        if (firstChild != null) {
                            testProxy = firstChild;
                            continue;
                        }
                    }
                    break;
                }

                //pretend the selection on the first leaf
                //so if test would be run, tracking would be restarted
                myController.setLastSelected(testProxy);

                //ensure scroll to source on explicit selection only
                if (ScrollToTestSourceAction.isScrollEnabled(SMTestRunnerResultsForm.this)) {
                    Navigatable descriptor = TestsUIUtil.getOpenFileDescriptor(selectedProxy, SMTestRunnerResultsForm.this);
                    if (descriptor != null) {
                        OpenSourceUtil.navigate(myProject, false, descriptor);
                    }
                }
            }
        );

        //TODO always hide root node
        //myTreeView.setRootVisible(false);
        myUpdateQueue = new Alarm(Alarm.ThreadToUse.POOLED_THREAD, this);
        return myTreeView;
    }

    @Override
    protected JComponent createStatisticsPanel() {
        // Statistics tab
        StatisticsPanel statisticsPane = new StatisticsPanel(myProject, this);
        // handler to select in results viewer by statistics pane events
        statisticsPane.addPropagateSelectionListener(createSelectMeListener());
        // handler to select test statistics pane by result viewer events
        setShowStatisticForProxyHandler(statisticsPane.createSelectMeListener());

        myStatisticsPane = statisticsPane;
        // the statistics follow the run through this form, which gets the events of the run
        myStatisticsListener = statisticsPane.createTestEventsListener();
        return myStatisticsPane.getContentPane();
    }

    public StatisticsPanel getStatisticsPane() {
        return myStatisticsPane;
    }

    public void addTestsTreeSelectionListener(TreeSelectionListener listener) {
        myTreeView.getSelectionModel().addTreeSelectionListener(listener);
    }

    /**
     * Is used for navigation from tree view to other UI components
     */
    @Override
    public void setShowStatisticForProxyHandler(PropagateSelectionHandler handler) {
        myShowStatisticForProxyHandler = handler;
    }

    @Override
    @RequiredUIAccess
    public void onTestingStarted(SMTestProxy.SMRootTestProxy testsRoot) {
        myController.onTestingStarted(testsRoot, this);
    }

    @Override
    @RequiredUIAccess
    public void onTestingFinished(SMTestProxy.SMRootTestProxy testsRoot) {
        LvcsHelper.addLabel(this);
        myController.onTestingFinished(testsRoot, this);
    }

    @Override
    public void onTestsCountInSuite(int count) {
        myController.onTestsCountInSuite(count);
    }

    /**
     * Adds test to tree and updates status line.
     * Test proxy should be initialized, proxy parent must be some suite (already added to tree)
     *
     * @param testProxy Proxy
     */
    @Override
    @RequiredUIAccess
    public void onTestStarted(SMTestProxy testProxy) {
        myController.onTestStarted(testProxy);
        myStatisticsListener.onTestStarted(testProxy);
    }

    @Override
    public void onSuiteTreeNodeAdded(SMTestProxy testProxy) {
        myController.onSuiteTreeNodeAdded(testProxy);
    }

    @Override
    public void onSuiteTreeStarted(SMTestProxy suite) {
    }

    @Override
    public void onTestFailed(SMTestProxy test) {
        myController.onTestFailed(test);
    }

    @Override
    public void onTestIgnored(SMTestProxy test) {
        myController.onTestIgnored(test);
    }

    /**
     * Adds suite to tree
     * Suite proxy should be initialized, proxy parent must be some suite (already added to tree)
     * If parent is null, then suite will be added to tests root.
     *
     * @param newSuite Tests suite
     */
    @Override
    @RequiredUIAccess
    public void onSuiteStarted(SMTestProxy newSuite) {
        myController.onSuiteStarted(newSuite);
        myStatisticsListener.onSuiteStarted(newSuite);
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

    @Override
    public void onTestFinished(SMTestProxy test) {
        myController.onTestFinished(test);
        myStatisticsListener.onTestFinished(test);
    }

    @Override
    public void onSuiteFinished(SMTestProxy suite) {
        myStatisticsListener.onSuiteFinished(suite);
    }

    @Override
    public SMTestProxy.SMRootTestProxy getTestsRootNode() {
        return myController.getTestsRootNode();
    }

    @Override
    public TestConsoleProperties getProperties() {
        return myProperties;
    }

    @Override
    public void setFilter(Filter filter) {
        // is used by Test Runner actions, e.g. hide passed, etc
        SMTRunnerTreeStructure treeStructure = myTreeBuilder.getSMRunnerTreeStructure();
        treeStructure.setFilter(filter);

        // TODO - show correct info if no children are available
        // (e.g no tests found or all tests passed, etc.)
        // treeStructure.getChildElements(treeStructure.getRootElement()).length == 0

        myTreeBuilder.queueUpdate();
    }

    @Override
    public boolean isRunning() {
        return myController.isRunning();
    }

    @Override
    public TestTreeView getTreeView() {
        return myTreeView;
    }

    @Override
    public SMTRunnerTreeBuilder getTreeBuilder() {
        return myTreeBuilder;
    }

    @Override
    public @Nullable AbstractTestProxy getSelectedTest() {
        return myTreeView.getSelectedTest();
    }

    @Override
    public void addSelectionListener(Consumer<@Nullable AbstractTestProxy> listener, Disposable parentDisposable) {
        TreeSelectionListener treeListener = e -> listener.accept(myTreeView.getSelectedTest());
        myTreeView.addTreeSelectionListener(treeListener);
        Disposer.register(parentDisposable, () -> myTreeView.removeTreeSelectionListener(treeListener));
    }

    @Override
    public boolean hasTestSuites() {
        return getRoot().getChildren().size() > 0;
    }

    @Override
    public AbstractTestProxy getRoot() {
        return myController.getTestsRootNode();
    }

    /**
     * Manual test proxy selection in tests tree. E.g. do select root node on
     * testing started or do select current node if TRACK_RUNNING_TEST is enabled
     * <p>
     * Will select proxy in Event Dispatch Thread. Invocation of this
     * method may be not in event dispatch thread
     *
     * @param testProxy Test or suite
     */
    @Override
    @RequiredUIAccess
    public void selectAndNotify(AbstractTestProxy testProxy) {
        selectWithoutNotify(testProxy, null);
    }

    @Override
    public void addEventsListener(EventsListener listener) {
        myController.addEventsListener(listener);
        addTestsTreeSelectionListener(e -> {
            //We should fire event only if it was generated by this component,
            //e.g. it is focused. Otherwise it is side effect of selecting proxy in
            //try by other component
            //if (myTreeView.isFocusOwner()) {
            @Nullable SMTestProxy selectedProxy = (SMTestProxy) getTreeView().getSelectedTest();
            listener.onSelected(selectedProxy, SMTestRunnerResultsForm.this, SMTestRunnerResultsForm.this);
            //}
        });
    }

    @Override
    public void dispose() {
        super.dispose();
        myShowStatisticForProxyHandler = null;
        myController.dispose();
        myStatisticsPane.doDispose();
    }

    @Override
    public void showStatisticsForSelectedProxy() {
        TestConsoleProperties.SHOW_STATISTICS.set(myProperties, true);
        AbstractTestProxy selectedProxy = myTreeView.getSelectedTest();
        showStatisticsForSelectedProxy(selectedProxy, true);
    }

    private void showStatisticsForSelectedProxy(AbstractTestProxy selectedProxy, boolean requestFocus) {
        if (selectedProxy instanceof SMTestProxy && myShowStatisticForProxyHandler != null) {
            myShowStatisticForProxyHandler.handlePropagateSelectionRequest((SMTestProxy) selectedProxy, this, requestFocus);
        }
    }

    protected int getTotalTestCount() {
        return myController.getTotalTestCount();
    }

    protected int getStartedTestCount() {
        return myController.getStartedTestCount();
    }

    protected int getFinishedTestCount() {
        return myController.getFinishedTestCount();
    }

    protected int getFailedTestCount() {
        return myController.getFailedTestCount();
    }

    protected int getIgnoredTestCount() {
        return myController.getIgnoredTestCount();
    }

    protected Color getTestsStatusColor() {
        return myStatusLine.getStatusColor();
    }

    public Set<String> getMentionedCategories() {
        return myController.getMentionedCategories();
    }

    protected long getStartTime() {
        return myController.getStartTime();
    }

    protected long getEndTime() {
        return myController.getEndTime();
    }

    @RequiredUIAccess
    private void selectWithoutNotify(@Nullable AbstractTestProxy testProxy, @Nullable Runnable onDone) {
        if (testProxy == null) {
            return;
        }

        SMRunnerUtil.runInEventDispatchThread(
            () -> {
                if (myTreeBuilder.isDisposed()) {
                    return;
                }
                myTreeBuilder.select(testProxy, onDone);
            },
            myProject.getApplication().getNoneModalityState()
        );
    }

    /**
     * for java unit tests
     */
    public void performUpdate() {
        myTreeBuilder.performUpdate();
    }

    /**
     * On event change selection and probably requests focus. Is used when we want
     * navigate from other component to this
     *
     * @return Listener
     */
    public PropagateSelectionHandler createSelectMeListener() {
        return (selectedTestProxy, sender, requestFocus) -> SMRunnerUtil.addToInvokeLater(() -> {
            selectWithoutNotify(selectedTestProxy, null);

            // Request focus if necessary
            if (requestFocus) {
                //myTreeView.requestFocusInWindow();
                ProjectIdeFocusManager.getInstance(myProject).requestFocus(myTreeView, true);
            }
        });
    }

    private class SwingView implements SMTestRunnerResultsController.View {
        @Override
        public void updateFromRoot() {
            myTreeBuilder.updateFromRoot();
        }

        @Override
        public void queueUpdate() {
            myTreeBuilder.queueUpdate();
        }

        @Override
        public void testOrSuiteAdded(SMTestProxy newTestOrSuite) {
            final SMTestProxy parentSuite = newTestOrSuite.getParent();
            assert parentSuite != null;

            // Tree
            Update update = new Update(parentSuite) {
                @Override
                public void run() {
                    myRequests.remove(this);
                    myTreeBuilder.updateTestsSubtree(parentSuite);
                }
            };
            if (myProject.getApplication().isUnitTestMode()) {
                update.run();
            }
            else if (myRequests.add(update) && !myUpdateQueue.isDisposed()) {
                myUpdateQueue.addRequest(update, 100);
            }
            myTreeBuilder.repaintWithParents(newTestOrSuite);
        }

        @Override
        public void expand(SMTestProxy test) {
            myTreeBuilder.expand(test, null);
        }

        @Override
        public void select(AbstractTestProxy test, @Nullable Runnable onDone) {
            selectWithoutNotify(test, onDone);
        }

        @Override
        public void sortByDuration(boolean sort) {
            myTreeBuilder.setStatisticsComparator(myProperties, sort);
        }

        @Override
        public SMTestRunnerResultsController.StatusColor getStatusColor() {
            Color color = myStatusLine.getStatusColor();
            if (color == ProgressBarColors.GREEN) {
                return SMTestRunnerResultsController.StatusColor.PASSED;
            }
            if (color == ProgressBarColors.RED) {
                return SMTestRunnerResultsController.StatusColor.FAILED;
            }
            if (color == JBColor.LIGHT_GRAY) {
                return SMTestRunnerResultsController.StatusColor.TERMINATED;
            }
            return SMTestRunnerResultsController.StatusColor.NONE;
        }

        @Override
        public void setStatusColor(SMTestRunnerResultsController.StatusColor color) {
            switch (color) {
                case PASSED -> myStatusLine.setStatusColor(ProgressBarColors.GREEN);
                case FAILED -> myStatusLine.setStatusColor(ProgressBarColors.RED);
                case TERMINATED -> myStatusLine.setStatusColor(JBColor.LIGHT_GRAY);
                case NONE -> {
                }
            }
        }

        @Override
        public void setFraction(double fraction) {
            myStatusLine.setFraction(fraction);
        }

        @Override
        public void formatTestMessage(int total, int finished, int failed, int ignored, @Nullable Long duration, long endTime) {
            myStatusLine.formatTestMessage(total, finished, failed, ignored, duration, endTime);
        }

        @Override
        public void setStatusText(String text) {
            myStatusLine.setText(text);
        }
    }
}
