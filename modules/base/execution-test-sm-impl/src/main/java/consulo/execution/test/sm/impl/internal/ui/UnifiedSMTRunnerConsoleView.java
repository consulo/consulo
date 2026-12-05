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

import consulo.execution.test.sm.ui.BaseSMTRunnerConsoleView;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.ui.TestResultsPanel;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.util.Objects;

/**
 * The console of a test run drawn by the unified UI.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public class UnifiedSMTRunnerConsoleView extends BaseSMTRunnerConsoleView {
    private @Nullable UnifiedSMTestRunnerResultsForm myResultsViewer;

    public UnifiedSMTRunnerConsoleView(TestConsoleProperties consoleProperties) {
        super(consoleProperties, null);
    }

    @Override
    protected TestResultsPanel createTestResultsPanel() {
        UnifiedSMTestRunnerResultsForm resultsViewer =
            new UnifiedSMTestRunnerResultsForm(getConsole(), getConsole().createConsoleActions(), myProperties);
        myResultsViewer = resultsViewer;
        return resultsViewer;
    }

    @Override
    @RequiredUIAccess
    public void initUI() {
        super.initUI();

        installPrintingOfSelectedTest();
    }

    @Override
    public UnifiedSMTestRunnerResultsForm getResultsViewer() {
        return Objects.requireNonNull(myResultsViewer, "initUI() was not called");
    }

    @Override
    public JComponent getPreferredFocusableComponent() {
        return (JComponent) TargetAWT.to(getUIPreferredFocusableComponent());
    }
}
