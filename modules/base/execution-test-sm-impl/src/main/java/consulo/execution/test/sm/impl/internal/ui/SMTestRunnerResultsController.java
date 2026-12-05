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

import consulo.execution.test.sm.ui.SMTestRunnerResultsViewer;
import consulo.execution.test.sm.ui.TestResultsViewer;
import consulo.execution.test.sm.ui.TestsPresentationUtil;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.Task;
import consulo.application.util.DateFormatUtil;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.configuration.RunConfiguration;
import consulo.execution.configuration.RunProfile;
import consulo.execution.test.AbstractTestProxy;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.TestStateStorage;
import consulo.execution.test.TestsUIUtil;
import consulo.execution.test.export.TestResultsXmlFormatter;
import consulo.execution.test.sm.TestHistoryConfiguration;
import consulo.execution.test.sm.action.AbstractImportTestsAction;
import consulo.execution.test.sm.runner.SMTRunnerConsoleProperties;
import consulo.execution.test.sm.runner.SMTestProxy;
import consulo.execution.test.sm.runner.history.ImportedTestConsoleProperties;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.Lists;
import consulo.util.io.FileUtil;
import consulo.util.io.PathUtil;
import org.jspecify.annotations.Nullable;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.sax.SAXTransformerFactory;
import javax.xml.transform.sax.TransformerHandler;
import javax.xml.transform.stream.StreamResult;
import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the results of a test run are, whatever draws them: the events of the run counted, the progress and the status
 * of the run, the test which runs followed, the listeners told, the results kept in the history. The results form of a
 * frontend draws the tree and the status line through {@link View}.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public class SMTestRunnerResultsController {

    private static final Logger LOG = Logger.getInstance(SMTestRunnerResultsController.class);

    /**
     * The color the status line of a run shows.
     */
    public enum StatusColor {
        NONE,
        PASSED,
        FAILED,
        TERMINATED
    }

    /**
     * What a results form draws of the run.
     */
    public interface View {
        /**
         * The run started: the tree shows the root and what is under it again.
         */
        @RequiredUIAccess
        void updateFromRoot();

        /**
         * The tree updates what changed, a little later.
         */
        void queueUpdate();

        /**
         * A test or a suite was added under its parent suite.
         */
        @RequiredUIAccess
        void testOrSuiteAdded(SMTestProxy testOrSuite);

        void expand(SMTestProxy test);

        /**
         * Selects the test in the tree, then runs the callback.
         */
        @RequiredUIAccess
        void select(AbstractTestProxy test, @Nullable Runnable onDone);

        /**
         * The tree is sorted by the duration of the tests, or not.
         */
        void sortByDuration(boolean sort);

        StatusColor getStatusColor();

        void setStatusColor(StatusColor color);

        void setFraction(double fraction);

        void formatTestMessage(int total, int finished, int failed, int ignored, @Nullable Long duration, long endTime);

        void setStatusText(String text);
    }

    private final Project myProject;
    private final TestConsoleProperties myProperties;
    private final TestResultsViewer myViewer;
    private final View myView;

    /**
     * Fake parent suite for all tests and suites
     */
    private final SMTestProxy.SMRootTestProxy myTestsRootNode = new SMTestProxy.SMRootTestProxy();

    private final List<TestResultsViewer.EventsListener> myEventListeners = Lists.newLockFreeCopyOnWriteList();

    private int myTotalTestCount = 0;
    private int myStartedTestCount = 0;
    private int myFinishedTestCount = 0;
    private int myFailedTestCount = 0;
    private int myIgnoredTestCount = 0;
    private long myStartTime;
    private long myEndTime;

    // custom progress
    private @Nullable String myCurrentCustomProgressCategory;
    private final Set<String> myMentionedCategories = new LinkedHashSet<>();
    private boolean myTestsRunning = true;
    private @Nullable AbstractTestProxy myLastSelected;
    private boolean myDisposed = false;

    public SMTestRunnerResultsController(TestConsoleProperties properties, TestResultsViewer viewer, View view) {
        myProject = properties.getProject();
        myProperties = properties;
        myViewer = viewer;
        myView = view;
    }

    public SMTestProxy.SMRootTestProxy getTestsRootNode() {
        return myTestsRootNode;
    }

    public TestConsoleProperties getProperties() {
        return myProperties;
    }

    public boolean isRunning() {
        return myTestsRunning;
    }

    public void addEventsListener(TestResultsViewer.EventsListener listener) {
        myEventListeners.add(listener);
    }

    /**
     * The test the user selected, the one the tracking of the running test does not move away from.
     */
    public void setLastSelected(@Nullable AbstractTestProxy lastSelected) {
        myLastSelected = lastSelected;
    }

    @RequiredUIAccess
    public void onTestingStarted(SMTestProxy.SMRootTestProxy testsRoot, Disposable parentDisposable) {
        myView.updateFromRoot();

        // Status line
        myView.setStatusColor(StatusColor.PASSED);

        // Tests tree
        myView.select(myTestsRootNode, null);

        myStartTime = System.currentTimeMillis();
        boolean printTestingStartedTime = true;
        if (myProperties instanceof SMTRunnerConsoleProperties runnerConsoleProperties) {
            printTestingStartedTime = runnerConsoleProperties.isPrintTestingStartedTime();
        }
        if (printTestingStartedTime) {
            myTestsRootNode.addSystemOutput("Testing started at " + DateFormatUtil.formatTime(myStartTime) + " ...\n");
        }

        updateStatusLabel(false);

        for (TestResultsViewer.EventsListener eventListener : myEventListeners) {
            eventListener.onTestingStarted(myViewer);
        }
    }

    @RequiredUIAccess
    public void onTestingFinished(SMTestProxy.SMRootTestProxy testsRoot, Disposable parentDisposable) {
        myEndTime = System.currentTimeMillis();

        if (myTotalTestCount == 0) {
            myTotalTestCount = myStartedTestCount;
            myView.setFraction(1);
        }

        updateStatusLabel(true);
        updateIconProgress(true);

        myView.queueUpdate();

        Runnable onDone = () -> {
            myTestsRunning = false;
            boolean sortByDuration = TestConsoleProperties.SORT_BY_DURATION.value(myProperties);
            if (sortByDuration) {
                myView.sortByDuration(true);
            }
        };
        if (myLastSelected == null) {
            myView.select(myTestsRootNode, onDone);
        }
        else {
            onDone.run();
        }

        for (TestResultsViewer.EventsListener eventListener : myEventListeners) {
            eventListener.onTestingFinished(myViewer);
        }

        if (testsRoot.wasTerminated() && myView.getStatusColor() == StatusColor.PASSED) {
            myView.setStatusColor(StatusColor.TERMINATED);
        }

        if (testsRoot.isEmptySuite()
            && testsRoot.isTestsReporterAttached()
            && myProperties instanceof SMTRunnerConsoleProperties runnerConsoleProperties
            && runnerConsoleProperties.fixEmptySuite()) {
            return;
        }
        TestsUIUtil.TestResultPresentation presentation =
            new TestsUIUtil.TestResultPresentation(testsRoot, myStartTime > 0, null).getPresentation(
                myFailedTestCount,
                Math.max(0, myFinishedTestCount - myFailedTestCount - myIgnoredTestCount),
                myTotalTestCount - myFinishedTestCount,
                myIgnoredTestCount
            );
        myProject.getApplication()
            .invokeLater(() -> TestsUIUtil.notifyByBalloon(myProperties.getProject(), testsRoot, myProperties, presentation));
        addToHistory(testsRoot, parentDisposable);
    }

    private void addToHistory(SMTestProxy.SMRootTestProxy root, Disposable parentDisposable) {
        RunProfile configuration = myProperties.getConfiguration();
        if (configuration instanceof RunConfiguration runConfiguration
            && !(myProperties instanceof ImportedTestConsoleProperties)
            && !myProject.getApplication().isUnitTestMode()
            && !myDisposed) {
            SaveHistoryTask backgroundable = new SaveHistoryTask(myProperties, root, runConfiguration);
            Disposer.register(parentDisposable, backgroundable::dispose);
            backgroundable.queue();
        }
    }

    public void onTestsCountInSuite(int count) {
        updateCountersAndProgressOnTestCount(count, false);
    }

    /**
     * Adds test to tree and updates status line.
     * Test proxy should be initialized, proxy parent must be some suite (already added to tree)
     */
    @RequiredUIAccess
    public void onTestStarted(SMTestProxy testProxy) {
        if (!testProxy.isConfig()) {
            updateOnTestStarted(false);
        }
        addTestOrSuite(testProxy);
        for (TestResultsViewer.EventsListener eventListener : myEventListeners) {
            eventListener.onTestNodeAdded(myViewer, testProxy);
        }
    }

    public void onSuiteTreeNodeAdded(SMTestProxy testProxy) {
        myTotalTestCount++;
    }

    public void onTestFailed(SMTestProxy test) {
        updateOnTestFailed(false);
        if (test.isConfig()) {
            myStartedTestCount++;
            myFinishedTestCount++;
        }
        updateIconProgress(false);

        //still expand failure when user selected another test
        if (myLastSelected != null
            && TestConsoleProperties.TRACK_RUNNING_TEST.value(myProperties)
            && TestConsoleProperties.HIDE_PASSED_TESTS.value(myProperties)) {
            myView.expand(test);
        }
    }

    public void onTestIgnored(SMTestProxy test) {
        myIgnoredTestCount++;
        updateProgressOnTestDone();
        updateStatusLabel(false);
    }

    /**
     * Adds suite to tree. Suite proxy should be initialized, proxy parent must be some suite (already added to tree)
     */
    @RequiredUIAccess
    public void onSuiteStarted(SMTestProxy newSuite) {
        addTestOrSuite(newSuite);
    }

    public void onCustomProgressTestsCategory(@Nullable String categoryName, int testCount) {
        myCurrentCustomProgressCategory = categoryName;
        updateCountersAndProgressOnTestCount(testCount, true);
    }

    public void onCustomProgressTestStarted() {
        updateOnTestStarted(true);
    }

    public void onCustomProgressTestFailed() {
        updateOnTestFailed(true);
    }

    public void onCustomProgressTestFinished() {
        updateOnTestFinished(true);
    }

    public void onTestFinished(SMTestProxy test) {
        if (!test.isConfig()) {
            updateOnTestFinished(false);
        }
        updateIconProgress(false);
    }

    public void dispose() {
        myEventListeners.clear();
        myDisposed = true;
    }

    public int getTotalTestCount() {
        return myTotalTestCount;
    }

    public int getStartedTestCount() {
        return myStartedTestCount;
    }

    public int getFinishedTestCount() {
        return myFinishedTestCount;
    }

    public int getFailedTestCount() {
        return myFailedTestCount;
    }

    public int getIgnoredTestCount() {
        return myIgnoredTestCount;
    }

    public Set<String> getMentionedCategories() {
        return myMentionedCategories;
    }

    public long getStartTime() {
        return myStartTime;
    }

    public long getEndTime() {
        return myEndTime;
    }

    @RequiredUIAccess
    private void addTestOrSuite(SMTestProxy newTestOrSuite) {
        myView.testOrSuiteAdded(newTestOrSuite);

        if (TestConsoleProperties.TRACK_RUNNING_TEST.value(myProperties)) {
            if (myLastSelected == null || myLastSelected == newTestOrSuite) {
                myLastSelected = null;
                myView.select(newTestOrSuite, null);
            }
        }
    }

    private void updateStatusLabel(boolean testingFinished) {
        if (myFailedTestCount > 0) {
            myView.setStatusColor(StatusColor.FAILED);
        }

        if (testingFinished) {
            if (myTotalTestCount == 0) {
                myView.setStatusColor(
                    myTestsRootNode.wasLaunched() || !myTestsRootNode.isTestsReporterAttached() ? StatusColor.TERMINATED : StatusColor.FAILED
                );
            }
            // else color will be according failed/passed tests
        }

        // launchedAndFinished - is launched and not in progress. If we remove "launched' that onTestingStarted() before
        // initializing will be "launchedAndFinished"
        boolean launchedAndFinished = myTestsRootNode.wasLaunched() && !myTestsRootNode.isInProgress();
        if (!TestsPresentationUtil.hasNonDefaultCategories(myMentionedCategories)) {
            myView.formatTestMessage(
                myTotalTestCount,
                myFinishedTestCount,
                myFailedTestCount,
                myIgnoredTestCount,
                myTestsRootNode.getDuration(),
                myEndTime
            );
        }
        else {
            myView.setStatusText(TestsPresentationUtil.getProgressStatus_Text(
                myStartTime,
                myEndTime,
                myTotalTestCount,
                myFinishedTestCount,
                myFailedTestCount,
                myMentionedCategories,
                launchedAndFinished
            ));
        }
    }

    private void updateIconProgress(boolean updateWithAttention) {
        int totalTestCount, doneTestCount;
        if (myTotalTestCount == 0) {
            totalTestCount = 2;
            doneTestCount = 1;
        }
        else {
            totalTestCount = myTotalTestCount;
            doneTestCount = myFinishedTestCount;
        }
        TestsUIUtil.showIconProgress(myProject, doneTestCount, totalTestCount, myFailedTestCount, updateWithAttention);
    }

    private void updateCountersAndProgressOnTestCount(int count, boolean isCustomMessage) {
        if (!isModeConsistent(isCustomMessage)) {
            return;
        }

        //This is for better support groups of TestSuites
        //Each group notifies about it's size
        myTotalTestCount += count;
        updateStatusLabel(false);
    }

    private void updateOnTestStarted(boolean isCustomMessage) {
        if (!isModeConsistent(isCustomMessage)) {
            return;
        }

        // for mixed tests results : mention category only if it contained tests
        myMentionedCategories.add(myCurrentCustomProgressCategory != null ? myCurrentCustomProgressCategory : TestsPresentationUtil.DEFAULT_TESTS_CATEGORY);

        myStartedTestCount++;

        // fix total count if it is corrupted
        // but if test count wasn't set at all let's process such case separately
        if (myStartedTestCount > myTotalTestCount && myTotalTestCount != 0) {
            myTotalTestCount = myStartedTestCount;
        }

        updateStatusLabel(false);
    }

    private void updateProgressOnTestDone() {
        int doneTestCount = myFinishedTestCount;
        // update progress
        if (myTotalTestCount != 0) {
            // if total is set
            myView.setFraction((double) doneTestCount / myTotalTestCount);
        }
        else {
            // if at least one test was launcher than just set progress in the middle to show user that tests are running
            myView.setFraction(doneTestCount > 0 ? 0.5 : 0);
        }
    }

    private void updateOnTestFailed(boolean isCustomMessage) {
        if (!isModeConsistent(isCustomMessage)) {
            return;
        }
        myFailedTestCount++;
        updateProgressOnTestDone();
        updateStatusLabel(false);
    }

    private void updateOnTestFinished(boolean isCustomMessage) {
        if (!isModeConsistent(isCustomMessage)) {
            return;
        }
        myFinishedTestCount++;
        updateProgressOnTestDone();
    }

    private boolean isModeConsistent(boolean isCustomMessage) {
        // check that we are in consistent mode
        return isCustomMessage != (myCurrentCustomProgressCategory == null);
    }

    private static class SaveHistoryTask extends Task.Backgroundable {
        private final TestConsoleProperties myConsoleProperties;
        private SMTestProxy.@Nullable SMRootTestProxy myRoot;
        private @Nullable RunConfiguration myConfiguration;
        private @Nullable File myOutputFile;

        public SaveHistoryTask(
            TestConsoleProperties consoleProperties,
            SMTestProxy.SMRootTestProxy root,
            RunConfiguration configuration
        ) {
            super(consoleProperties.getProject(), LocalizeValue.localizeTODO("Save Test Results"), true);
            myConsoleProperties = consoleProperties;
            myRoot = root;
            myConfiguration = configuration;
        }

        @Override
        public void run(ProgressIndicator indicator) {
            writeState();
            DaemonCodeAnalyzer.getInstance((Project) getRequiredProject()).restart();
            try {
                SAXTransformerFactory transformerFactory = (SAXTransformerFactory) TransformerFactory.newInstance();
                TransformerHandler handler = transformerFactory.newTransformerHandler();
                handler.getTransformer().setOutputProperty(OutputKeys.INDENT, "yes");
                handler.getTransformer().setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4");

                RunConfiguration configuration = myConfiguration;
                SMTestProxy.SMRootTestProxy root = myRoot;
                if (root == null || configuration == null) {
                    return;
                }
                String configurationNameIncludedDate = PathUtil.suggestFileName(configuration.getName()) + " - " +
                    new SimpleDateFormat(SMTestRunnerResultsViewer.HISTORY_DATE_FORMAT).format(new Date());

                File outputFile = new File(TestStateStorage.getTestHistoryRoot((Project) myProject), configurationNameIncludedDate + ".xml");
                myOutputFile = outputFile;
                FileUtil.createParentDirs(outputFile);
                handler.setResult(new StreamResult(new FileWriter(outputFile)));
                TestResultsXmlFormatter.execute(root, configuration, myConsoleProperties, handler);
            }
            catch (ProcessCanceledException e) {
                throw e;
            }
            catch (Exception e) {
                LOG.info("Export to history failed", e);
            }
        }

        private void writeState() {
            // read action to prevent project (and storage) from being disposed
            myConsoleProperties.getProject().getApplication().runReadAction(() -> {
                Project project = (Project) getRequiredProject();
                SMTestProxy.SMRootTestProxy root = myRoot;
                if (project.isDisposed() || root == null) {
                    return;
                }
                TestStateStorage storage = TestStateStorage.getInstance(project);
                List<SMTestProxy> tests = root.getAllTests();
                for (SMTestProxy proxy : tests) {
                    String url = proxy instanceof SMTestProxy.SMRootTestProxy rootTestProxy
                        ? rootTestProxy.getRootLocation()
                        : proxy.getLocationUrl();
                    if (url != null) {
                        RunConfiguration configuration = myConfiguration;
                        String configurationName = configuration != null ? configuration.getName() : null;
                        storage.writeState(
                            url,
                            new TestStateStorage.Record(
                                proxy.getMagnitude(),
                                new Date(),
                                configurationName == null ? 0 : configurationName.hashCode()
                            )
                        );
                    }
                }
            });
        }

        @Override
        @RequiredUIAccess
        public void onSuccess() {
            File outputFile = myOutputFile;
            RunConfiguration configuration = myConfiguration;
            if (outputFile != null && outputFile.exists() && configuration != null) {
                AbstractImportTestsAction.adjustHistory((Project) myProject);
                TestHistoryConfiguration.getInstance((Project) myProject)
                    .registerHistoryItem(outputFile.getName(), configuration.getName(), configuration.getType().getId());
            }
        }

        public void dispose() {
            myConfiguration = null;
            myRoot = null;
            myOutputFile = null;
        }
    }
}
