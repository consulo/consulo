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

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.editor.documentation.DocumentationManager;
import consulo.language.editor.documentation.DocumentationManagerProtocol;
import consulo.language.editor.internal.DocumentationManagerHelper;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.DocumentationLinkParams;
import consulo.lsp.server.impl.internal.protocol.Hover;
import consulo.lsp.server.impl.internal.protocol.Location;
import consulo.lsp.server.impl.internal.protocol.Range;
import consulo.lsp.server.impl.internal.protocol.TextDocumentPositionParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the documentation of the element at a position, the one the quick documentation of the editor shows. It is
 * HTML and is sent as it is: Markdown takes HTML inside it, so nothing is lost by converting.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspHoverHandler {
    private final LspDocumentManager myDocumentManager;

    public LspHoverHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<Optional<Hover>> handle(TextDocumentPositionParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
                    Editor editor = openDocument.getEditor();
                    if (editor == null || editor.isDisposed()) {
                        return Boolean.FALSE;
                    }

                    PsiDocumentManager.getInstance(project).commitDocument(editor.getDocument());
                    return Boolean.TRUE;
                }))
                .then(ReadLock.<Boolean, Optional<Hover>>apply(ready -> ready ? build(openDocument, params) : Optional.empty()))
        );
    }

    /**
     * Answers where a link inside the documentation of the element at a position leads to.
     */
    public CompletableFuture<List<Location>> resolveLink(DocumentationLinkParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(ReadLock.<Object, List<Location>>apply(ignored -> resolveLink(openDocument, params)))
        );
    }

    @RequiredReadAction
    private static List<Location> resolveLink(LspOpenDocument openDocument, DocumentationLinkParams params) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return List.of();
        }

        Project project = openDocument.getProject();
        Document document = editor.getDocument();
        PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(document);
        int offset = LspPositions.toOffset(document, params.position);
        if (psiFile == null || offset >= document.getTextLength()) {
            return List.of();
        }

        PsiElement context = psiFile.findElementAt(offset);
        if (context == null) {
            return List.of();
        }

        PsiElement target = DocumentationManager.getInstance(project).findTargetElement(editor, offset, psiFile, context);
        if (target == null) {
            return List.of();
        }

        String protocol = DocumentationManagerProtocol.PSI_ELEMENT_PROTOCOL;
        String reference = params.link.startsWith(protocol) ? params.link.substring(protocol.length()) : params.link;

        // what follows the separator names a place inside the documentation of the element, not another element
        int anchor = reference.lastIndexOf(DocumentationManagerProtocol.PSI_ELEMENT_PROTOCOL_REF_SEPARATOR);
        if (anchor >= 0) {
            reference = reference.substring(0, anchor);
        }

        PsiElement linked = DocumentationManagerHelper.resolvePsiElementLink(target, reference);
        if (linked == null || !linked.isValid()) {
            return List.of();
        }

        Location location = LspLocations.toLocation(linked);
        return location == null ? List.of() : List.of(location);
    }

    @RequiredReadAction
    private static Optional<Hover> build(LspOpenDocument openDocument, TextDocumentPositionParams params) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return Optional.empty();
        }

        Project project = openDocument.getProject();
        Document document = editor.getDocument();
        PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(document);
        int offset = LspPositions.toOffset(document, params.position);
        if (psiFile == null || offset >= document.getTextLength()) {
            return Optional.empty();
        }

        PsiElement context = psiFile.findElementAt(offset);
        if (context == null || context.getTextRange().isEmpty() || context.getText().isBlank()) {
            return Optional.empty();
        }

        DocumentationManager documentationManager = DocumentationManager.getInstance(project);
        PsiElement target = documentationManager.findTargetElement(editor, offset, psiFile, context);
        if (target == null) {
            return Optional.empty();
        }

        String html = documentationManager.generateDocumentation(target, context, true);
        if (html == null || html.isBlank()) {
            return Optional.empty();
        }

        Hover hover = new Hover();
        hover.contents.value = html;

        TextRange textRange = context.getTextRange();
        if (textRange.getEndOffset() <= document.getTextLength()) {
            Range range = new Range();
            range.start = LspPositions.toPosition(document, textRange.getStartOffset());
            range.end = LspPositions.toPosition(document, textRange.getEndOffset());
            hover.range = range;
        }
        return Optional.of(hover);
    }
}
