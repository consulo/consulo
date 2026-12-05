/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.execution.test.impl.internal.ui;

import consulo.application.dumb.DumbAware;
import consulo.application.ui.action.DumbAwareToggleBooleanProperty;
import consulo.application.ui.action.DumbAwareToggleInvertedBooleanProperty;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.TestFrameworkRunningModel;
import consulo.execution.test.action.ToggleModelAction;
import consulo.execution.test.localize.ExecutionTestLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.ex.action.DefaultActionGroup;

import java.util.List;

/**
 * The actions of the toolbar of a test run which every frontend shows the same.
 *
 * @author anna
 * @since 2007-05-25
 */
public final class TestToolbarActions {
    private TestToolbarActions() {
    }

    /**
     * The actions which filter and sort the tests: hide passed, show ignored, sort alphabetically and by duration.
     *
     * @param modelActions where the actions which need the model of the run are put, to be given it later
     */
    public static void addFilterAndSortActions(
        DefaultActionGroup actionGroup,
        TestConsoleProperties properties,
        List<ToggleModelAction> modelActions
    ) {
        actionGroup.addAction(new DumbAwareToggleInvertedBooleanProperty(
            ExecutionTestLocalize.actionHidePassedText(),
            ExecutionTestLocalize.actionHidePassedDescription(),
            PlatformIconGroup.runconfigurationsTestpassed(),
            properties,
            TestConsoleProperties.HIDE_PASSED_TESTS
        ));
        actionGroup.add(new DumbAwareToggleInvertedBooleanProperty(
            ExecutionTestLocalize.actionShowIgnoredText(),
            ExecutionTestLocalize.actionShowIgnoredDescription(),
            PlatformIconGroup.runconfigurationsTestignored(),
            properties,
            TestConsoleProperties.HIDE_IGNORED_TEST
        ));
        actionGroup.addSeparator();

        actionGroup.addAction(new DumbAwareToggleBooleanProperty(
            ExecutionTestLocalize.actionSortAlphabeticallyText(),
            ExecutionTestLocalize.actionSortAlphabeticallyDescription(),
            PlatformIconGroup.objectbrowserSorted(),
            properties,
            TestConsoleProperties.SORT_ALPHABETICALLY
        ));
        ToggleModelAction sortByStatistics = new SortByDurationAction(properties);
        modelActions.add(sortByStatistics);
        actionGroup.addAction(sortByStatistics);
    }

    /**
     * The settings which follow the running test: track it, show the statistics inline.
     */
    public static void addTrackActions(DefaultActionGroup secondaryGroup, TestConsoleProperties properties) {
        secondaryGroup.add(new DumbAwareToggleBooleanProperty(
            ExecutionTestLocalize.actionTrackTestText(),
            ExecutionTestLocalize.actionTrackTestDescription(),
            null,
            properties,
            TestConsoleProperties.TRACK_RUNNING_TEST
        ));

        secondaryGroup.add(new DumbAwareToggleBooleanProperty(
            ExecutionTestLocalize.actionShowInlineStatisticsText(),
            ExecutionTestLocalize.actionShowInlineStatisticsDescription(),
            null,
            properties,
            TestConsoleProperties.SHOW_INLINE_STATISTICS
        ));
    }

    public static void addSelectFirstFailedAction(DefaultActionGroup secondaryGroup, TestConsoleProperties properties) {
        secondaryGroup.add(new DumbAwareToggleBooleanProperty(
            ExecutionTestLocalize.actionSelectFirstFailedText(),
            LocalizeValue.empty(),
            null,
            properties,
            TestConsoleProperties.SELECT_FIRST_DEFECT
        ));
    }

    private static class SortByDurationAction extends ToggleModelAction implements DumbAware {
        private TestFrameworkRunningModel myModel;

        public SortByDurationAction(TestConsoleProperties properties) {
            super(
                ExecutionTestLocalize.actionSortByStatisticsText(),
                ExecutionTestLocalize.actionSortByStatisticsDescription(),
                PlatformIconGroup.runconfigurationsSortbyduration(),
                properties,
                TestConsoleProperties.SORT_BY_DURATION
            );
        }

        @Override
        protected boolean isEnabled() {
            TestFrameworkRunningModel model = myModel;
            return model != null && !model.isRunning();
        }

        @Override
        public void setModel(TestFrameworkRunningModel model) {
            myModel = model;
        }
    }
}
