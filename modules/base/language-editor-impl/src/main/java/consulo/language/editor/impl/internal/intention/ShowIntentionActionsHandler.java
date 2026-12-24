// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.language.editor.impl.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.application.progress.ProgressManager;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.toolbar.floating.CodeFloatingToolbar;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.language.editor.impl.internal.daemon.DaemonCodeAnalyzerImpl;
import consulo.language.editor.impl.internal.daemon.ShowIntentionsPass;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.action.CodeInsightActionHandler;
import consulo.language.editor.completion.lookup.LookupEx;
import consulo.language.editor.completion.lookup.LookupManager;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.inject.InjectedEditorManager;
import consulo.language.editor.inspection.SuppressIntentionActionFromFix;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.IntentionActionDelegate;
import consulo.language.editor.intention.PsiElementBaseIntentionAction;
import consulo.language.editor.impl.internal.intention.IntentionActionInvoker;
import consulo.language.editor.impl.internal.intention.preview.PreviewHandler;
import consulo.language.editor.internal.intention.CachedIntentions;
import consulo.language.editor.internal.intention.IntentionActionWithTextCaching;
import consulo.language.editor.internal.intention.IntentionsInfo;
import consulo.language.editor.internal.intention.IntentionsUI;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateState;
import consulo.language.editor.ui.internal.HintManagerEx;
import consulo.language.impl.internal.psi.stub.StubTextInconsistencyException;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import consulo.undoRedo.CommandProcessor;
import consulo.component.ProcessCanceledException;
import consulo.util.lang.Pair;
import consulo.util.lang.ThreeState;
import org.jspecify.annotations.Nullable;

import java.util.function.BiPredicate;

/**
 * @author mike
 */
