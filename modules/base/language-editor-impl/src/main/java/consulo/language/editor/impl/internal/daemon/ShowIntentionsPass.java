// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.language.editor.impl.internal.daemon;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.application.progress.ProgressManager;
import consulo.application.util.function.CommonProcessors;
import consulo.codeEditor.Editor;
import consulo.component.ProcessCanceledException;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.Segment;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.highlight.TextEditorHighlightingPass;
import consulo.language.editor.impl.internal.daemon.DaemonCodeAnalyzerImpl;
import consulo.language.editor.impl.internal.intention.EnableDisableIntentionAction;
import consulo.language.editor.impl.internal.intention.IntentionActionOptionProvider;
import consulo.language.editor.impl.internal.intention.ShowIntentionActionsHandler;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewUnsupportedOperationException;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.impl.internal.template.TemplateManagerImpl;
import consulo.language.editor.impl.internal.template.TemplateStateImpl;
import consulo.language.editor.inject.InjectedEditorManager;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.intention.IntentionManager;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.internal.intention.*;
import consulo.language.editor.internal.intention.IntentionItem;
import consulo.language.editor.internal.intention.IntentionToolItem;
import consulo.language.editor.internal.intention.SyncIntentionMenuContributor;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.HasFocus;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.ControlFlowException;
import consulo.util.lang.Pair;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public class ShowIntentionsPass extends TextEditorHighlightingPass {
    private static final Logger LOG = Logger.getInstance(ShowIntentionsPass.class);

    private final Editor myEditor;

    private final PsiFile myFile;
    private final int myPassIdToShowIntentionsFor;
    private final IntentionsInfo myIntentionsInfo = new IntentionsInfo();
    private final boolean myQueryIntentionActions;
    private volatile CachedIntentions myCachedIntentions;
    private volatile boolean myActionsChanged;

    /**
     * @param queryIntentionActions true if {@link IntentionManager} must be asked for all enabled {@link IntentionTool}
     *                              and {@link IntentionTool#buildFixes} must be called on each
     *                              Usually, this expensive process should be executed only once per highlighting session
     */
    ShowIntentionsPass(PsiFile psiFile, Editor editor, boolean queryIntentionActions) {
        super(psiFile.getProject(), editor.getDocument(), false);
        myQueryIntentionActions = queryIntentionActions;
        myPassIdToShowIntentionsFor = -1;
        myEditor = editor;
        myFile = psiFile;
    }

    @RequiredReadAction
    public static List<IntentionActionDescriptor> getAvailableFixes(
        Editor editor,
        PsiFile file,
        int passId,
        int offset
    ) {
        Project project = file.getProject();

        List<HighlightInfo> infos = new ArrayList<>();
        DaemonCodeAnalyzerImpl.processHighlightsNearOffset(
            editor.getDocument(),
            project,
            HighlightSeverity.INFORMATION,
            offset,
            true,
            new CommonProcessors.CollectProcessor<>(infos)
        );
        List<IntentionActionDescriptor> result = new ArrayList<>();
        infos.forEach(info -> addAvailableFixesForGroups(info, editor, file, result, passId, offset));
        return result;
    }

    @RequiredReadAction
    public static boolean markActionInvoked(Project project, Editor editor, IntentionItem item) {
        int offset = editor.getExpectedCaretOffset();

        List<HighlightInfo> infos = new ArrayList<>();
        DaemonCodeAnalyzerImpl.processHighlightsNearOffset(
            editor.getDocument(),
            project,
            HighlightSeverity.INFORMATION,
            offset,
            true,
            new CommonProcessors.CollectProcessor<>(infos)
        );
        boolean removed = false;
        for (HighlightInfo info : infos) {
            List<Pair<IntentionActionDescriptor, RangeMarker>> list = ((HighlightInfoImpl) info).myQuickFixActionMarkers;
            if (list != null) {
                for (Pair<IntentionActionDescriptor, RangeMarker> pair : list) {
                    IntentionActionDescriptor actionInGroup = pair.first;
                    if (actionInGroup.getItem() == item) {
                        // no CME because the list is concurrent
                        removed |= list.remove(pair);
                    }
                }
            }
        }
        return removed;
    }

    private static void addAvailableFixesForGroups(
        HighlightInfo i,
        Editor editor,
        PsiFile file,
        List<? super IntentionActionDescriptor> outList,
        int group,
        int offset
    ) {
        HighlightInfoImpl info = (HighlightInfoImpl) i;
        if (info.myQuickFixActionMarkers == null) {
            return;
        }
        if (group != -1 && group != info.getGroup()) {
            return;
        }
        boolean fixRangeIsNotEmpty = !info.getFixTextRange().isEmpty();
        Editor injectedEditor = null;
        PsiFile injectedFile = null;
        for (Pair<IntentionActionDescriptor, RangeMarker> pair : info.myQuickFixActionMarkers) {
            IntentionActionDescriptor actionInGroup = pair.first;
            RangeMarker range = pair.second;
            if (!range.isValid() || fixRangeIsNotEmpty && isEmpty(range)) {
                continue;
            }

            if (DumbService.isDumb(file.getProject()) && !actionInGroup.getItem().isDumbAware()) {
                continue;
            }

            int start = range.getStartOffset();
            int end = range.getEndOffset();
            Project project = file.getProject();
            if (start > offset || offset > end) {
                continue;
            }
            Editor editorToUse;
            PsiFile fileToUse;
            if (info.isFromInjection()) {
                if (injectedEditor == null) {
                    injectedFile = InjectedLanguageManager.getInstance(project).findInjectedPsiNoCommit(file, offset);
                    injectedEditor = InjectedEditorManager.getInstance(project).getInjectedEditorForInjectedFile(editor, injectedFile);
                }
                editorToUse = injectedFile == null ? editor : injectedEditor;
                fileToUse = injectedFile == null ? file : injectedFile;
            }
            else {
                editorToUse = editor;
                fileToUse = file;
            }
            if (actionInGroup.getItem().isAvailable(project, editorToUse, fileToUse)) {
                outList.add(actionInGroup);
            }
        }
    }

    private static boolean isEmpty(Segment segment) {
        return segment.getEndOffset() <= segment.getStartOffset();
    }

    @Override
    @RequiredReadAction
    public void doCollectInformation(ProgressIndicator progress) {
        if (!myProject.getApplication().isHeadlessEnvironment() && !HasFocus.hasFocus(myEditor.getContentUIComponent())) {
            return;
        }
        TemplateStateImpl state = TemplateManagerImpl.getTemplateStateImpl(myEditor);
        if (state != null && !state.isFinished()) {
            return;
        }
        getActionsToShow(myEditor, myFile, myIntentionsInfo, myPassIdToShowIntentionsFor, myQueryIntentionActions);
        myCachedIntentions = IntentionsUI.getInstance(myProject).getCachedIntentions(myEditor, myFile);
        myActionsChanged = myCachedIntentions.wrapAndUpdateActions(myIntentionsInfo, false);
    }

    @Override
    @RequiredUIAccess
    public void doApplyInformationToEditor() {
        UIAccess.assertIsUIThread();

        CachedIntentions cachedIntentions = myCachedIntentions;
        boolean actionsChanged = myActionsChanged;
        TemplateStateImpl state = TemplateManagerImpl.getTemplateStateImpl(myEditor);
        if ((state == null || state.isFinished()) && cachedIntentions != null) {
            IntentionsInfo syncInfo = new IntentionsInfo();
            getActionsToShowSync(myEditor, myFile, syncInfo, myPassIdToShowIntentionsFor);
            actionsChanged |= cachedIntentions.addActions(syncInfo);

            IntentionsUI.getInstance(myProject).update(cachedIntentions, actionsChanged);
        }
    }

    /**
     * Returns the list of actions to show in the Alt-Enter popup at the caret offset in the given editor.
     */
    @RequiredReadAction
    public static IntentionsInfo getActionsToShow(Editor hostEditor, PsiFile hostFile) {
        IntentionsInfo result = new IntentionsInfo();
        getActionsToShow(hostEditor, hostFile, result, -1);
        return result;
    }

    /**
     * Collects intention actions from providers intended to be invoked in EDT.
     */
    @RequiredUIAccess
    public static void getActionsToShowSync(
        Editor hostEditor,
        PsiFile hostFile,
        IntentionsInfo intentions,
        int passIdToShowIntentionsFor
    ) {
        UIAccess.assertIsUIThread();
        int offset = hostEditor.getCaretModel().getOffset();
        hostFile.getProject().getApplication().getExtensionPoint(SyncIntentionMenuContributor.class)
            .forEachExtensionSafe(contributor ->
                contributor.collectActions(hostEditor, hostFile, intentions, passIdToShowIntentionsFor, offset));
        intentions.filterActions(hostFile);
    }

    /**
     * Collects intention actions from providers intended to be invoked in a background thread.
     */
    @RequiredReadAction
    public static void getActionsToShow(
        Editor hostEditor,
        PsiFile hostFile,
        IntentionsInfo intentions,
        int passIdToShowIntentionsFor
    ) {
        getActionsToShow(hostEditor, hostFile, intentions, passIdToShowIntentionsFor, true);
    }

    @RequiredReadAction
    private static void getActionsToShow(
        Editor hostEditor,
        PsiFile hostFile,
        IntentionsInfo intentions,
        int passIdToShowIntentionsFor,
        boolean queryIntentionActions
    ) {
        int offset = hostEditor.getCaretModel().getOffset();
        PsiElement psiElement = hostFile.findElementAt(offset);
        if (psiElement != null) {
            PsiUtilCore.ensureValid(psiElement);
        }

        intentions.setOffset(offset);
        Project project = hostFile.getProject();

        List<IntentionActionDescriptor> fixes =
            getAvailableFixes(hostEditor, hostFile, passIdToShowIntentionsFor, offset);
        DaemonCodeAnalyzer codeAnalyzer = DaemonCodeAnalyzer.getInstance(project);
        Document hostDocument = hostEditor.getDocument();
        HighlightInfoImpl infoAtCursor = ((DaemonCodeAnalyzerImpl) codeAnalyzer).findHighlightByOffset(hostDocument, offset, true);
        if (infoAtCursor == null) {
            intentions.errorFixesToShow.addAll(fixes);
        }
        else {
            fillIntentionsInfoForHighlightInfo(infoAtCursor, intentions, fixes);
        }

        if (queryIntentionActions) {
            ProgressIndicator indicator = ProgressIndicatorProvider.getGlobalProgressIndicator();
            PsiFile injectedFile = InjectedLanguageManager.getInstance(project).findInjectedPsiNoCommit(hostFile, offset);
            for (IntentionTool tool : IntentionManager.getInstance().getAvailableIntentionTools()) {
                ProgressManager.checkCanceled();
                if (indicator != null) {
                    indicator.setText(tool.getName());
                }
                List<IntentionToolItem> items = collectToolItems(tool, hostFile, hostEditor, injectedFile);
                if (items.isEmpty()) {
                    continue;
                }
                List<LocalQuickFix> options = new ArrayList<>();
                options.add(new EnableDisableIntentionAction(tool));
                project.getApplication().getExtensionPoint(IntentionActionOptionProvider.class)
                    .forEachExtensionSafe(provider -> provider.collectOptions(tool, options));
                for (IntentionToolItem item : items) {
                    IntentionActionDescriptor descriptor = new IntentionActionDescriptor(item, options, LocalizeValue.empty());
                    if (!fixes.contains(descriptor)) {
                        intentions.intentionsToShow.add(descriptor);
                    }
                }
            }

            if (indicator != null) {
                indicator.setText(CodeInsightLocalize.progressTextSearchingForAdditionalIntentionActionsQuickFixes());
            }
            for (IntentionMenuContributor extension : project.getApplication().getExtensionList(IntentionMenuContributor.class)) {
                ProgressManager.checkCanceled();
                try {
                    extension.collectActions(hostEditor, hostFile, intentions, passIdToShowIntentionsFor, offset);
                }
                catch (IntentionPreviewUnsupportedOperationException e) {
                    //can collect action on a mock memory editor and produce exceptions - ignore
                }
                catch (IndexNotReadyException ignored) {
                }
                catch (Throwable e) {
                    if (e instanceof ControlFlowException) {
                        throw e;
                    }
                    LOG.error(e);
                }
            }
        }

        intentions.filterActions(hostFile);
    }

    @RequiredReadAction
    private static List<IntentionToolItem> collectToolItems(
        IntentionTool tool,
        PsiFile hostFile,
        Editor hostEditor,
        @Nullable PsiFile injectedFile
    ) {
        List<IntentionToolItem> result = new ArrayList<>();
        ShowIntentionActionsHandler.chooseBetweenHostAndInjected(
            hostFile,
            hostEditor,
            injectedFile,
            (psiFile, editor) -> {
                result.addAll(collectToolItems(tool, psiFile, editor));
                return !result.isEmpty();
            }
        );
        return result;
    }

    @RequiredReadAction
    private static List<IntentionToolItem> collectToolItems(IntentionTool tool, PsiFile psiFile, Editor editor) {
        Project project = psiFile.getProject();
        if (!psiFile.isValid() || DumbService.isDumb(project) && !DumbService.isDumbAware(tool)) {
            return List.of();
        }
        try {
            return IntentionToolItem.collect(tool, project, editor, psiFile);
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (IndexNotReadyException | IntentionPreviewUnsupportedOperationException e) {
            return List.of();
        }
        catch (Exception e) {
            LOG.error("Intention " + tool.getClass().getName() + " failed", e);
            return List.of();
        }
    }

    public static void fillIntentionsInfoForHighlightInfo(
        HighlightInfoImpl infoAtCursor,
        IntentionsInfo intentions,
        List<? extends IntentionActionDescriptor> fixes
    ) {
        boolean isError = infoAtCursor.getSeverity() == HighlightSeverity.ERROR;
        for (IntentionActionDescriptor fix : fixes) {
            if (fix.isError() && isError) {
                intentions.errorFixesToShow.add(fix);
            }
            else if (fix.isInformation()) {
                intentions.intentionsToShow.add(fix);
            }
            else {
                intentions.inspectionFixesToShow.add(fix);
            }
        }
    }
}

