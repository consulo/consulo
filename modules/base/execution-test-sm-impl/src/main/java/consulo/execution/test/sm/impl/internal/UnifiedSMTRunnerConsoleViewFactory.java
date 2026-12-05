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
package consulo.execution.test.sm.impl.internal;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.sm.ui.BaseSMTRunnerConsoleView;
import consulo.execution.test.sm.ui.SMTRunnerConsoleViewFactory;
import consulo.execution.test.sm.impl.internal.ui.UnifiedSMTRunnerConsoleView;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-05
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.UNIFIED)
public class UnifiedSMTRunnerConsoleViewFactory implements SMTRunnerConsoleViewFactory {
    @Override
    public BaseSMTRunnerConsoleView createConsoleView(TestConsoleProperties consoleProperties, @Nullable String splitterProperty) {
        return new UnifiedSMTRunnerConsoleView(consoleProperties);
    }
}
