/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.language.editor.refactoring.action;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.localize.ApplicationLocalize;
import consulo.codeEditor.Editor;
import consulo.component.ProcessCanceledException;
import consulo.dataContext.DataContext;
import consulo.document.DocCommandGroupId;
import consulo.document.Document;
import consulo.language.Language;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.LangDataKeys;
import consulo.language.editor.completion.lookup.Lookup;
import consulo.language.editor.completion.lookup.LookupEx;
import consulo.language.editor.completion.lookup.LookupManager;
import consulo.language.editor.refactoring.ContextAwareActionHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.inplace.InplaceRefactoring;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.*;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.logging.Logger;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

public abstract class BaseRefactoringAction extends AnAction implements AnActionWithAsyncUpdate {
    private static final Logger LOG = Logger.getInstance(BaseRefactoringAction.class);

    private final Predicate<Language> myLanguageCondition = this::isAvailableForLanguage;

    protected BaseRefactoringAction() {
    }

    protected BaseRefactoringAction(LocalizeValue text, LocalizeValue description) {
        super(text, description);
    }

    protected abstract boolean isAvailableInEditorOnly();

    protected abstract boolean isEnabledOnElements(PsiElement[] elements);

    protected boolean isAvailableOnElementInEditorAndFile(
        PsiElement element,
        Editor editor,
        PsiFile file,
        DataContext context
    ) {
        return true;
    }

