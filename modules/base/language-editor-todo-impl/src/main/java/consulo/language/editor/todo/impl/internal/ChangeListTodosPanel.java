/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.language.editor.todo.impl.internal;

import consulo.application.ui.util.TodoPanelSettings;
import consulo.disposer.Disposer;
import consulo.language.editor.todo.impl.internal.localize.LanguageTodoLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeList;
import consulo.versionControlSystem.change.ChangeListAdapter;
import consulo.versionControlSystem.change.ChangeListManager;

import java.util.Collection;

public class ChangeListTodosPanel extends TodoPanel {
    @RequiredUIAccess
    public ChangeListTodosPanel(Project project, TodoPanelSettings settings, Content content, TodoTreeBuilder treeBuilder) {
        super(project, settings, false, content, treeBuilder);

        ChangeListManager changeListManager = ChangeListManager.getInstance(project);
        MyChangeListManagerListener listener = new MyChangeListManagerListener();
        changeListManager.addChangeListListener(listener);
        Disposer.register(this, () -> changeListManager.removeChangeListListener(listener));
    }

    private void updateDisplayName(ChangeList list) {
        getUIAccess().giveIfNeed(() -> setDisplayName(LanguageTodoLocalize.changelistTodoTitle(list.getName())));
    }

    private final class MyChangeListManagerListener extends ChangeListAdapter {
        @Override
        public void defaultListChanged(ChangeList oldDefaultList, ChangeList newDefaultList) {
            getTreeBuilder().rebuildCache();
            updateDisplayName(newDefaultList);
        }

        @Override
        public void changeListRenamed(ChangeList list, String oldName) {
            updateDisplayName(list);
        }

        @Override
        public void changesMoved(Collection<Change> changes, ChangeList fromList, ChangeList toList) {
            getTreeBuilder().rebuildCache();
        }
    }
}
