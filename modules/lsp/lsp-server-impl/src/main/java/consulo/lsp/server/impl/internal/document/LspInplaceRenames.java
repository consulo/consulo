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
package consulo.lsp.server.impl.internal.document;

import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.language.editor.refactoring.rename.inplace.InplaceRefactoring;
import consulo.language.editor.template.TemplateState;
import consulo.language.editor.template.event.TemplateManagerListener;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.LspClient;
import consulo.lsp.server.impl.internal.protocol.RenameAtParams;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An in-place refactoring started in an editor of the server - the in-place rename, a variable a refactoring introduced -
 * whose name the user would type right in the editor: the client renames in place itself, so the template ends with the
 * name it has, and the client starts its own rename there once it has the changes.
 *
 * @author VISTALL
 * @since 2026-12-09
 */
public class LspInplaceRenames {
    private final LspDocumentManager myDocumentManager;
    private final LspClient myClient;
    private final UIAccess myUIAccess;
    private final Disposable myDisposable;
    private final Set<Project> myProjects = ConcurrentHashMap.newKeySet();

    public LspInplaceRenames(LspDocumentManager documentManager, LspClient client, UIAccess uiAccess, Disposable disposable) {
        myDocumentManager = documentManager;
        myClient = client;
        myUIAccess = uiAccess;
        myDisposable = disposable;
    }

    public void follow(Project project) {
        if (myProjects.add(project)) {
            project.getMessageBus().connect(myDisposable).subscribe(TemplateManagerListener.class, this::templateStarted);
        }
    }

    @RequiredUIAccess
    private void templateStarted(TemplateState state) {
        Editor editor = state.getEditor();
        Document document = editor.getDocument();
        LspOpenDocument openDocument = LspOpenDocument.of(document);
        TextRange range = state.getCurrentVariableRange();
        if (openDocument == null || openDocument.getEditor() != editor || range == null
            || InplaceRefactoring.getActiveInplaceRenamer(editor) == null) {
            return;
        }

        RangeMarker name = document.createRangeMarker(range.getStartOffset(), range.getStartOffset());
        // not while the template starts; the refactoring may also have ended it by itself meanwhile, with the name it has
        myUIAccess.give(() -> {
            try {
                if (!name.isValid()) {
                    return;
                }
                if (!state.isFinished()) {
                    state.gotoEnd(false);
                }

                RenameAtParams params = new RenameAtParams();
                params.uri = openDocument.getUri();
                params.position = LspPositions.toPosition(document, name.getStartOffset());
                myDocumentManager.whenPushed().thenRun(() -> myClient.notify("consulo/renameAt", params));
            }
            finally {
                name.dispose();
            }
        });
    }
}
