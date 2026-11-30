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
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.LspUsageHighlighter;
import consulo.lsp.server.impl.internal.LspUsages;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.DocumentHighlight;
import consulo.lsp.server.impl.internal.protocol.DocumentHighlightParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the usages of the element at a position inside its file - what the editor marks under the caret.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspDocumentHighlightHandler {
    private final LspDocumentManager myDocumentManager;
    private final @Nullable LspUsageHighlighter myUsageHighlighter;

    public LspDocumentHighlightHandler(LspDocumentManager documentManager, @Nullable LspUsageHighlighter usageHighlighter) {
        myDocumentManager = documentManager;
        myUsageHighlighter = usageHighlighter;
    }

    public CompletableFuture<List<DocumentHighlight>> handle(DocumentHighlightParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        LspUsageHighlighter usageHighlighter = myUsageHighlighter;
        if (openDocument == null || usageHighlighter == null) {
            return CompletableFuture.completedFuture(List.of());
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
                .then(ReadLock.<Integer, List<DocumentHighlight>>apply(
                    offset -> offset < 0 ? List.of() : build(openDocument, usageHighlighter, offset)
                ))
        );
    }

    @RequiredReadAction
    private static List<DocumentHighlight> build(LspOpenDocument openDocument, LspUsageHighlighter usageHighlighter, int offset) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return List.of();
        }

        Document document = editor.getDocument();
        PsiFile psiFile = PsiDocumentManager.getInstance(openDocument.getProject()).getPsiFile(document);
        if (psiFile == null || offset > document.getTextLength()) {
            return List.of();
        }

        LspUsages usages = usageHighlighter.find(editor, psiFile, offset);

        Map<TextRange, Integer> kinds = new LinkedHashMap<>();
        for (TextRange range : usages.read()) {
            kinds.put(range, DocumentHighlight.READ);
        }
        for (TextRange range : usages.write()) {
            kinds.put(range, DocumentHighlight.WRITE);
        }

        List<DocumentHighlight> result = new ArrayList<>(kinds.size());
        for (Map.Entry<TextRange, Integer> entry : kinds.entrySet()) {
            TextRange range = entry.getKey();
            if (range.getEndOffset() > document.getTextLength()) {
                continue;
            }

            DocumentHighlight highlight = new DocumentHighlight();
            highlight.range.start = LspPositions.toPosition(document, range.getStartOffset());
            highlight.range.end = LspPositions.toPosition(document, range.getEndOffset());
            highlight.kind = entry.getValue();
            result.add(highlight);
        }
        return result;
    }
}
