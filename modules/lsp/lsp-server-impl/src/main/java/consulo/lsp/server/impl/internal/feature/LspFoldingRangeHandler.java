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
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.language.editor.folding.FoldingBuilder;
import consulo.language.editor.folding.FoldingDescriptor;
import consulo.language.editor.folding.LanguageFolding;
import consulo.language.psi.PsiCompiledFile;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.FoldingRange;
import consulo.lsp.server.impl.internal.protocol.FoldingRangeParams;
import consulo.lsp.server.impl.internal.protocol.Position;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Answers folding ranges from the folding builder of the language, for a document the client has open.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspFoldingRangeHandler {
    private final LspDocumentManager myDocumentManager;

    public LspFoldingRangeHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<FoldingRange>> handle(FoldingRangeParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
                    Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
                    if (document != null) {
                        PsiDocumentManager.getInstance(project).commitDocument(document);
                    }
                    return document != null;
                }))
                .then(ReadLock.<Boolean, List<FoldingRange>>apply(hasDocument -> hasDocument ? build(openDocument) : List.of()))
        );
    }

    @RequiredReadAction
    private static List<FoldingRange> build(LspOpenDocument openDocument) {
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        if (document == null) {
            return List.of();
        }

        PsiFile foundFile = PsiManager.getInstance(openDocument.getProject()).findFile(openDocument.getFile());
        if (foundFile == null) {
            return List.of();
        }

        // what is shown of a compiled file is the text read back from it, and that text is what gets folded
        PsiFile psiFile = foundFile instanceof PsiCompiledFile compiledFile ? compiledFile.getDecompiledPsiFile() : foundFile;

        FoldingBuilder builder = FoldingBuilder.forLanguageComposite(psiFile.getLanguage());
        if (builder == null) {
            return List.of();
        }

        List<FoldingRange> ranges = new ArrayList<>();
        for (FoldingDescriptor descriptor : LanguageFolding.buildFoldingDescriptors(builder, psiFile, document, false)) {
            TextRange textRange = descriptor.getRange();
            Position start = LspPositions.toPosition(document, textRange.getStartOffset());
            Position end = LspPositions.toPosition(document, textRange.getEndOffset());
            if (start.line < end.line) {
                ranges.add(new FoldingRange(start.line, start.character, end.line, end.character));
            }
        }

        ranges.sort(Comparator.<FoldingRange>comparingInt(range -> range.startLine).thenComparingInt(range -> range.startCharacter));
        return ranges;
    }
}