public class ShowIntentionActionsHandler implements CodeInsightActionHandler {
    /**
     * Computes the intentions and quick fixes to show at the caret in a background thread under a cancellable modal progress,
     * then adds the actions of the providers which must be queried in EDT.
     *
     * @throws ProcessCanceledException when the user canceled the progress
     */
    @RequiredUIAccess
    public static CachedIntentions calcCachedIntentions(Project project, Editor editor, PsiFile file) {
        UIAccess.assertIsUIThread();
        if (project.getApplication().isWriteAccessAllowed()) {
            throw new IllegalStateException("must not wait for intentions inside write action");
        }
        DumbService dumbService = DumbService.getInstance(project);
        boolean alternativeResolve = dumbService.isAlternativeResolveEnabled();
        // collected intentions hold the caret offset and PSI, so a write must restart the collection too
        CachedIntentions cachedIntentions = ProgressManager.getInstance().runProcessWithProgressSynchronously(
            () -> ReadAction.nonBlocking(() -> {
                    if (alternativeResolve) {
                        return dumbService.computeWithAlternativeResolveEnabled(
                            () -> CachedIntentions.createAndUpdateActions(project, file, editor, ShowIntentionsPass.getActionsToShow(editor, file))
                        );
                    }
                    return CachedIntentions.createAndUpdateActions(project, file, editor, ShowIntentionsPass.getActionsToShow(editor, file));
                })
                .expireWith(project)
                .executeSynchronously(),
            CodeInsightLocalize.progressTitleSearchingForContextActions(),
            true,
            project
        );

        IntentionsInfo syncInfo = new IntentionsInfo();
        ShowIntentionsPass.getActionsToShowSync(editor, file, syncInfo, -1);
        cachedIntentions.addActions(syncInfo);
        return cachedIntentions;
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file) {
        invoke(project, editor, file, false);
    }

    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file, boolean showFeedbackOnEmptyMenu) {
        PsiDocumentManager.getInstance(project).commitAllDocuments();
        if (editor instanceof EditorWindow editorWindow) {
            editor = editorWindow.getDelegate();
            file = InjectedLanguageManager.getInstance(file.getProject()).getTopLevelFile(file);
        }

        LookupEx lookup = LookupManager.getActiveLookup(editor);
        if (lookup != null) {
            lookup.showElementActions(null);
            return;
        }

        DaemonCodeAnalyzerImpl codeAnalyzer = (DaemonCodeAnalyzerImpl) DaemonCodeAnalyzer.getInstance(project);
        letAutoImportComplete(editor, file, codeAnalyzer);

        IntentionsUI.getInstance(project).hide();

        if (((HintManagerEx) HintManager.getInstance()).performCurrentQuestionAction()) {
            return;
        }

        //intentions check isWritable before modification: if (!file.isWritable()) return;

        TemplateState state = TemplateManager.getInstance(project).getTemplateState(editor);
        if (state != null && !state.isFinished()) {
            return;
        }

        editor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        showIntentionHint(project, editor, file, showFeedbackOnEmptyMenu);
    }

    @RequiredUIAccess
    protected void showIntentionHint(
        Project project,
        Editor editor,
        PsiFile file,
        boolean showFeedbackOnEmptyMenu
    ) {
        CachedIntentions cachedIntentions;
        try {
            cachedIntentions = calcCachedIntentions(project, editor, file);
        }
        catch (ProcessCanceledException e) {
            return;
        }

        if (cachedIntentions.getAllActions().isEmpty()) {
            showEmptyMenuFeedback(editor, showFeedbackOnEmptyMenu);
        }
        else {
            editor.getScrollingModel().runActionOnScrollingFinished(() -> {
                CodeFloatingToolbar toolbar = CodeFloatingToolbar.getToolbar(editor);
                if (toolbar != null && editor.getSelectionModel().hasSelection()) {
                    showPopupFromToolbar(project, editor, file, cachedIntentions, toolbar);
                }
                else {
                    IntentionsUI.getInstance(project).showPopup(file, editor, cachedIntentions);
                }
            });
        }
    }

    @RequiredUIAccess
    private static void showEmptyMenuFeedback(Editor editor, boolean showFeedbackOnEmptyMenu) {
        if (showFeedbackOnEmptyMenu) {
            HintManager.getInstance().showInformationHint(editor, "No context actions available at this location");
        }
    }

    @RequiredUIAccess
    private static void showPopupFromToolbar(
        Project project,
        Editor editor,
        PsiFile file,
        CachedIntentions cachedIntentions,
        CodeFloatingToolbar toolbar
    ) {
        UIAccess uiAccess = UIAccess.current();
        toolbar.showAsync().whenCompleteAsync((shown, error) -> {
            if (editor.isDisposed()) {
                return;
            }

            AnAction showIntentions = ActionManager.getInstance().getAction(IdeActions.ACTION_SHOW_INTENTION_ACTIONS);
            if (Boolean.TRUE.equals(shown) && showIntentions != null) {
                IntentionListStep step = new IntentionListStep(null, editor, file, project, cachedIntentions);
                ListPopup popup = JBPopupFactory.getInstance().createListPopup(project, step);
                PreviewHandler<IntentionActionWithTextCaching> previewHandler = step.createPreviewHandler(popup);
                if (toolbar.showPopupUnderneath(showIntentions, popup)) {
                    previewHandler.showInitially();
                    return;
                }
                popup.cancel();
            }

            IntentionsUI.getInstance(project).showPopup(file, editor, cachedIntentions);
        }, uiAccess);
    }

    @RequiredUIAccess
    private static void letAutoImportComplete(Editor editor, PsiFile file, DaemonCodeAnalyzerImpl codeAnalyzer) {
        CommandProcessor.getInstance().runUndoTransparentAction(() -> codeAnalyzer.autoImportReferenceAtCursor(editor, file));
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @RequiredReadAction
    public static boolean availableFor(PsiFile psiFile, Editor editor, IntentionAction action) {
        return IntentionActionInvoker.availableFor(psiFile, editor, action);
    }

    public static @Nullable Pair<PsiFile, Editor> chooseBetweenHostAndInjected(
        PsiFile hostFile,
        Editor hostEditor,
        @Nullable PsiFile injectedFile,
        BiPredicate<? super PsiFile, ? super Editor> predicate
    ) {
        return IntentionActionInvoker.chooseBetweenHostAndInjected(hostFile, hostEditor, injectedFile, predicate);
    }

    public static @Nullable Pair<PsiFile, Editor> chooseFileForAction(
        PsiFile hostFile,
        @Nullable Editor hostEditor,
        IntentionAction action
    ) {
        return IntentionActionInvoker.chooseFileForAction(hostFile, hostEditor, action);
    }

    @RequiredUIAccess
    public static boolean chooseActionAndInvoke(
        PsiFile hostFile,
        Editor hostEditor,
        IntentionAction action,
        String text
    ) {
        return IntentionActionInvoker.chooseActionAndInvoke(hostFile, hostEditor, action, text);
    }

    @RequiredUIAccess
    static boolean chooseActionAndInvoke(
        PsiFile hostFile,
        @Nullable Editor hostEditor,
        IntentionAction action,
        String text,
        Project project
    ) {
        return IntentionActionInvoker.chooseActionAndInvoke(hostFile, hostEditor, action, text, project);
    }
}
