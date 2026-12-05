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
package consulo.execution.test.ui;

import consulo.disposer.Disposable;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * The results of a test run as the frontend in use draws them - the tree of the tests, the status line and the
 * output - which a {@link BaseTestsOutputConsoleView} shows.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public interface TestResultsPanel extends Disposable {
    @RequiredUIAccess
    void initUI();

    Component getUIComponent();

    @Nullable
    Component getPreferredFocusableComponent();
}
