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
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.TargetElementUtilExtender;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNameIdentifierOwner;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.Location;
import consulo.lsp.server.impl.internal.protocol.ReferenceParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the references to the element at a position, searched in the whole project.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspReferencesHandler {
    private static final Set<String> FLAGS =
        Set.of(TargetElementUtilExtender.ELEMENT_NAME_ACCEPTED, TargetElementUtilExtender.REFERENCED_ELEMENT_ACCEPTED);

    private final LspDocumentManager myDocumentManager;

    public LspReferencesHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<Location>> handle(ReferenceParams params) {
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
                .then(ReadLock.<Boolean, List<Location>>apply(ready -> ready ? build(openDocument, params) : List.of()))
        );
    }

    @RequiredReadAction
    private static List<Location> build(LspOpenDocument openDocument, ReferenceParams params) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return List.of();
        }

        Project project = openDocument.getProject();
        Document document = editor.getDocument();
        int offset = LspPositions.toOffset(document, params.position);
        if (offset > document.getTextLength()) {
            return List.of();
        }

        PsiElement target = TargetElementUtil.findTargetElement(editor, FLAGS, offset);
        if (target == null) {
            return List.of();
        }

        List<Location> result = new ArrayList<>();
        if (params.context.includeDeclaration && target instanceof PsiNameIdentifierOwner owner) {
            PsiElement identifier = owner.getNameIdentifier();
            if (identifier != null) {
                add(result, identifier.getContainingFile(), identifier.getTextRange());
            }
        }

        // the search goes through the files of the project in parallel, which it only does under a progress
        Collection<PsiReference> references = ProgressManager.getInstance().runProcess(
            () -> ReferencesSearch.search(target, GlobalSearchScope.projectScope(project)).findAll(),
            new EmptyProgressIndicator()
        );

        for (PsiReference reference : references) {
            PsiElement element = reference.getElement();
            if (!element.isValid()) {
                continue;
            }

            add(result, element.getContainingFile(), reference.getRangeInElement().shiftRight(element.getTextRange().getStartOffset()));
        }

        result.sort(
            Comparator.<Location, String>comparing(location -> location.uri)
                .thenComparingInt(location -> location.range.start.line)
                .thenComparingInt(location -> location.range.start.character)
        );
        return result;
    }

    @RequiredReadAction
    private static void add(List<Location> result, @Nullable PsiFile file, TextRange range) {
        if (file == null) {
            return;
        }

        VirtualFile virtualFile = file.getVirtualFile();
        if (virtualFile == null || !virtualFile.isInLocalFileSystem()) {
            return;
        }

        Document document = FileDocumentManager.getInstance().getDocument(virtualFile);
        if (document == null || range.getEndOffset() > document.getTextLength()) {
            return;
        }

        Location location = new Location();
        location.uri = Path.of(virtualFile.getPath()).toUri().toString();
        location.range.start = LspPositions.toPosition(document, range.getStartOffset());
        location.range.end = LspPositions.toPosition(document, range.getEndOffset());
        result.add(location);
    }
}
