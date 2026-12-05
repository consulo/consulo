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
package consulo.desktop.awt.execution.test.sm;

import consulo.execution.test.sm.ui.BaseSMTRunnerConsoleView;
import consulo.execution.runner.ExecutionEnvironment;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.ui.TestResultsPanel;
import org.jspecify.annotations.Nullable;


/**
 * @author Roman Chernyatchik
 */
public class SMTRunnerConsoleView extends BaseSMTRunnerConsoleView {
    private SMTestRunnerResultsForm myResultsViewer;
    private final @Nullable String mySplitterProperty;

    /**
     * @deprecated
     */
    public SMTRunnerConsoleView(TestConsoleProperties consoleProperties, ExecutionEnvironment environment) {
        this(consoleProperties, environment, null);
    }

    /**
     * @param splitterProperty Key to store(project level) latest value of testTree/consoleTab splitter. E.g. "RSpec.Splitter.Proportion"
     * @deprecated
     */
    @SuppressWarnings("UnusedParameters")
    public SMTRunnerConsoleView(
        TestConsoleProperties consoleProperties,
        ExecutionEnvironment environment,
        @Nullable String splitterProperty
    ) {
        super(consoleProperties, null);
        mySplitterProperty = splitterProperty;
    }

    public SMTRunnerConsoleView(TestConsoleProperties consoleProperties) {
        this(consoleProperties, (String) null);
    }

    /**
     * @param splitterProperty Key to store(project level) latest value of testTree/consoleTab splitter. E.g. "RSpec.Splitter.Proportion"
     */
    public SMTRunnerConsoleView(TestConsoleProperties consoleProperties, @Nullable String splitterProperty) {
        super(consoleProperties, null);
        mySplitterProperty = splitterProperty;
    }

    @Override
    protected TestResultsPanel createTestResultsPanel() {
        // Results View
        myResultsViewer = new SMTestRunnerResultsForm(
            getConsole().getComponent(),
            getConsole().createConsoleActions(),
            myProperties,
            mySplitterProperty
        );
        return myResultsViewer;
    }

    @Override
    public void initUI() {
        super.initUI();

        // Console
        installPrintingOfSelectedTest();
    }

    @Override
    public SMTestRunnerResultsForm getResultsViewer() {
        return myResultsViewer;
    }
}