    public boolean hasAvailableHandler(DataContext dataContext) {
        RefactoringActionHandler handler = getHandler(dataContext);
        if (handler != null) {
            if (handler instanceof ContextAwareActionHandler contextAwareActionHandler) {
                Editor editor = dataContext.getData(Editor.KEY);
                PsiFile file = dataContext.getData(PsiFile.KEY);
                if (editor != null && file != null && !contextAwareActionHandler.isAvailableForQuickList(editor, file, dataContext)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    protected abstract @Nullable RefactoringActionHandler getHandler(DataContext dataContext);

    /**
     * The handler {@link #actionPerformed} runs. A refactoring which has to ask the user which handler they mean answers
     * once they did; a cancelled future cancels the action.
     */
    @RequiredUIAccess
    protected CompletableFuture<@Nullable RefactoringActionHandler> getHandlerAsync(DataContext dataContext) {
        try {
            return CompletableFuture.completedFuture(getHandler(dataContext));
        }
        catch (ProcessCanceledException e) {
            return CompletableFuture.failedFuture(new CancellationException());
        }
    }

    @Override
    @RequiredUIAccess
    public final void actionPerformed(AnActionEvent e) {
        DataContext dataContext = e.getDataContext();
        Project project = e.getRequiredData(Project.KEY);
        PsiDocumentManager.getInstance(project).commitAllDocuments();
        Editor editor = e.getData(Editor.KEY);
        PsiElement[] elements = getPsiElementArray(dataContext);

        CompletableFuture<@Nullable RefactoringActionHandler> handlerFuture = getHandlerAsync(dataContext);
        if (handlerFuture.isDone()) {
            if (!handlerFuture.isCompletedExceptionally()) {
                performWithHandler(project, editor, elements, dataContext, handlerFuture.join());
            }
            return;
        }

        handlerFuture.whenCompleteAsync((handler, error) -> {
            if (error == null) {
                try {
                    performWithHandler(project, editor, elements, dataContext, handler);
                }
                catch (ProcessCanceledException ignored) {
                }
                catch (Throwable t) {
                    LOG.error(t);
                }
            }
            else if (!(error instanceof CancellationException) && !(error.getCause() instanceof CancellationException)) {
                LOG.error(error);
            }
        }, UIAccess.current());
    }

    @RequiredUIAccess
    private void performWithHandler(
        Project project,
        @Nullable Editor editor,
        PsiElement[] elements,
        DataContext dataContext,
        @Nullable RefactoringActionHandler handler
    ) {
        if (handler == null) {
            CommonRefactoringUtil.showErrorHint(
                project,
                editor,
                RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.errorWrongCaretPositionSymbolToRefactor()),
                RefactoringLocalize.cannotPerformRefactoring(),
                null
            );
            return;
        }

        if (!InplaceRefactoring.canStartAnotherRefactoring(editor, project, handler, elements)) {
            InplaceRefactoring.unableToStartWarning(project, editor);
            return;
        }

        if (InplaceRefactoring.getActiveInplaceRenamer(editor) == null) {
            LookupEx lookup = LookupManager.getActiveLookup(editor);
            if (lookup != null) {
                assert editor != null;
                Document doc = editor.getDocument();
                DocCommandGroupId group = DocCommandGroupId.noneGroupId(doc);
                CommandProcessor.getInstance().newCommand()
                    .project(editor.getProject())
                    .document(doc)
                    .name(ApplicationLocalize.titleCodeCompletion())
                    .groupId(group)
                    .run(() -> lookup.finishLookup(Lookup.NORMAL_SELECT_CHAR));
            }
        }

        if (editor != null) {
            PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
            if (file == null) {
                return;
            }
            DaemonCodeAnalyzer.getInstance(project).autoImportReferenceAtCursor(editor, file);
            handler.invoke(project, editor, file, dataContext);
        }
        else {
            handler.invoke(project, elements, dataContext);
        }
    }

    protected boolean isEnabledOnDataContext(DataContext dataContext) {
        return false;
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(
            e,
            p -> p.setEnabledAndVisible(e.getData(Project.KEY) != null),
            p -> updateInRead(e)
        ).toCoroutine();
    }

    @RequiredReadAction
    protected void updateInRead(AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(true);
        DataContext dataContext = e.getDataContext();
        Project project = e.getData(Project.KEY);
        if (project == null || isHidden()) {
            hideAction(e);
            return;
        }

        Editor editor = e.getData(Editor.KEY);
        PsiFile file = e.getData(PsiFile.KEY);
        if (file != null) {
            if (file instanceof PsiCompiledElement || !isAvailableForFile(file)) {
                hideAction(e);
                return;
            }
        }

        if (editor == null) {
            if (isAvailableInEditorOnly()) {
                hideAction(e);
                return;
            }
            PsiElement[] elements = getPsiElementArray(dataContext);
            boolean isEnabled = isEnabledOnDataContext(dataContext) || elements.length != 0 && isEnabledOnElements(elements);
            if (!isEnabled) {
                disableAction(e);
            }
        }
        else {
            boolean availableForAnyLanguage = file != null && isAvailableForAnyLanguage(file);
            Predicate<Language> languageCondition = availableForAnyLanguage ? language -> true : myLanguageCondition;
            PsiElement element = e.getData(PsiElement.KEY);
            Language[] languages = e.getData(LangDataKeys.CONTEXT_LANGUAGES);
            if (element == null || !languageCondition.test(element.getLanguage())) {
                if (file == null) {
                    hideAction(e);
                    return;
                }
                element = getElementAtCaret(editor, file);
            }

            if (element == null || element instanceof SyntheticElement || languages == null) {
                hideAction(e);
                return;
            }

            boolean isVisible = ContainerUtil.find(languages, languageCondition) != null;
            if (isVisible) {
                boolean isEnabled = isAvailableOnElementInEditorAndFile(element, editor, file, dataContext);
                if (!isEnabled) {
                    disableAction(e);
                }
            }
            else {
                hideAction(e);
            }
        }
    }

    private static void hideAction(AnActionEvent e) {
        e.getPresentation().setVisible(false);
        disableAction(e);
    }

    protected boolean isHidden() {
        return false;
    }

    @RequiredReadAction
    public static PsiElement getElementAtCaret(Editor editor, PsiFile file) {
        int offset = fixCaretOffset(editor);
        PsiElement element = file.findElementAt(offset);
        if (element == null && offset == file.getTextLength()) {
            element = file.findElementAt(offset - 1);
        }

        if (element instanceof PsiWhiteSpace) {
            element = file.findElementAt(element.getTextRange().getStartOffset() - 1);
        }
        return element;
    }

    private static int fixCaretOffset(Editor editor) {
        int caret = editor.getCaretModel().getOffset();
        if (editor.getSelectionModel().hasSelection() && caret == editor.getSelectionModel().getSelectionEnd()) {
            return Math.max(editor.getSelectionModel().getSelectionStart(), editor.getSelectionModel().getSelectionEnd() - 1);
        }

        return caret;
    }

    private static void disableAction(AnActionEvent e) {
        e.getPresentation().setEnabled(false);
    }

    protected boolean isAvailableForLanguage(Language language) {
        return true;
    }

    /**
     * Whether a language-agnostic refactoring support, registered for {@link Language#ANY} (e.g. an LSP server), is available in the file.
     * Such support cannot be decided by language, so it is checked per file and shows the action in the editor only.
     */
    @RequiredReadAction
    protected boolean isAvailableForAnyLanguage(PsiFile file) {
        return false;
    }

    protected boolean isAvailableForFile(PsiFile file) {
        return true;
    }

    public static PsiElement[] getPsiElementArray(DataContext dataContext) {
        PsiElement[] psiElements = dataContext.getData(PsiElement.KEY_OF_ARRAY);
        if (psiElements == null || psiElements.length == 0) {
            PsiElement element = dataContext.getData(PsiElement.KEY);
            if (element != null) {
                psiElements = new PsiElement[]{element};
            }
        }

        if (psiElements == null) {
            return PsiElement.EMPTY_ARRAY;
        }

        List<PsiElement> filtered = null;
        for (PsiElement element : psiElements) {
            if (element instanceof SyntheticElement) {
                if (filtered == null) {
                    filtered = new ArrayList<>(Arrays.asList(element));
                }
                filtered.remove(element);
            }
        }
        return filtered == null ? psiElements : PsiUtilCore.toPsiElementArray(filtered);
    }
}
