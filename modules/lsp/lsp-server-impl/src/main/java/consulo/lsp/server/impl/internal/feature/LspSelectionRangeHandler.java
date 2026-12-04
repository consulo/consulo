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
import consulo.language.editor.action.SelectWordUtil;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.SelectionRange;
import consulo.lsp.server.impl.internal.protocol.SelectionRangeParams;
import consulo.lsp.server.protocol.Position;
import consulo.lsp.server.protocol.Range;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * {@code textDocument/selectionRange}: what Extend Selection of Consulo grows the selection to from a position - the
 * word, the expression, the statement, the block, and so on up to the whole file.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public class LspSelectionRangeHandler {
    private final LspDocumentManager myDocumentManager;

    public LspSelectionRangeHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<SelectionRange>> handle(SelectionRangeParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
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
                .then(ReadLock.<Boolean, List<SelectionRange>>apply(ready -> ready ? build(openDocument, params) : List.of()))
        );
    }

    @RequiredReadAction
    private static List<SelectionRange> build(LspOpenDocument openDocument, SelectionRangeParams params) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return List.of();
        }

        Document document = editor.getDocument();
        PsiFile psiFile = PsiDocumentManager.getInstance(openDocument.getProject()).getPsiFile(document);
        if (psiFile == null) {
            return List.of();
        }

        List<SelectionRange> result = new ArrayList<>(params.positions.size());
        for (Position position : params.positions) {
            result.add(selectionRange(editor, document, psiFile, LspPositions.toOffset(document, position)));
        }
        return result;
    }

    /**
     * The ranges around the offset, each inside the next one.
     */
    @RequiredReadAction
    private static SelectionRange selectionRange(Editor editor, Document document, PsiFile psiFile, int offset) {
        CharSequence text = document.getImmutableCharSequence();
        PsiElement element = findElement(psiFile, offset);

        Set<TextRange> ranges = new LinkedHashSet<>();
        SelectWordUtil.processRanges(element, text, offset, editor, range -> {
            if (range.containsOffset(offset)) {
                ranges.add(range);
            }
            return false;
        });
        ranges.add(new TextRange(0, document.getTextLength()));

        List<TextRange> sorted = new ArrayList<>(ranges);
        sorted.sort(Comparator.comparingInt(TextRange::getLength));

        // the chain goes outwards: a range which does not hold the one before it is no step of it
        List<TextRange> chain = new ArrayList<>();
        for (TextRange range : sorted) {
            if (chain.isEmpty() || range.contains(chain.get(chain.size() - 1)) && !range.equals(chain.get(chain.size() - 1))) {
                chain.add(range);
            }
        }

        SelectionRange outer = null;
        for (int i = chain.size() - 1; i >= 0; i--) {
            SelectionRange selectionRange = new SelectionRange();
            selectionRange.range = toRange(document, chain.get(i));
            selectionRange.parent = outer;
            outer = selectionRange;
        }
        // the chain holds at least the whole file
        return outer == null ? new SelectionRange() : outer;
    }

    /**
     * The element the caret is in, or the one it is right after - at the end of a word the caret stands past it.
     */
    @RequiredReadAction
    private static @Nullable PsiElement findElement(PsiFile psiFile, int offset) {
        PsiElement element = psiFile.findElementAt(offset);
        if ((element == null || element.getText().isBlank()) && offset > 0) {
            PsiElement previous = psiFile.findElementAt(offset - 1);
            if (previous != null) {
                return previous;
            }
        }
        return element;
    }

    private static Range toRange(Document document, TextRange textRange) {
        Range range = new Range();
        range.start = LspPositions.toPosition(document, textRange.getStartOffset());
        range.end = LspPositions.toPosition(document, textRange.getEndOffset());
        return range;
    }
}
