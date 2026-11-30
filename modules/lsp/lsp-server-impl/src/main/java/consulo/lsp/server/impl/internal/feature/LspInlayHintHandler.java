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

import consulo.codeEditor.Editor;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayContent;
import consulo.codeEditor.InlayContentSegment;
import consulo.codeEditor.InlayModel;
import consulo.document.Document;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.InlayHint;
import consulo.lsp.server.impl.internal.protocol.InlayHintParams;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the hints the analysis has put into the editor of a document: the ones inside a line, and the ones after
 * its end. The hints are whatever is in the editor at the moment, the client is told to ask again once the analysis
 * of the file has finished.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspInlayHintHandler {
    private final LspDocumentManager myDocumentManager;

    public LspInlayHintHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<InlayHint>> handle(InlayHintParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, List<InlayHint>>apply(ignored -> build(openDocument, params)))
        );
    }

    @RequiredUIAccess
    private static List<InlayHint> build(LspOpenDocument openDocument, InlayHintParams params) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return List.of();
        }

        Document document = editor.getDocument();
        int start = LspPositions.toOffset(document, params.range.start);
        int end = LspPositions.toOffset(document, params.range.end);
        if (start > end) {
            return List.of();
        }

        InlayModel inlayModel = editor.getInlayModel();
        List<InlayHint> result = new ArrayList<>();
        for (Inlay<?> inlay : inlayModel.getInlineElementsInRange(start, end)) {
            add(result, document, inlay, inlay.getOffset(), !inlay.isRelatedToPrecedingText());
        }

        for (Inlay<?> inlay : inlayModel.getAfterLineEndElementsInRange(start, end)) {
            int line = document.getLineNumber(Math.min(inlay.getOffset(), document.getTextLength()));
            add(result, document, inlay, document.getLineEndOffset(line), false);
        }

        result.sort(Comparator.<InlayHint>comparingInt(hint -> hint.position.line).thenComparingInt(hint -> hint.position.character));
        return result;
    }

    private static void add(List<InlayHint> result, Document document, Inlay<?> inlay, int offset, boolean beforeText) {
        if (!inlay.isValid() || offset > document.getTextLength()) {
            return;
        }

        InlayContent content = inlay.getRenderer().getContent(inlay);
        if (content == null) {
            return;
        }

        StringBuilder label = new StringBuilder();
        for (InlayContentSegment segment : content.segments()) {
            label.append(segment.text());
        }

        if (label.toString().isBlank()) {
            return;
        }

        InlayHint hint = new InlayHint();
        hint.position = LspPositions.toPosition(document, offset);
        hint.label = label.toString();
        hint.paddingRight = beforeText;
        result.add(hint);
    }
}
