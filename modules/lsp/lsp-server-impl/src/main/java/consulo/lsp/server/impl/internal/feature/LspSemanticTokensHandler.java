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
import consulo.codeEditor.EditorHighlighter;
import consulo.colorScheme.TextAttributesKey;
import consulo.codeEditor.HighlighterIterator;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.language.editor.highlight.EditorHighlighterFactory;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.highlight.LspHighlightManager;
import consulo.lsp.server.impl.internal.highlight.LspHighlightResult;
import consulo.lsp.server.impl.internal.protocol.SemanticTokens;
import consulo.lsp.server.impl.internal.protocol.SemanticTokensParams;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/**
 * Answers tokens from the lexer of the language, which needs no tree, no index and no analysis, so the answer never
 * waits for them. What the analysis found for the same version of the document is laid over the lexer tokens.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspSemanticTokensHandler {
    private static final int TOKEN_SIZE = 5;

    private final LspDocumentManager myDocumentManager;
    private final LspHighlightManager myHighlightManager;

    public LspSemanticTokensHandler(LspDocumentManager documentManager, LspHighlightManager highlightManager) {
        myDocumentManager = documentManager;
        myHighlightManager = highlightManager;
    }

    public CompletableFuture<SemanticTokens> handle(SemanticTokensParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(new SemanticTokens());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(ReadLock.<Object, SemanticTokens>apply(ignored -> build(openDocument)))
        );
    }

    @RequiredReadAction
    private SemanticTokens build(LspOpenDocument openDocument) {
        Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
        if (document == null) {
            return new SemanticTokens();
        }

        EditorHighlighter highlighter =
            EditorHighlighterFactory.getInstance().createEditorHighlighter(openDocument.getProject(), openDocument.getFile());
        highlighter.setText(document.getImmutableCharSequence());

        int textLength = document.getTextLength();
        int[] types = new int[textLength];
        Arrays.fill(types, LspSemanticTokenTypes.NONE);

        HighlighterIterator iterator = highlighter.createIterator(0);
        while (!iterator.atEnd()) {
            int type = LspSemanticTokenTypes.find(iterator.getTextAttributesKeys());
            if (type != LspSemanticTokenTypes.NONE) {
                Arrays.fill(types, Math.min(iterator.getStart(), textLength), Math.min(iterator.getEnd(), textLength), type);
            }
            iterator.advance();
        }

        LspHighlightResult analysis = myHighlightManager.getResult(openDocument.getUri());
        if (analysis != null && analysis.getVersion() == openDocument.getVersion()) {
            for (HighlightInfo info : analysis.getInfos()) {
                TextAttributesKey forcedKey = info.getForcedTextAttributesKey();
                TextAttributesKey key = forcedKey != null ? forcedKey : info.getType().getAttributesKey();
                int type = LspSemanticTokenTypes.find(new TextAttributesKey[]{key});
                if (type != LspSemanticTokenTypes.NONE) {
                    int start = Math.min(info.getActualStartOffset(), textLength);
                    int end = Math.min(info.getActualEndOffset(), textLength);
                    if (start < end) {
                        Arrays.fill(types, start, end, type);
                    }
                }
            }
        }

        int[] data = new int[64];
        int size = 0;
        int previousLine = 0;
        int previousStart = 0;

        int lineCount = document.getLineCount();
        for (int line = 0; line < lineCount; line++) {
            int lineStart = document.getLineStartOffset(line);
            int lineEnd = document.getLineEndOffset(line);

            int offset = lineStart;
            while (offset < lineEnd) {
                int type = types[offset];
                int end = offset + 1;
                while (end < lineEnd && types[end] == type) {
                    end++;
                }

                if (type != LspSemanticTokenTypes.NONE) {
                    if (size + TOKEN_SIZE > data.length) {
                        int[] grown = new int[data.length * 2];
                        System.arraycopy(data, 0, grown, 0, size);
                        data = grown;
                    }

                    int character = offset - lineStart;
                    data[size++] = line - previousLine;
                    data[size++] = line == previousLine ? character - previousStart : character;
                    data[size++] = end - offset;
                    data[size++] = type;
                    data[size++] = 0;

                    previousLine = line;
                    previousStart = character;
                }
                offset = end;
            }
        }

        int[] result = new int[size];
        System.arraycopy(data, 0, result, 0, size);
        return new SemanticTokens(result);
    }
}
