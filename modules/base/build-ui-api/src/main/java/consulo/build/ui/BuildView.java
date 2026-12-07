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
package consulo.build.ui;

import consulo.execution.ui.console.ConsoleView;
import consulo.ui.ex.action.ActionGroup;

/**
 * One build: the tree of its steps beside what its process printed. What a console is asked for goes to the console of the
 * process, the events of the build go to the tree.
 *
 * @author VISTALL
 * @since 2026-12-07
 */
public interface BuildView extends ConsoleView, BuildConsoleView {
    /**
     * @return the actions which choose the steps the tree shows, for a toolbar
     */
    ActionGroup createFilteringActions();
}
