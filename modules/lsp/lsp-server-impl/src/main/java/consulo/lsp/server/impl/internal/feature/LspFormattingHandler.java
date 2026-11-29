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

import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.DocumentFormattingParams;
import consulo.lsp.server.impl.internal.protocol.Range;
import consulo.lsp.server.impl.internal.protocol.TextEdit;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Formats a copy of the file with the code style of the project and answers the difference as an edit. The document
 * itself is left as the client has it: the client applies the edit and sends the change back.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspFormattingHandler {
    private final LspDocumentManager myDocumentManager;

    public LspFormattingHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<TextEdit>> handle(DocumentFormattingParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, List<TextEdit>>apply(ignored -> format(openDocument)))
        );
    }

    @RequiredUIAccess
    private static List<TextEdit> format(LspOpenDocument openDocument) {
        Project project = openDocument.getProject();
        Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
        if (document == null) {
            return List.of();
        }

        PsiDocumentManager.getInstance(project).commitDocument(document);
        PsiFile psiFile = PsiManager.getInstance(project).findFile(openDocument.getFile());
        if (psiFile == null) {
            return List.of();
        }

        PsiFile copy = (PsiFile) psiFile.copy();
        CommandProcessor.getInstance()
            .newCommand()
            .project(project)
            .inWriteAction()
            .run(() -> CodeStyleManager.getInstance(project).reformat(copy));

        String oldText = document.getText();
        String newText = copy.getText();
        if (oldText.equals(newText)) {
            return List.of();
        }

        int prefix = 0;
        int limit = Math.min(oldText.length(), newText.length());
        while (prefix < limit && oldText.charAt(prefix) == newText.charAt(prefix)) {
            prefix++;
        }

        int suffix = 0;
        while (suffix < limit - prefix
            && oldText.charAt(oldText.length() - 1 - suffix) == newText.charAt(newText.length() - 1 - suffix)) {
            suffix++;
        }

        Range range = new Range();
        range.start = LspPositions.toPosition(document, prefix);
        range.end = LspPositions.toPosition(document, oldText.length() - suffix);
        return List.of(new TextEdit(range, newText.substring(prefix, newText.length() - suffix)));
    }
}
