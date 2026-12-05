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
package consulo.execution.test.sm.ui;

import consulo.process.util.AnsiEscapeDecoder;
import consulo.execution.test.*;
import consulo.execution.test.sm.localize.SMTestLocalize;
import consulo.execution.test.sm.runner.SMTestProxy;
import consulo.execution.ui.console.ConsoleViewContentType;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.process.ProcessOutputTypes;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.image.Image;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * @author Roman Chernyatchik
 */
public class TestsPresentationUtil {
    private static final String DOUBLE_SPACE = "  ";
    private static final String COLON = ": ";
    private static final String UNKNOWN_TESTS_COUNT = "<...>";
    public static final String DEFAULT_TESTS_CATEGORY = "Tests";

    private TestsPresentationUtil() {
    }

    public static String getProgressStatus_Text(
        long startTime,
        long endTime,
        int testsTotal,
        int testsCount,
        int failuresCount,
        @Nullable Set<String> allCategories,
        boolean isFinished
    ) {
        StringBuilder sb = new StringBuilder();
        if (endTime == 0) {
            sb.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsRunning());
        }
        else {
            sb.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsDone());
        }

        if (allCategories != null) {
            // if all categories is just one default tests category - let's do not add prefixes

            if (hasNonDefaultCategories(allCategories)) {

                sb.append(' ');
                boolean first = true;
                for (String category : allCategories) {
                    if (StringUtil.isEmpty(category)) {
                        continue;
                    }

                    // separator
                    if (!first) {
                        sb.append(", ");

                    }

                    // first symbol - to lower case
                    char firstChar = category.charAt(0);
                    sb.append(first ? firstChar : Character.toLowerCase(firstChar));

                    sb.append(category.substring(1));
                    first = false;
                }
            }
        }

        sb.append(' ').append(testsCount).append(' ');
        sb.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsOf());
        sb.append(' ').append(testsTotal != 0 ? testsTotal
            : !isFinished ? UNKNOWN_TESTS_COUNT : 0);

        if (failuresCount > 0) {
            sb.append(DOUBLE_SPACE);
            sb.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsFailed());
            sb.append(' ').append(failuresCount);
        }
        if (endTime != 0) {
            long time = endTime - startTime;
            sb.append(DOUBLE_SPACE);
            sb.append('(').append(StringUtil.formatDuration(time)).append(')');
        }
        sb.append(DOUBLE_SPACE);

        return sb.toString();
    }

    public static boolean hasNonDefaultCategories(@Nullable Set<String> allCategories) {
        if (allCategories == null) {
            return false;
        }
        return allCategories.size() > 1 || (allCategories.size() == 1 && !DEFAULT_TESTS_CATEGORY.equals(allCategories.iterator().next()));
    }

    /**
     * Formats a node of the tree of the tests - the root, or a test or a suite.
     */
    public static void formatNode(SMTestProxy testProxy, TestConsoleProperties consoleProperties, TextItemPresentation presentation) {
        if (testProxy instanceof SMTestProxy.SMRootTestProxy rootTestProxy) {
            if (rootTestProxy.isLeaf()) {
                formatRootNodeWithoutChildren(rootTestProxy, consoleProperties, presentation);
            }
            else {
                formatRootNodeWithChildren(rootTestProxy, consoleProperties, presentation);
            }
        }
        else {
            formatTestProxy(testProxy, consoleProperties, presentation);
        }
    }

    public static void formatRootNodeWithChildren(
        SMTestProxy.SMRootTestProxy testProxy,
        TestConsoleProperties consoleProperties,
        TextItemPresentation presentation
    ) {
        IconInfo iconInfo = getIcon(testProxy, consoleProperties);
        presentation.withIcon(iconInfo.icon());

        TestStateInfo.Magnitude magnitude = testProxy.getMagnitudeInfo();

        LocalizeValue text;
        String presentableName = testProxy.getPresentation();
        if (presentableName != null) {
            text = LocalizeValue.of(presentableName);
        }
        else if (magnitude == TestStateInfo.Magnitude.RUNNING_INDEX) {
            text = SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsRunningTests();
        }
        else if (magnitude == TestStateInfo.Magnitude.TERMINATED_INDEX) {
            text = SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsWasTerminated();
        }
        else {
            text = SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsTestResults();
        }
        presentation.append(text);
        String comment = testProxy.getComment();
        if (comment != null) {
            presentation.append(LocalizeValue.of(" (" + comment + ")"), TextAttribute.GRAY);
        }
    }

    public static void formatRootNodeWithoutChildren(
        SMTestProxy.SMRootTestProxy testProxy,
        TestConsoleProperties consoleProperties,
        TextItemPresentation presentation
    ) {
        TestStateInfo.Magnitude magnitude = testProxy.getMagnitudeInfo();
        if (magnitude == TestStateInfo.Magnitude.RUNNING_INDEX) {
            if (!testProxy.getChildren().isEmpty()) {
                formatRootNodeWithChildren(testProxy, consoleProperties, presentation);
            }
            else {
                presentation.withIcon(getIcon(testProxy, consoleProperties).icon());
                presentation.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsInstantiatingTests());
            }
        }
        else if (magnitude == TestStateInfo.Magnitude.NOT_RUN_INDEX) {
            presentation.withIcon(PoolOfTestIcons.NOT_RAN);
            presentation.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsNotTestResults(), TextAttribute.ERROR);
        }
        else if (magnitude == TestStateInfo.Magnitude.TERMINATED_INDEX) {
            presentation.withIcon(PoolOfTestIcons.TERMINATED_ICON);
            presentation.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsWasTerminated());
        }
        else if (magnitude == TestStateInfo.Magnitude.PASSED_INDEX) {
            presentation.withIcon(PoolOfTestIcons.PASSED_ICON);
            presentation.append(SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsAllTestsPassed());
        }
        else {
            if (!testProxy.getChildren().isEmpty()) {
                // some times test proxy may be updated faster than tests tree
                // so let's process such situation correctly
                formatRootNodeWithChildren(testProxy, consoleProperties, presentation);
            }
            else {
                presentation.withIcon(PoolOfTestIcons.NOT_RAN);
                presentation.append(
                    testProxy.isTestsReporterAttached()
                        ? SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsNoTestsWereFound()
                        : SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsTestReporterNotAttached(),
                    TextAttribute.ERROR
                );
            }
        }
    }

    public static void formatTestProxy(SMTestProxy testProxy, TestConsoleProperties consoleProperties, TextItemPresentation presentation) {
        presentation.withIcon(getIcon(testProxy, consoleProperties).icon());
        presentation.append(LocalizeValue.of(testProxy.getPresentableName()));
    }


    public static String getPresentableName(SMTestProxy testProxy) {
        SMTestProxy parent = testProxy.getParent();
        String name = testProxy.getName();

        if (name == null) {
            return SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsTestNoname().get();
        }

        String presentationCandidate = name;
        if (parent != null) {
            String parentName = parent.getName();
            if (parentName != null) {
                boolean parentStartsWith = name.startsWith(parentName);
                if (!parentStartsWith && parent instanceof SMTestProxy.SMRootTestProxy rootTestProxy) {
                    String presentation = rootTestProxy.getPresentation();
                    if (presentation != null) {
                        parentName = presentation;
                        parentStartsWith = name.startsWith(parentName);
                    }
                }
                if (parentStartsWith) {
                    presentationCandidate = name.substring(parentName.length());

                    // remove "." separator
                    presentationCandidate = StringUtil.trimStart(presentationCandidate, ".");
                }
            }
        }

        // trim
        presentationCandidate = presentationCandidate.trim();

        // remove extra spaces
        presentationCandidate = presentationCandidate.replaceAll("\\s+", " ");

        if (StringUtil.isEmpty(presentationCandidate)) {
            return SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsTestNoname().get();
        }

        return presentationCandidate;
    }

    public static String getPresentableNameTrimmedOnly(SMTestProxy testProxy) {
        String name = testProxy.getName();
        if (name != null) {
            name = name.trim();
        }
        if (name == null || name.isEmpty()) {
            name = SMTestLocalize.smTestRunnerUiTestsTreePresentationLabelsTestNoname().get();
        }
        return name;
    }

    private static IconInfo getIcon(SMTestProxy testProxy, TestConsoleProperties consoleProperties) {
        TestStateInfo.Magnitude magnitude = testProxy.getMagnitudeInfo();

        boolean hasErrors = testProxy.hasErrors();
        boolean hasPassedTests = testProxy.hasPassedTests();

        return switch (magnitude) {
            case ERROR_INDEX -> IconInfo.wrap(
                SMPoolOfTestIcons.ERROR_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusError()
            );
            case FAILED_INDEX -> hasErrors ? IconInfo.wrap(
                SMPoolOfTestIcons.FAILED_E_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusFailedWithErrors()
            )
                : IconInfo.wrap(
                SMPoolOfTestIcons.FAILED_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusFailed()
            );
            case IGNORED_INDEX -> hasErrors ? IconInfo.wrap(
                SMPoolOfTestIcons.IGNORED_E_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusIgnoredWithErrors()
            )
                : (hasPassedTests ? IconInfo.wrap(
                SMPoolOfTestIcons.PASSED_IGNORED,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusPassedWithIgnored()
            )
                : IconInfo.wrap(
                SMPoolOfTestIcons.IGNORED_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusIgnored()
            ));
            case NOT_RUN_INDEX -> IconInfo.wrap(
                SMPoolOfTestIcons.NOT_RAN,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusNotRan()
            );
            case COMPLETE_INDEX, PASSED_INDEX -> hasErrors ? IconInfo.wrap(
                SMPoolOfTestIcons.PASSED_E_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusPassedWithErrors()
            )
                : IconInfo.wrap(
                SMPoolOfTestIcons.PASSED_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusPassed()
            );
            case RUNNING_INDEX -> {
                if (consoleProperties.isPaused()) {
                    yield hasErrors
                        ? IconInfo.wrap(
                        SMPoolOfTestIcons.PAUSED_E_ICON,
                        SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusPausedWithErrors()
                    )
                        : IconInfo.wrap(
                        PlatformIconGroup.runconfigurationsTestpaused(),
                        SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusPaused()
                    );
                }
                else {
                    yield hasErrors ? IconInfo.wrap(
                        SMPoolOfTestIcons.RUNNING_E_ICON,
                        SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusRunningWithErrors()
                    )
                        : IconInfo.wrap(
                        SMPoolOfTestIcons.RUNNING_ICON,
                        SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusRunning()
                    );
                }
            }
            case SKIPPED_INDEX -> hasErrors ? IconInfo.wrap(
                SMPoolOfTestIcons.SKIPPED_E_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusSkippedWithErrors()
            )
                : IconInfo.wrap(
                SMPoolOfTestIcons.SKIPPED_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusSkipped()
            );
            case TERMINATED_INDEX -> hasErrors ? IconInfo.wrap(
                SMPoolOfTestIcons.TERMINATED_E_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusTerminatedWithErrors()
            )
                : IconInfo.wrap(
                SMPoolOfTestIcons.TERMINATED_ICON,
                SMTestLocalize.smTestRunnerUiTestsTreePresentationAccessibleStatusTerminated()
            );
        };
    }

    public static @Nullable String getTestStatusPresentation(SMTestProxy proxy) {
        return proxy.getMagnitudeInfo().getTitle();
    }

    /**
     * @param proxy Test or Suite
     * @return Duration presentation for given proxy
     */
    public static LocalizeValue getDurationPresentation(SMTestProxy proxy) {
        return switch (proxy.getMagnitudeInfo()) {
            case COMPLETE_INDEX, PASSED_INDEX, FAILED_INDEX, ERROR_INDEX, IGNORED_INDEX, SKIPPED_INDEX ->
                getDurationTimePresentation(proxy);

            case NOT_RUN_INDEX -> SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsDurationNotRun();

            case RUNNING_INDEX -> getDurationWithPrefixPresentation(
                proxy,
                SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsDurationPrefixRunning()
            );

            case TERMINATED_INDEX -> getDurationWithPrefixPresentation(
                proxy,
                SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsDurationPrefixTerminated()
            );

            default -> SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsDurationUnknown();
        };
    }

    private static LocalizeValue getDurationWithPrefixPresentation(SMTestProxy proxy, LocalizeValue prefix) {
        // If duration is known
        if (proxy.getDuration() != null) {
            return LocalizeValue.join(prefix, LocalizeValue.of(COLON), getDurationTimePresentation(proxy));
        }

        return LocalizeValue.join(LocalizeValue.of('<'), prefix, LocalizeValue.of('>'));
    }

    private static LocalizeValue getDurationTimePresentation(SMTestProxy proxy) {
        Long duration = proxy.getDuration();

        if (duration == null) {
            // if suite without children
            return proxy.isSuite() && proxy.isLeaf()
                ? SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsDurationNoTests()
                : SMTestLocalize.smTestRunnerUiTabsStatisticsColumnsDurationUnknown();
        }
        else {
            return LocalizeValue.of(StringUtil.formatDuration(duration));
        }
    }

    public static void printWithAnsiColoring(Printer printer, String text, Key processOutputType) {
        AnsiEscapeDecoder decoder = new AnsiEscapeDecoder();
        decoder.escapeText(
            text,
            ProcessOutputTypes.STDOUT,
            (text1, attributes) -> {
                ConsoleViewContentType contentType = ConsoleViewContentType.getConsoleViewType(attributes);
                if (contentType == null || contentType == ConsoleViewContentType.NORMAL_OUTPUT) {
                    contentType = ConsoleViewContentType.getConsoleViewType(processOutputType);
                }
                printer.print(text1, contentType);
            }
        );
    }

    private static record IconInfo(Image icon, LocalizeValue statusText) {
        @Deprecated
        private Image getIcon() {
            return icon();
        }

        @Deprecated
        private LocalizeValue getStatusText() {
            return statusText();
        }

        static IconInfo wrap(Image icon, LocalizeValue statusText) {
            return new IconInfo(icon, statusText);
        }
    }
}
