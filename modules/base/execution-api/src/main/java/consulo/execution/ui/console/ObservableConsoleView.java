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

package consulo.execution.ui.console;

import consulo.disposer.Disposable;
import consulo.util.dataholder.Key;

import java.util.Collection;

public interface ObservableConsoleView extends ConsoleView {
    /**
     * The console a process is printed to, put on its process handler when the console attaches to it - what is
     * printed of the process can be followed through it, the way the console shows it.
     */
    Key<ObservableConsoleView> PROCESS_CONSOLE = Key.create("ObservableConsoleView.PROCESS_CONSOLE");

    void addChangeListener(ChangeListener listener, Disposable parent);

    interface ChangeListener {
        default void contentAdded(Collection<ConsoleViewContentType> types) {
        }

        /**
         * @param text what was printed, as it was printed - before it lands in the console
         */
        default void textAdded(String text, ConsoleViewContentType contentType) {
        }

        default void textCleared() {
        }
    }
}
