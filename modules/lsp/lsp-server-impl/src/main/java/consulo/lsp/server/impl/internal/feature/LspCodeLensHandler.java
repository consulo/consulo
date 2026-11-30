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
import consulo.application.ReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayContent;
import consulo.codeEditor.InlayContentSegment;
import consulo.document.Document;
import consulo.execution.internal.lineMarker.RunPoint;
import consulo.execution.internal.lineMarker.RunPoints;
import consulo.execution.lineMarker.RunLineMarkerContributor;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiNameIdentifierOwner;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.CodeLens;
import consulo.lsp.server.impl.internal.protocol.CodeLensParams;
import consulo.lsp.server.impl.internal.protocol.Position;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the lenses the analysis has put above the lines of a document, one for every run of a lens that says
 * something. They are whatever is in the editor at the moment, the client is told to ask again once the analysis of
 * the file has finished. What a lens does when clicked opens a popup of the editor, and there is none here, so a lens
 * asks the client to show the references to the declaration it stands at instead.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspCodeLensHandler {
    private static final String SHOW_REFERENCES = "consulo.showReferences";
    private static final String RUN = "consulo.run";

    private final LspDocumentManager myDocumentManager;

    public LspCodeLensHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<CodeLens>> handle(CodeLensParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(ReadLock.<Object, List<CodeLens>>apply(ignored -> buildRunLenses(openDocument)))
                .then(UIAction.<List<CodeLens>, List<CodeLens>>apply(runLenses -> {
                    List<CodeLens> result = new ArrayList<>(runLenses);
                    result.addAll(build(openDocument));
                    result.sort(Comparator.comparingInt(lens -> lens.range.start.line));
                    return result;
                }))
        );
    }

    /**
     * A lens for each run marker of the file, running what the marker runs.
     */
    @RequiredReadAction
    private static List<CodeLens> buildRunLenses(LspOpenDocument openDocument) {
        PsiFile psiFile = PsiManager.getInstance(openDocument.getProject()).findFile(openDocument.getFile());
        Document document = psiFile == null ? null : PsiDocumentManager.getInstance(openDocument.getProject()).getDocument(psiFile);
        if (psiFile == null || document == null || !PsiDocumentManager.getInstance(openDocument.getProject()).isCommitted(document)) {
            return List.of();
        }

        List<CodeLens> result = new ArrayList<>();
        for (RunPoint runPoint : RunPoints.collect(psiFile)) {
            PsiElement element = runPoint.element();
            int start = element.getTextRange().getStartOffset();
            if (start > document.getTextLength()) {
                continue;
            }

            CodeLens lens = new CodeLens();
            lens.range.start = LspPositions.toPosition(document, document.getLineStartOffset(runPoint.line()));
            lens.range.end = LspPositions.toPosition(document, document.getLineEndOffset(runPoint.line()));
            lens.command.title = "\u25B6 " + runPoint.configuration().getConfigurationSettings().getName();
            lens.command.command = RUN;
            lens.command.arguments = List.of(openDocument.getUri(), LspPositions.toPosition(document, start));
            RunLineMarkerContributor.Info info = runPoint.info();
            String tooltip = info.tooltipProvider == null ? null : info.tooltipProvider.apply(element);
            lens.command.tooltip = tooltip == null ? null : StringUtil.stripHtml(tooltip, false).trim();
            result.add(lens);
        }
        return result;
    }

    @RequiredUIAccess
    private static List<CodeLens> build(LspOpenDocument openDocument) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return List.of();
        }

        Document document = editor.getDocument();
        int textLength = document.getTextLength();
        PsiFile psiFile = PsiDocumentManager.getInstance(openDocument.getProject()).getCachedPsiFile(document);

        List<CodeLens> result = new ArrayList<>();
        for (Inlay<?> inlay : editor.getInlayModel().getBlockElementsInRange(0, textLength)) {
            if (!inlay.isValid() || inlay.getPlacement() != Inlay.Placement.ABOVE_LINE || inlay.getOffset() > textLength) {
                continue;
            }

            InlayContent content = inlay.getRenderer().getContent(inlay);
            if (content == null) {
                continue;
            }

            int line = document.getLineNumber(inlay.getOffset());
            int lineStart = document.getLineStartOffset(line);
            int lineEnd = document.getLineEndOffset(line);

            Position target = findTarget(psiFile, document, inlay.getOffset());

            for (InlayContentSegment segment : content.segments()) {
                String text = segment.text().strip();
                if (text.isEmpty() || !hasLetterOrDigit(text)) {
                    continue;
                }

                CodeLens lens = new CodeLens();
                lens.range.start = LspPositions.toPosition(document, lineStart);
                lens.range.end = LspPositions.toPosition(document, lineEnd);
                lens.command.title = text;
                if (target != null) {
                    lens.command.command = SHOW_REFERENCES;
                    lens.command.arguments = List.of(openDocument.getUri(), target);
                }
                result.add(lens);
            }
        }

        result.sort(Comparator.comparingInt(lens -> lens.range.start.line));
        return result;
    }

    /**
     * A lens stands at the start of what it tells about, which is the declaration its name is in.
     *
     * @return the position of that name, or null when there is no declaration there
     */
    private static @Nullable Position findTarget(@Nullable PsiFile psiFile, Document document, int offset) {
        if (psiFile == null || !psiFile.isValid()) {
            return null;
        }

        return ReadAction.compute(() -> {
            PsiElement element = psiFile.findElementAt(offset);
            while (element != null && !(element instanceof PsiFile)) {
                if (element instanceof PsiNameIdentifierOwner owner) {
                    PsiElement identifier = owner.getNameIdentifier();
                    if (identifier != null && identifier.getTextRange().getStartOffset() >= offset) {
                        int start = identifier.getTextRange().getStartOffset();
                        return start <= document.getTextLength() ? LspPositions.toPosition(document, start) : null;
                    }
                }
                element = element.getParent();
            }
            return null;
        });
    }

    private static boolean hasLetterOrDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
