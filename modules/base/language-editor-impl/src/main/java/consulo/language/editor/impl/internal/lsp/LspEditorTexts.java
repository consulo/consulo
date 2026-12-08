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
package consulo.language.editor.impl.internal.lsp;

import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.language.editor.impl.internal.template.TemplateManagerImpl;
import consulo.language.editor.impl.internal.template.TemplateStateImpl;
import consulo.lsp.server.LspTextDiff;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;

/**
 * Takes back what was tried out in an editor of the server only to tell the client what it does.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
final class LspEditorTexts {
    /**
     * Ends the template which is active in the editor, if any, and gives the document of the editor the text.
     */
    @RequiredUIAccess
    static void restore(Project project, Editor editor, String text) {
        TemplateStateImpl state = TemplateManagerImpl.getTemplateStateImpl(editor);
        if (state != null) {
            CommandProcessor.getInstance().newCommand().project(project).run(() -> state.gotoEnd(true));
        }

        Document document = editor.getDocument();
        LspTextDiff diff = LspTextDiff.of(document.getText(), text);
        if (diff != null) {
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .inWriteAction()
                .run(() -> document.replaceString(diff.start(), diff.oldEnd(), diff.newFragment()));
        }
    }

    private LspEditorTexts() {
    }
}
