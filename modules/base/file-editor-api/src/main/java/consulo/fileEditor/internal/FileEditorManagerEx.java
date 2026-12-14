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
package consulo.fileEditor.internal;

import java.util.concurrent.CompletableFuture;
import consulo.navigation.OpenFileDescriptor;
import consulo.fileEditor.FileEditorOpenResult;
import consulo.codeEditor.Editor;
import consulo.component.util.BusyObject;
import consulo.fileEditor.FileEditorManager;
import consulo.project.Project;
import consulo.util.dataholder.Key;

public abstract class FileEditorManagerEx extends FileEditorManager implements BusyObject {
    /**
     * As {@link #openEditorAsync(OpenFileDescriptor, boolean)}, without a progress: for a caller which shows its own.
     */
    public abstract CompletableFuture<FileEditorOpenResult> openEditorWithoutProgressAsync(OpenFileDescriptor descriptor, boolean focusEditor);

    /**
     * Tells descriptor to navigate in specific editor rather than file editor in main IDEA window.
     * For example if you want to navigate in editor embedded into modal dialog, you should provide this data.
     */
    public static final Key<Editor> NAVIGATE_IN_EDITOR = Key.create("NAVIGATE_IN_EDITOR");

    public static FileEditorManagerEx getInstanceEx(Project project) {
        return (FileEditorManagerEx) getInstance(project);
    }
}
