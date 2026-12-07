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
package consulo.codeEditor.impl.zombie;

import consulo.codeEditor.internal.zombie.*;
import consulo.annotation.component.ExtensionImpl;
import consulo.codeEditor.Editor;
import consulo.codeEditor.event.EditorFactoryEvent;
import consulo.codeEditor.event.EditorFactoryListener;
import consulo.component.ProcessCanceledException;
import consulo.logging.Logger;
import consulo.project.Project;

/**
 * Turns the markup of an editor into zombies right before the editor is released
 */
@ExtensionImpl
public class ZombieEditorFactoryListener implements EditorFactoryListener {
    private static final Logger LOG = Logger.getInstance(ZombieEditorFactoryListener.class);

    @Override
    public void editorReleased(EditorFactoryEvent event) {
        Editor editor = event.getEditor();
        Project project = editor.getProject();
        if (project == null || project.isDisposed() || project.isDefault()) {
            return;
        }
        try {
            Necropolis necropolis = Necropolis.getInstanceIfCreated(project);
            if (necropolis != null) {
                necropolis.turnIntoZombiesAndBury(editor);
            }
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (Throwable e) {
            LOG.warn("Exception during editor closing", e);
        }
    }
}
