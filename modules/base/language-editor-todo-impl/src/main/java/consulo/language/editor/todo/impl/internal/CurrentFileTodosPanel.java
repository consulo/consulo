/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.event.FileEditorManagerEvent;
import consulo.fileEditor.event.FileEditorManagerListener;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.virtualFileSystem.VirtualFile;

class CurrentFileTodosPanel extends TodoPanel {
    @RequiredUIAccess
    CurrentFileTodosPanel(Project project, TodoPanelSettings settings, Content content) {
        super(project, settings, true, content, new CurrentFileTodosTreeBuilder(project));

        CurrentFileTodosTreeBuilder builder = (CurrentFileTodosTreeBuilder) getTreeBuilder();
        VirtualFile[] files = FileEditorManager.getInstance(project).getSelectedFiles();
        builder.setFile(files.length == 0 ? null : files[0]);
        project.getMessageBus().connect(this).subscribe(FileEditorManagerListener.class, new FileEditorManagerListener() {
            @Override
            public void selectionChanged(FileEditorManagerEvent e) {
                builder.setFile(e.getNewFile());
            }
        });
    }
}
