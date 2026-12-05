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

import consulo.execution.test.TestStateInfo;
import consulo.execution.test.TestsUIUtil;
import consulo.execution.test.sm.localize.SMTestLocalize;
import consulo.execution.test.sm.runner.SMTestProxy;
import consulo.execution.test.sm.ui.TestsPresentationUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.awt.ColoredTableCellRenderer;
import consulo.ui.ex.awt.ColoredTextItemPresentation;

import java.awt.*;
import java.util.List;

/**
 * How the tree and the statistics table of a test run draw the tests.
 *
 * @author Roman Chernyatchik
 */
public final class SwingTestsPresentationUtil {
    public static final SimpleTextAttributes PASSED_ATTRIBUTES =
        new SimpleTextAttributes(SimpleTextAttributes.STYLE_BOLD, TestsUIUtil.PASSED_COLOR);
    public static final SimpleTextAttributes DEFFECT_ATTRIBUTES = new SimpleTextAttributes(SimpleTextAttributes.STYLE_BOLD, Color.RED);
    public static final SimpleTextAttributes TERMINATED_ATTRIBUTES =
        new SimpleTextAttributes(SimpleTextAttributes.STYLE_BOLD, Color.ORANGE);

    private SwingTestsPresentationUtil() {
    }

    public static void formatRootNodeWithChildren(SMTestProxy.SMRootTestProxy testProxy, TestTreeRenderer renderer) {
        TestsPresentationUtil.formatRootNodeWithChildren(testProxy, renderer.getConsoleProperties(), new ColoredTextItemPresentation(renderer));
    }

    public static void formatRootNodeWithoutChildren(SMTestProxy.SMRootTestProxy testProxy, TestTreeRenderer renderer) {
        TestsPresentationUtil.formatRootNodeWithoutChildren(testProxy, renderer.getConsoleProperties(), new ColoredTextItemPresentation(renderer));
    }

    public static void formatTestProxy(SMTestProxy testProxy, TestTreeRenderer renderer) {
        TestsPresentationUtil.formatTestProxy(testProxy, renderer.getConsoleProperties(), new ColoredTextItemPresentation(renderer));
    }

    public static void appendSuiteStatusColorPresentation(SMTestProxy proxy, ColoredTableCellRenderer renderer) {
        int passedCount = 0;
        int errorsCount = 0;
        int failedCount = 0;
        int ignoredCount = 0;

        if (proxy.isLeaf()) {
            // If suite is empty show <no tests> label and exit from method
            renderer.append(
                SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsResultsNoTests(),
                proxy.wasLaunched() ? PASSED_ATTRIBUTES : DEFFECT_ATTRIBUTES
            );
            return;
        }

        List<SMTestProxy> allTestCases = proxy.getAllTests();
        for (SMTestProxy testOrSuite : allTestCases) {
            // we should ignore test suites
            if (testOrSuite.isSuite()) {
                continue;
            }
            // if test check it state
            switch (testOrSuite.getMagnitudeInfo()) {
                case COMPLETE_INDEX:
                case PASSED_INDEX:
                    passedCount++;
                    break;
                case ERROR_INDEX:
                    errorsCount++;
                    break;
                case FAILED_INDEX:
                    failedCount++;
                    break;
                case IGNORED_INDEX:
                case SKIPPED_INDEX:
                    ignoredCount++;
                    break;
                case NOT_RUN_INDEX:
                case TERMINATED_INDEX:
                case RUNNING_INDEX:
                    //Do nothing
                    break;
            }
        }

        if (failedCount > 0) {
            renderer.append(
                LocalizeValue.join(
                    SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsResultsCountMsgFailed(failedCount),
                    LocalizeValue.space()
                ),
                DEFFECT_ATTRIBUTES
            );
        }

        if (errorsCount > 0) {
            renderer.append(
                LocalizeValue.join(
                    SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsResultsCountMsgErrors(errorsCount),
                    LocalizeValue.space()
                ),
                DEFFECT_ATTRIBUTES
            );
        }

        if (ignoredCount > 0) {
            renderer.append(
                LocalizeValue.join(
                    SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsResultsCountMsgIgnored(ignoredCount),
                    LocalizeValue.space()
                ),
                SimpleTextAttributes.GRAYED_BOLD_ATTRIBUTES
            );
        }

        if (passedCount > 0) {
            renderer.append(
                SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsResultsCountMsgPassed(passedCount),
                PASSED_ATTRIBUTES
            );
        }
    }

    public static void appendTestStatusColorPresentation(SMTestProxy proxy, ColoredTableCellRenderer renderer) {
        String title = TestsPresentationUtil.getTestStatusPresentation(proxy);

        TestStateInfo.Magnitude info = proxy.getMagnitudeInfo();
        switch (info) {
            case COMPLETE_INDEX, PASSED_INDEX -> renderer.append(title, PASSED_ATTRIBUTES);
            case RUNNING_INDEX -> renderer.append(title, SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
            case NOT_RUN_INDEX -> renderer.append(title, SimpleTextAttributes.GRAYED_BOLD_ATTRIBUTES);
            case IGNORED_INDEX, SKIPPED_INDEX -> renderer.append(title, SimpleTextAttributes.EXCLUDED_ATTRIBUTES);
            case ERROR_INDEX, FAILED_INDEX -> renderer.append(title, DEFFECT_ATTRIBUTES);
            case TERMINATED_INDEX -> renderer.append(title, TERMINATED_ATTRIBUTES);
        }
    }
}
