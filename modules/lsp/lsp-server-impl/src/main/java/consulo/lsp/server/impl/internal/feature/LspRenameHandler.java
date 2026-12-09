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
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.refactoring.rename.AutomaticRenamerFactory;
import consulo.language.editor.refactoring.rename.RenameProcessor;
import consulo.language.editor.refactoring.rename.RenamePsiElementProcessor;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiNamedElement;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.PrepareRenameResult;
import consulo.lsp.server.impl.internal.protocol.RenameParams;
import consulo.lsp.server.protocol.Position;
import consulo.lsp.server.protocol.Range;
import consulo.lsp.server.protocol.TextDocumentPositionParams;
import consulo.lsp.server.protocol.WorkspaceEdit;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * {@code textDocument/prepareRename} and {@code textDocument/rename}: the Rename refactoring of Consulo on the element at
 * a position, its usages and what goes along with it - getters, overriding methods, the file of a class. What it
 * changes reaches the client the way every change of the server does, so the answer itself carries no edits.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public class LspRenameHandler {
    private final LspDocumentManager myDocumentManager;

    public LspRenameHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<Optional<PrepareRenameResult>> prepare(TextDocumentPositionParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> commit(openDocument)))
                .then(ReadLock.<Boolean, Optional<PrepareRenameResult>>apply(
                    ready -> ready ? prepare(openDocument, params.position) : Optional.empty()
                ))
        ).thenApply(result -> {
            if (result.isEmpty()) {
                throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The element cannot be renamed");
            }
            return result;
        });
    }

    public CompletableFuture<WorkspaceEdit> rename(RenameParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null || params.newName.isBlank()) {
            return CompletableFuture.completedFuture(new WorkspaceEdit());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, WorkspaceEdit>apply(ignored -> rename(openDocument, params.position, params.newName)))
        );
    }

    @RequiredUIAccess
    private static Boolean commit(LspOpenDocument openDocument) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return Boolean.FALSE;
        }
        PsiDocumentManager.getInstance(openDocument.getProject()).commitDocument(editor.getDocument());
        return Boolean.TRUE;
    }

    @RequiredReadAction
    private static Optional<PrepareRenameResult> prepare(LspOpenDocument openDocument, Position position) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return Optional.empty();
        }

        Document document = editor.getDocument();
        int offset = LspPositions.toOffset(document, position);
        PsiElement target = findTarget(openDocument.getProject(), editor, offset);
        PsiFile psiFile = PsiDocumentManager.getInstance(openDocument.getProject()).getPsiFile(document);
        PsiElement leaf = psiFile == null ? null : findLeaf(psiFile, offset);
        if (target == null || leaf == null) {
            return Optional.empty();
        }

        TextRange textRange = leaf.getTextRange();
        PrepareRenameResult result = new PrepareRenameResult();
        Range range = new Range();
        range.start = LspPositions.toPosition(document, textRange.getStartOffset());
        range.end = LspPositions.toPosition(document, textRange.getEndOffset());
        result.range = range;
        String name = target instanceof PsiNamedElement namedElement ? namedElement.getName() : null;
        result.placeholder = name != null ? name : leaf.getText();
        return Optional.of(result);
    }

    @RequiredUIAccess
    private static WorkspaceEdit rename(LspOpenDocument openDocument, Position position, String newName) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return new WorkspaceEdit();
        }

        Project project = openDocument.getProject();
        Document document = editor.getDocument();
        PsiDocumentManager.getInstance(project).commitDocument(document);

        PsiElement target = findTarget(project, editor, LspPositions.toOffset(document, position));
        if (target == null) {
            throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The element cannot be renamed");
        }

        // as the in-place rename of the editor runs it: what else to rename - variables of the class, its tests - and the
        // conflicts are asked in dialogs, which the client shows as windows
        RenamePsiElementProcessor elementProcessor = RenamePsiElementProcessor.forElement(target);
        RenameProcessor processor = new RenameProcessor(
            project,
            target,
            newName.trim(),
            elementProcessor.isToSearchInComments(target),
            elementProcessor.isToSearchForTextOccurrences(target)
        );
        for (AutomaticRenamerFactory factory : project.getApplication().getExtensionList(AutomaticRenamerFactory.class)) {
            if (factory.getOptionName().isNotEmpty() && factory.isApplicable(target)) {
                processor.addRenamerFactory(factory);
            }
        }
        processor.setPreviewUsages(false);
        processor.run();
        return new WorkspaceEdit();
    }

    /**
     * The element to rename: the one declared or referred to at the offset, as its rename processor would have it -
     * the method it overrides, say.
     */
    @RequiredReadAction
    private static @Nullable PsiElement findTarget(Project project, Editor editor, int offset) {
        PsiElement element = TargetElementUtil.findTargetElement(editor, TargetElementUtil.getAllAccepted(), offset);
        if (element == null || !element.isValid()) {
            return null;
        }

        PsiElement substituted = RenamePsiElementProcessor.forElement(element).substituteElementToRename(element, editor);
        if (substituted == null || !substituted.isValid()) {
            return null;
        }

        boolean renameable = substituted instanceof PsiNamedElement
            || RenamePsiElementProcessor.forElement(substituted) != RenamePsiElementProcessor.DEFAULT;
        boolean writable = PsiManager.getInstance(project).isInProject(substituted) && substituted.isWritable();
        return renameable && writable ? substituted : null;
    }

    /**
     * The token the name is at, or the one it ends with - at the end of a word the position stands past it.
     */
    @RequiredReadAction
    private static @Nullable PsiElement findLeaf(PsiFile psiFile, int offset) {
        PsiElement leaf = psiFile.findElementAt(offset);
        if ((leaf == null || leaf.getText().isBlank()) && offset > 0) {
            return psiFile.findElementAt(offset - 1);
        }
        return leaf;
    }
}
