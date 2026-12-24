// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.application.Application;
import consulo.ui.UIAccess;
import consulo.application.internal.ApplicationEx;
import consulo.application.ApplicationManager;
import consulo.codeEditor.Editor;
import consulo.component.util.Iconable;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewComputable;
import consulo.language.editor.impl.internal.intention.preview.PreviewHandler;
import consulo.language.editor.intention.AbstractEmptyIntentionAction;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.IntentionActionDelegate;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.internal.intention.CachedIntentions;
import consulo.language.editor.internal.intention.IntentionPopupOwner;
import consulo.language.editor.internal.intention.IntentionActionDescriptor;
import consulo.language.editor.internal.intention.IntentionActionWithTextCaching;
import consulo.language.editor.internal.intention.IntentionsInfo;
import consulo.language.editor.util.PsiUtilBase;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.Size2D;
import consulo.ui.ex.popup.*;
import consulo.ui.image.EmptyImage;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @author cdr
 */
public class IntentionListStep implements ListPopupStep<IntentionActionWithTextCaching>, SpeedSearchFilter<IntentionActionWithTextCaching> {
    private static final Logger LOG = Logger.getInstance(IntentionListStep.class);

    private final CachedIntentions myCachedIntentions;
    private final @Nullable IntentionPopupOwner myIntentionHintComponent;
    private final Size2D myMaxIconSize;

    private Runnable myFinalRunnable;
    private final Project myProject;
    private final PsiFile myFile;
    private final @Nullable Editor myEditor;

    public IntentionListStep(@Nullable IntentionPopupOwner intentionHintComponent,
                             @Nullable Editor editor,
                             PsiFile file,
                             Project project,
                             CachedIntentions intentions) {
        myIntentionHintComponent = intentionHintComponent;
        myProject = project;
        myFile = file;
        myEditor = editor;
        myCachedIntentions = intentions;
        myMaxIconSize = getMaxIconSize();
    }

    @Override
    public String getTitle() {
        return null;
    }

    @Override
    public boolean isSelectable(IntentionActionWithTextCaching action) {
        return true;
    }

    @Override
    public PopupStep onChosen(IntentionActionWithTextCaching action, boolean finalChoice) {
        IntentionAction a = IntentionActionDelegate.unwrap(action.getAction());

        if (finalChoice && !(a instanceof AbstractEmptyIntentionAction)) {
            applyAction(action);
            return FINAL_CHOICE;
        }

        if (hasSubstep(action)) {
            return getSubStep(action, action.getToolName());
        }

        return FINAL_CHOICE;
    }

    @Override
    public boolean isFinal(IntentionActionWithTextCaching value) {
        IntentionAction a = IntentionActionDelegate.unwrap(value.getAction());

        return !(a instanceof AbstractEmptyIntentionAction) || !hasSubstep(value);
    }

    @Override
    public Runnable getFinalRunnable() {
        return myFinalRunnable;
    }

    private void applyAction(IntentionActionWithTextCaching cachedAction) {
        myFinalRunnable = () -> {
            HintManager.getInstance().hideAllHints();
            if (cachedAction.getAction().startInWriteAction()) {
                ((ApplicationEx) Application.get()).runInput(UIAccess.current(), () -> invoke(cachedAction));
            }
            else {
                invoke(cachedAction);
            }
        };
    }

    @RequiredUIAccess
    private void invoke(IntentionActionWithTextCaching cachedAction) {
        if (myProject.isDisposed()) {
            return;
        }
        if (myEditor != null && (myEditor.isDisposed() || (!myEditor.getComponent().isShowing() && !ApplicationManager.getApplication().isUnitTestMode()))) {
            return;
        }

        if (DumbService.isDumb(myProject) && !DumbService.isDumbAware(cachedAction)) {
            DumbService.getInstance(myProject).showDumbModeNotification(cachedAction.getText() + " is not available during indexing");
            return;
        }

        PsiDocumentManager.getInstance(myProject).commitAllDocuments();

        PsiFile file = myEditor != null ? PsiUtilBase.getPsiFileInEditor(myEditor, myProject) : myFile;
        if (file == null) {
            return;
        }

        IntentionActionInvoker.chooseActionAndInvoke(file, myEditor, cachedAction.getAction(), cachedAction.getText().get(), myProject);
    }

    
    public IntentionListStep getSubStep(IntentionActionWithTextCaching action, final LocalizeValue title) {
        IntentionsInfo intentions = new IntentionsInfo();
        for (IntentionAction optionIntention : action.getOptionIntentions()) {
            intentions.intentionsToShow.add(new IntentionActionDescriptor(optionIntention, getIcon(optionIntention)));
        }
        for (IntentionAction optionFix : action.getOptionErrorFixes()) {
            intentions.errorFixesToShow.add(new IntentionActionDescriptor(optionFix, getIcon(optionFix)));
        }
        for (IntentionAction optionFix : action.getOptionInspectionFixes()) {
            intentions.inspectionFixesToShow.add(new IntentionActionDescriptor(optionFix, getIcon(optionFix)));
        }

        return new IntentionListStep(myIntentionHintComponent, myEditor, myFile, myProject, CachedIntentions.create(myProject, myFile, myEditor, intentions)) {
            @Override
            public String getTitle() {
                return title.get();
            }
        };
    }

