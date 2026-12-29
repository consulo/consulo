/*
 * Copyright 2013-2022 consulo.io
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
package consulo.ide.impl.idea.unscramble;

import consulo.annotation.component.ServiceImpl;
import consulo.execution.internal.AnalyzeStacktraceService;
import consulo.execution.ui.console.ConsoleView;
import consulo.ide.impl.idea.execution.impl.ConsoleViewImpl;
import consulo.ui.ex.action.AnAction;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 01-Sep-22
 */
@Singleton
@ServiceImpl
public class AnalyzeStacktraceServiceImpl implements AnalyzeStacktraceService {
  @Override
  public @Nullable AnAction createAnnotateStackTraceAction(ConsoleView consoleView) {
    return consoleView instanceof ConsoleViewImpl consoleViewImpl ? new AnnotateStackTraceAction(consoleViewImpl) : null;
  }
}
