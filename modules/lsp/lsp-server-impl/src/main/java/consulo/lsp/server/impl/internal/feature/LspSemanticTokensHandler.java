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
import consulo.codeEditor.EditorHighlighter;
import consulo.codeEditor.HighlighterIterator;
import consulo.colorScheme.TextAttributesKey;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.highlight.EditorHighlighterFactory;
import consulo.language.editor.highlight.LexerEditorHighlighter;
import consulo.language.editor.highlight.SyntaxHighlighter;
import consulo.language.editor.highlight.SyntaxHighlighterFactory;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.internal.InjectedHighlightTokenInfo;
import consulo.language.internal.InjectedLanguageManagerInternal;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.highlight.LspHighlightManager;
import consulo.lsp.server.impl.internal.protocol.SemanticTokens;
import consulo.lsp.server.impl.internal.protocol.SemanticTokensDelta;
import consulo.lsp.server.impl.internal.protocol.SemanticTokensDeltaParams;
import consulo.lsp.server.impl.internal.protocol.SemanticTokensEdit;
import consulo.lsp.server.impl.internal.protocol.SemanticTokensParams;
import consulo.project.Project;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Answers tokens from the lexer of the language, which needs no tree, no index and no analysis, so the answer never
 * waits for them. What the analysis left on the document is laid over the lexer tokens. A client which has the tokens
 * answered last is answered with what changed since them.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspSemanticTokensHandler {
    private static final int TOKEN_SIZE = 5;

    private final LspDocumentManager myDocumentManager;
    private final LspHighlightManager myHighlightManager;
    // the tokens answered last, by the uri of the document
    private final Map<String, SemanticTokens> myLastTokens = new ConcurrentHashMap<>();
    private final AtomicLong myNextResultId = new AtomicLong();

    public LspSemanticTokensHandler(LspDocumentManager documentManager, LspHighlightManager highlightManager) {
        myDocumentManager = documentManager;
        myHighlightManager = highlightManager;
    }

    public CompletableFuture<SemanticTokens> handle(SemanticTokensParams params) {
        String uri = params.textDocument.uri;
        LspOpenDocument openDocument = myDocumentManager.getDocument(uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(new SemanticTokens());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(ReadLock.<Object, SemanticTokens>apply(ignored -> remember(uri, nextResultId(), build(openDocument))))
        );
    }

    /**
     * {@code textDocument/semanticTokens/full/delta}: what changed since the tokens the client has, or all of them when
     * those are not the ones answered last.
     */
    public CompletableFuture<Object> handleDelta(SemanticTokensDeltaParams params) {
        String uri = params.textDocument.uri;
        LspOpenDocument openDocument = myDocumentManager.getDocument(uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(new SemanticTokens());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(ReadLock.<Object, Object>apply(ignored -> {
                SemanticTokens previous = myLastTokens.get(uri);
                String resultId = nextResultId();
                SemanticTokens tokens = remember(uri, resultId, build(openDocument));
                if (previous == null || !params.previousResultId.equals(previous.resultId)) {
                    return tokens;
                }
                return new SemanticTokensDelta(resultId, diff(previous.data, tokens.data));
            }))
        );
    }

    public void forget(String uri) {
        myLastTokens.remove(uri);
    }

    private String nextResultId() {
        return String.valueOf(myNextResultId.incrementAndGet());
    }

    private SemanticTokens remember(String uri, String resultId, int[] data) {
        SemanticTokens tokens = new SemanticTokens(resultId, data);
        if (myDocumentManager.getDocument(uri) != null) {
            myLastTokens.put(uri, tokens);
        }
        return tokens;
    }

    /**
     * The numbers of a token are relative to the token before, so an edit changes only the tokens around it: what is
     * the same at the start and at the end is kept, in whole tokens.
     */
    static List<SemanticTokensEdit> diff(int[] previous, int[] current) {
        int prefix = 0;
        int max = Math.min(previous.length, current.length);
        while (prefix < max && previous[prefix] == current[prefix]) {
            prefix++;
        }
        prefix -= prefix % TOKEN_SIZE;

        int suffix = 0;
        int maxSuffix = max - prefix;
        while (suffix < maxSuffix && previous[previous.length - 1 - suffix] == current[current.length - 1 - suffix]) {
            suffix++;
        }
        suffix -= suffix % TOKEN_SIZE;

        int deleteCount = previous.length - prefix - suffix;
        int insertCount = current.length - prefix - suffix;
        if (deleteCount == 0 && insertCount == 0) {
            return List.of();
        }
        return List.of(new SemanticTokensEdit(prefix, deleteCount, Arrays.copyOfRange(current, prefix, prefix + insertCount)));
    }

    @RequiredReadAction
    private int[] build(LspOpenDocument openDocument) {
        Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
        if (document == null) {
            return new int[0];
        }

        EditorHighlighter highlighter = getHighlighter(openDocument, document);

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

        paintInjected(openDocument.getProject(), document, types);

        // once the analysis was told, what it left on the document is laid over: its highlighters follow the edits and
        // stay until the next round replaces them, so a keystroke does not take the colours back to the lexer ones
        if (myHighlightManager.getResult(openDocument.getUri()) != null) {
            DaemonCodeAnalyzer.processHighlights(document, openDocument.getProject(), null, 0, textLength, info -> {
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
                return true;
            });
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

        return Arrays.copyOf(data, size);
    }

    /**
     * The highlighter of the editor follows the document and lexes only what changed; the whole text is lexed only until the
     * editor has got its highlighter.
     */
    @RequiredReadAction
    private static EditorHighlighter getHighlighter(LspOpenDocument openDocument, Document document) {
        Editor editor = openDocument.getEditor();
        if (editor != null && !editor.isDisposed() && editor.getHighlighter() instanceof LexerEditorHighlighter highlighter) {
            return highlighter;
        }

        EditorHighlighter highlighter =
            EditorHighlighterFactory.getInstance().createEditorHighlighter(openDocument.getProject(), openDocument.getFile());
        highlighter.setText(document.getImmutableCharSequence());
        return highlighter;
    }

    /**
     * The fragments of other languages injected into the file - a regular expression in a string, say - are coloured
     * as their language lexes them: over the host, a token of no colour erasing the host's one.
     */
    @RequiredReadAction
    private static void paintInjected(Project project, Document document, int[] types) {
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        PsiFile file = documentManager.isCommitted(document) ? documentManager.getPsiFile(document) : null;
        if (file == null || !(InjectedLanguageManager.getInstance(project) instanceof InjectedLanguageManagerInternal manager)) {
            return;
        }

        Set<PsiFile> injectedFiles = new LinkedHashSet<>();
        PsiTreeUtil.processElements(file, element -> {
            if (element instanceof PsiLanguageInjectionHost) {
                manager.enumerateEx(element, file, false, (injectedPsi, places) -> injectedFiles.add(injectedPsi));
            }
            return true;
        });

        for (PsiFile injectedFile : injectedFiles) {
            PsiLanguageInjectionHost.Place shreds = manager.getShreds(injectedFile);
            List<InjectedHighlightTokenInfo> tokens = manager.getHighlightTokens(injectedFile);
            if (shreds == null || tokens == null) {
                continue;
            }
            SyntaxHighlighter highlighter =
                SyntaxHighlighterFactory.getSyntaxHighlighter(injectedFile.getLanguage(), project, injectedFile.getVirtualFile());

            for (InjectedHighlightTokenInfo token : tokens) {
                if (token.rangeInsideInjectionHost.isEmpty() || token.shredIndex < 0 || token.shredIndex >= shreds.size()) {
                    continue;
                }
                PsiLanguageInjectionHost host = shreds.get(token.shredIndex).getHost();
                if (host == null) {
                    continue;
                }
                TextRange range = token.rangeInsideInjectionHost.shiftRight(host.getTextRange().getStartOffset());
                int start = Math.min(range.getStartOffset(), types.length);
                int end = Math.min(range.getEndOffset(), types.length);
                if (start < end) {
                    Arrays.fill(types, start, end, LspSemanticTokenTypes.find(highlighter.getTokenHighlights(token.type)));
                }
            }
        }
    }
}