    /**
     * Computes what the action would do. Called from a background thread, inside a read action.
     */
    @RequiredReadAction
    public IntentionPreviewInfo calculateIntentionPreview(IntentionAction action, int fixOffset) {
        Editor editor = myEditor;
        if (!DumbService.getInstance(myProject).isUsableInCurrentContext(action)) {
            return IntentionPreviewInfo.EMPTY;
        }
        if (editor == null) {
            return IntentionPreviewInfo.EMPTY;
        }
        return new IntentionPreviewComputable(myProject, action, myFile, editor, fixOffset).call();
    }

    /**
     * Installs the preview of the selected action to the popup which was created with this step. To be called before
     * the popup is shown, and {@link PreviewHandler#showInitially()} of the result right after it was asked to show.
     */
    @RequiredUIAccess
    public PreviewHandler<IntentionActionWithTextCaching> createPreviewHandler(ListPopup popup) {
        return new PreviewHandler<>(myProject, popup, IntentionActionWithTextCaching.class, this::getPreviewInfo);
    }

    @RequiredReadAction
    private IntentionPreviewInfo getPreviewInfo(IntentionActionWithTextCaching action) {
        return calculateIntentionPreview(action.getAction(), IntentionPreviewComputable.OFFSET_FROM_EDITOR);
    }

    private static Image getIcon(IntentionAction optionIntention) {
        return optionIntention instanceof Iconable ? ((Iconable) optionIntention).getIcon(0) : null;
    }

    @TestOnly
    public Map<IntentionAction, List<IntentionAction>> getActionsWithSubActions() {
        Map<IntentionAction, List<IntentionAction>> result = new LinkedHashMap<>();

        for (IntentionActionWithTextCaching cached : getValues()) {
            IntentionAction action = cached.getAction();
            if (IntentionActionInvoker.chooseFileForAction(myFile, myEditor, action) == null) {
                continue;
            }

            List<IntentionActionWithTextCaching> subActions = getSubStep(cached, cached.getToolName()).getValues();
            List<IntentionAction> options =
                subActions.stream().map(IntentionActionWithTextCaching::getAction).filter(option -> IntentionActionInvoker.chooseFileForAction(myFile, myEditor, option) != null).collect(Collectors.toList());
            result.put(action, options);
        }
        return result;
    }

    @Override
    public boolean hasSubstep(IntentionActionWithTextCaching action) {
        return action.getOptionIntentions().size() + action.getOptionErrorFixes().size() > 0;
    }

    @Override
    
    public List<IntentionActionWithTextCaching> getValues() {
        return myCachedIntentions.getAllActions();
    }

    @Override
    
    public String getTextFor(IntentionActionWithTextCaching action) {
        String text = action.getText().get();
        if (LOG.isDebugEnabled() && text.startsWith("<html>")) {
            LOG.info("IntentionAction.getText() returned HTML: action=" + action.getAction().getClass() + " text=" + text);
        }
        return text;
    }

    @Override
    public Image getIconFor(IntentionActionWithTextCaching value) {
        Image icon = getOriginalIconFor(value);
        if (icon == null || icon instanceof EmptyImage) {
            icon = Image.empty(myMaxIconSize.width(), myMaxIconSize.height());
        }
        return icon;
    }

    public @Nullable Image getOriginalIconFor(IntentionActionWithTextCaching value) {
        if (!value.isShowIcon()) return null;

        return myCachedIntentions.getIcon(value);
    }

    @Override
    public void canceled() {
        if (myIntentionHintComponent != null) {
            myIntentionHintComponent.canceled(this);
        }
    }

    @Override
    public int getDefaultOptionIndex() {
        return 0;
    }

    @Override
    public ListSeparator getSeparatorAbove(IntentionActionWithTextCaching value) {
        List<IntentionActionWithTextCaching> values = getValues();
        int index = values.indexOf(value);
        if (index <= 0) {
            return null;
        }
        IntentionActionWithTextCaching prev = values.get(index - 1);

        if (myCachedIntentions.getGroup(value) != myCachedIntentions.getGroup(prev)) {
            return new ListSeparator();
        }
        return null;
    }

    @Override
    public boolean isMnemonicsNavigationEnabled() {
        return false;
    }

    @Override
    public MnemonicNavigationFilter<IntentionActionWithTextCaching> getMnemonicNavigationFilter() {
        return null;
    }

    @Override
    public boolean isSpeedSearchEnabled() {
        return true;
    }

    @Override
    public boolean isAutoSelectionEnabled() {
        return false;
    }

    @Override
    public SpeedSearchFilter<IntentionActionWithTextCaching> getSpeedSearchFilter() {
        return this;
    }

    //speed search filter
    @Override
    public String getIndexedString(IntentionActionWithTextCaching value) {
        return getTextFor(value);
    }

    
    private Size2D getMaxIconSize() {
        int maxWidth = -1;
        int maxHeight = -1;
        for (IntentionActionWithTextCaching action : myCachedIntentions.getAllActions()) {
            if (!action.isShowIcon()) {
                continue;
            }
            Image icon = myCachedIntentions.getIcon(action);
            if (icon instanceof EmptyImage) {
                continue;
            }
            maxWidth = Math.max(maxWidth, icon.getWidth());
            maxHeight = Math.max(maxHeight, icon.getHeight());
        }

        return new Size2D(maxWidth, maxHeight);
    }
}
