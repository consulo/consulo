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
package consulo.lsp.server.impl.internal.feature;

import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.LspSignatureHelper;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.SignatureHelp;
import consulo.lsp.server.impl.internal.protocol.TextDocumentPositionParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the signatures of the call at a position, the ones the parameter info of the editor shows, with the
 * parameter the position is at.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspSignatureHelpHandler {
    private final LspDocumentManager myDocumentManager;
    private final @Nullable LspSignatureHelper mySignatureHelper;

    public LspSignatureHelpHandler(LspDocumentManager documentManager, @Nullable LspSignatureHelper signatureHelper) {
        myDocumentManager = documentManager;
        mySignatureHelper = signatureHelper;
    }

    public CompletableFuture<Optional<SignatureHelp>> handle(TextDocumentPositionParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        LspSignatureHelper signatureHelper = mySignatureHelper;
        if (openDocument == null || signatureHelper == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Integer>apply(ignored -> {
                    Editor editor = openDocument.getEditor();
                    if (editor == null || editor.isDisposed()) {
                        return -1;
                    }

                    Document document = editor.getDocument();
                    PsiDocumentManager.getInstance(project).commitDocument(document);

                    int offset = LspPositions.toOffset(document, params.position);
                    editor.getCaretModel().moveToOffset(offset);
                    return offset;
                }))
                .then(ReadLock.<Integer, Optional<SignatureHelp>>apply(offset -> {
                    Editor editor = openDocument.getEditor();
                    if (offset < 0 || editor == null || editor.isDisposed()) {
                        return Optional.empty();
                    }

                    PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
                    if (psiFile == null || offset > editor.getDocument().getTextLength()) {
                        return Optional.empty();
                    }
                    return Optional.ofNullable(signatureHelper.find(editor, psiFile, offset));
                }))
        );
    }
}
