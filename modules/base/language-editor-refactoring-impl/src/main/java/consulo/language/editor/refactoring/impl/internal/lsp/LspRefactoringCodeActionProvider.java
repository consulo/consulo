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
package consulo.language.editor.refactoring.impl.internal.lsp;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.ReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.language.Language;
import consulo.language.editor.LangDataKeys;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.refactoring.RefactoringSupportProvider;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureHandler;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.logging.Logger;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspCodeAction;
import consulo.lsp.server.LspCodeActionProvider;
import consulo.lsp.server.LspDocument;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;
import consulo.ui.ex.internal.ActionUpdateInvoker;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The refactorings of Consulo as code actions: the actions which their own update finds available at the caret and the
 * selection, under the code action kinds which put them in the Refactor and Source Action menus of the client.
 * Performing one runs the action itself.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
@ExtensionImpl
public class LspRefactoringCodeActionProvider implements LspCodeActionProvider {
    private static final Logger LOG = Logger.getInstance(LspRefactoringCodeActionProvider.class);

    private static final String PLACE = "LspCodeActions";

    private static final String CHANGE_SIGNATURE = "ChangeSignature";

    // the actions offered, by their id, and the kinds of the protocol they go under: only those which need no Swing - a
    // unified dialog the client shows in a window, an in-place name the client renames
    private static final Map<String, String> ACTIONS = new LinkedHashMap<>();

    static {
        // the client shows those of one kind in this order
        ACTIONS.put("IntroduceVariable", "refactor.extract.variable");
        ACTIONS.put("Inline", "refactor.inline");
        ACTIONS.put("RenameElement", "refactor.rewrite.rename");
        ACTIONS.put(CHANGE_SIGNATURE, "refactor.rewrite.changeSignature");
        ACTIONS.put("SafeDelete", "refactor.rewrite.safeDelete");
        ACTIONS.put("OptimizeImports", "source.organizeImports");
    }

    /**
     * @param hasSignature whether the caret is at something whose signature can be changed
     */
    private record Target(DataContext dataContext, boolean hasSignature) {
    }

    private final ActionManager myActionManager;

    @Inject
    public LspRefactoringCodeActionProvider(ActionManager actionManager) {
        myActionManager = actionManager;
    }

    @Override
    public String getId() {
        return "refactorings";
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<List<LspCodeAction>> collect(LspDocument document, Editor editor) {
        Project project = document.getProject();
        return LspActions.run(
            project,
            Coroutine.first(ReadLock.<Object, @Nullable Target>apply(ignored -> {
                DataContext dataContext = dataContext(project, editor, document.getFile());
                return dataContext == null ? null : new Target(dataContext, hasSignature(dataContext, editor));
            }))
        ).thenCompose(target -> target == null ? CompletableFuture.completedFuture(List.of()) : available(target));
    }

    @Override
    @RequiredUIAccess
    public int perform(LspDocument document, Editor editor, String key) {
        Project project = document.getProject();
        AnAction action = myActionManager.getAction(key);
        DataContext dataContext = ReadAction.compute(() -> dataContext(project, editor, document.getFile()));
        if (action == null || dataContext == null) {
            return -1;
        }
        // a name the refactoring lets the user type in place goes to the client by itself, as any in-place refactoring
        action.actionPerformed(AnActionEvent.createFromAnAction(action, null, PLACE, dataContext));
        return -1;
    }

    /**
     * Runs the update of every offered action and keeps those it leaves enabled and visible.
     */
    private CompletableFuture<List<LspCodeAction>> available(Target target) {
        Map<AnAction, String> candidates = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : ACTIONS.entrySet()) {
            if (CHANGE_SIGNATURE.equals(entry.getKey()) && !target.hasSignature()) {
                continue;
            }
            AnAction action = myActionManager.getAction(entry.getKey());
            if (action != null) {
                candidates.put(action, entry.getValue());
            }
        }

        List<CompletableFuture<@Nullable LspCodeAction>> updates = new ArrayList<>();
        for (Map.Entry<AnAction, String> candidate : candidates.entrySet()) {
            updates.add(update(candidate.getKey(), candidate.getValue(), target.dataContext()));
        }
        return CompletableFuture.allOf(updates.toArray(CompletableFuture[]::new)).thenApply(ignored -> {
            List<LspCodeAction> result = new ArrayList<>();
            for (CompletableFuture<@Nullable LspCodeAction> update : updates) {
                LspCodeAction action = update.join();
                if (action != null) {
                    result.add(action);
                }
            }
            return result;
        });
    }

    private CompletableFuture<@Nullable LspCodeAction> update(AnAction action, String kind, DataContext dataContext) {
        String id = myActionManager.getId(action);
        if (id == null) {
            return CompletableFuture.completedFuture(null);
        }

        AnActionEvent event = AnActionEvent.createFromAnAction(action, null, PLACE, dataContext);
        return ActionUpdateInvoker.updateAsync(action, event).handle((ignored, error) -> {
            if (error != null) {
                LOG.warn("The update of " + id + " failed", error);
                return null;
            }
            Presentation presentation = event.getPresentation();
            String text = presentation.getTextValue().map(Presentation.NO_MNEMONIC).get();
            if (!presentation.isEnabledAndVisible() || text.isEmpty()) {
                return null;
            }
            return new LspCodeAction(id, text, kind);
        });
    }

    /**
     * The action itself is enabled anywhere in a file of a language with a handler and tells by a hint that there is
     * nothing to change, which would offer it at every caret of the client.
     */
    @RequiredReadAction
    private static boolean hasSignature(DataContext dataContext, Editor editor) {
        PsiFile file = dataContext.getData(PsiFile.KEY);
        if (file == null) {
            return false;
        }
        Language language = PsiUtilCore.getLanguageAtOffset(file, editor.getCaretModel().getOffset());
        ChangeSignatureHandler handler = RefactoringSupportProvider.forLanguage(language).getChangeSignatureHandler();
        return handler != null && handler.findTargetMember(file, editor) != null;
    }

    /**
     * What the editor would give the actions: the project, the editor, the file, the element and the languages at the
     * caret.
     */
    @RequiredReadAction
    private static @Nullable DataContext dataContext(Project project, Editor editor, VirtualFile file) {
        PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        if (psiFile == null) {
            return null;
        }

        Set<Language> languages = new LinkedHashSet<>();
        languages.add(PsiUtilCore.getLanguageAtOffset(psiFile, editor.getCaretModel().getOffset()));
        languages.add(psiFile.getViewProvider().getBaseLanguage());

        // the element the caret is at or refers to, as the data of an editor names it
        PsiElement target = TargetElementUtil.findTargetElement(editor, TargetElementUtil.getAllAccepted(), editor.getCaretModel().getOffset());

        return DataContext.builder()
            .add(Project.KEY, project)
            .add(Editor.KEY, editor)
            .add(PsiFile.KEY, psiFile)
            .add(PsiElement.KEY, target)
            .add(VirtualFile.KEY, file)
            .add(LangDataKeys.CONTEXT_LANGUAGES, languages.toArray(Language[]::new))
            .build();
    }
}
