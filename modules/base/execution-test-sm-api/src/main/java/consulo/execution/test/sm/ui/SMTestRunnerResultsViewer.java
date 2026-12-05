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
package consulo.execution.test.sm.ui;

import consulo.execution.test.TestFrameworkRunningModel;
import consulo.execution.test.sm.runner.SMTRunnerEventsListener;
import consulo.execution.test.sm.runner.SMTestProxy;

/**
 * The results of a test run as the frontend in use draws them: the events of the run go to it, the actions of the test
 * runner work on it. Created by the platform with the console, see {@link SMTRunnerConsoleViewFactory}.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public interface SMTestRunnerResultsViewer extends TestResultsViewer, SMTRunnerEventsListener, TestFrameworkRunningModel {
    /**
     * The format of the date in the names of the files the results of finished runs are saved to.
     */
    String HISTORY_DATE_FORMAT = "yyyy.MM.dd 'at' HH'h' mm'm' ss's'";

    @Override
    SMTestProxy.SMRootTestProxy getTestsRootNode();
}
