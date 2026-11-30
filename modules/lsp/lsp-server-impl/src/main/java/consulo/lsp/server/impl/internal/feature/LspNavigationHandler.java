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
import consulo.application.Application;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.TargetElementUtilExtender;
import consulo.language.editor.action.TypeDeclarationProvider;
import consulo.language.editor.navigation.GotoDeclarationHandler;
import consulo.language.psi.PsiCompiledFile;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.DefinitionsScopedSearch;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.Location;
import consulo.lsp.server.impl.internal.protocol.TextDocumentPositionParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Answers where the element at a position is declared, where the type of it is declared, and what implements it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspNavigationHandler {
    private static final Set<String> REFERENCED =
        Set.of(TargetElementUtilExtender.REFERENCED_ELEMENT_ACCEPTED, TargetElementUtilExtender.LOOKUP_ITEM_ACCEPTED);

    private final Application myApplication;
    private final LspDocumentManager myDocumentManager;

    public LspNavigationHandler(Application application, LspDocumentManager documentManager) {
        myApplication = application;
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<Location>> handle(TextDocumentPositionParams params, LspNavigationKind kind) {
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
                .then(ReadLock.<Boolean, List<Location>>apply(ready -> ready ? build(openDocument, params, kind) : List.of()))
        );
    }

    @RequiredReadAction
    private List<Location> build(LspOpenDocument openDocument, TextDocumentPositionParams params, LspNavigationKind kind) {
        Editor editor = openDocument.getEditor();
        if (editor == null || editor.isDisposed()) {
            return List.of();
        }

        Project project = openDocument.getProject();
        Document document = editor.getDocument();
        PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(document);
        int offset = LspPositions.toOffset(document, params.position);
        if (psiFile == null || offset > document.getTextLength()) {
            return List.of();
        }

        Collection<PsiElement> targets = switch (kind) {
            case DEFINITION -> findDeclarations(editor, psiFile, offset);
            case TYPE_DEFINITION -> findTypeDeclarations(editor, offset);
            case IMPLEMENTATION -> findImplementations(project, editor, offset);
        };

        if (targets.isEmpty() && kind == LspNavigationKind.DEFINITION && psiFile instanceof PsiCompiledFile compiledFile) {
            // a compiled file has no references of its own, the text read back from it has
            PsiReference reference = compiledFile.getDecompiledPsiFile().findReferenceAt(offset);
            if (reference != null) {
                targets = TargetElementUtil.getTargetCandidates(reference);
            }
        }

        Set<String> seen = new LinkedHashSet<>();
        List<Location> result = new ArrayList<>();
        for (PsiElement target : targets) {
            if (!target.isValid()) {
                continue;
            }

            Location location = LspLocations.toLocation(target);
            if (location != null && seen.add(location.uri + ":" + location.range.start.line + ":" + location.range.start.character)) {
                result.add(location);
            }
        }
        return result;
    }

    @RequiredReadAction
    private Collection<PsiElement> findDeclarations(Editor editor, PsiFile psiFile, int offset) {
        Document document = editor.getDocument();
        PsiElement leaf = psiFile.findElementAt(TargetElementUtil.adjustOffset(psiFile, document, offset));
        if (leaf != null) {
            List<PsiElement> fromHandlers = new ArrayList<>();
            myApplication.getExtensionPoint(GotoDeclarationHandler.class).forEach(handler -> {
                @Nullable PsiElement[] found = handler.getGotoDeclarationTargets(leaf, offset, editor);
                if (found != null) {
                    for (PsiElement element : found) {
                        if (element != null) {
                            fromHandlers.add(element);
                        }
                    }
                }
            });

            if (!fromHandlers.isEmpty()) {
                return fromHandlers;
            }
        }

        PsiReference reference = TargetElementUtil.findReference(editor, offset);
        if (reference != null) {
            Collection<PsiElement> candidates = TargetElementUtil.getTargetCandidates(reference);
            if (!candidates.isEmpty()) {
                return candidates;
            }
        }

        // on a declaration the answer is the declaration itself, which a client takes as "nowhere else to go"
        PsiElement target = TargetElementUtil.findTargetElement(editor, reference != null ? REFERENCED : TargetElementUtil.getAllAccepted(), offset);
        return target == null ? List.of() : List.of(target);
    }

    @RequiredReadAction
    private Collection<PsiElement> findTypeDeclarations(Editor editor, int offset) {
        PsiElement target = TargetElementUtil.findTargetElement(editor, TargetElementUtil.getAllAccepted(), offset);
        if (target == null) {
            return List.of();
        }

        List<PsiElement> result = new ArrayList<>();
        myApplication.getExtensionPoint(TypeDeclarationProvider.class).forEach(provider -> {
            if (!result.isEmpty()) {
                return;
            }

            @Nullable PsiElement[] found = provider.getSymbolTypeDeclarations(target, editor, offset);
            if (found != null) {
                for (PsiElement element : found) {
                    if (element != null) {
                        result.add(element);
                    }
                }
            }
        });
        return result;
    }

    @RequiredReadAction
    private static Collection<PsiElement> findImplementations(Project project, Editor editor, int offset) {
        PsiElement target = TargetElementUtil.findTargetElement(editor, TargetElementUtil.getAllAccepted(), offset);
        if (target == null) {
            return List.of();
        }

        // the search goes through the files of the project in parallel, which it only does under a progress
        return ProgressManager.getInstance().runProcess(
            () -> DefinitionsScopedSearch.search(target, GlobalSearchScope.projectScope(project)).findAll(),
            new EmptyProgressIndicator()
        );
    }
}
