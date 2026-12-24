// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.internal.intention;

import consulo.ui.ex.internal.ActionUpdateInvoker;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorPopupHelper;
import consulo.component.util.Iconable;
import consulo.dataContext.DataContext;
import consulo.language.editor.inspection.PriorityAction;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RelativePoint;
import consulo.ui.ex.action.*;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

/**
 * @author Dmitry Avdeev
 */
public class GutterIntentionAction implements Comparable<IntentionAction>, Iconable, ShortcutProvider, PriorityAction, SyntheticIntentionAction {
    private final AnAction myAction;
    private final int myOrder;
    private final Image myIcon;

    private LocalizeValue myTextValue = LocalizeValue.empty();

    public GutterIntentionAction(AnAction action, int order, Image icon) {
        myAction = action;
        myOrder = order;
        myIcon = icon;
    }

    @Override
    @RequiredUIAccess
    public void invoke(Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
        RelativePoint relativePoint = RelativePoint.from(EditorPopupHelper.getInstance().guessBestPopupLocation(editor));
        myAction.actionPerformed(new AnActionEvent(
            relativePoint.toMouseEvent(),
            editor.getDataContext(),
            ActionPlaces.INTENTION_MENU,
            new Presentation(),
            ActionManager.getInstance(),
            0
        ));
    }

    @Override
    public boolean isAvailable(Project project, Editor editor, PsiFile file) {
        return myTextValue.isNotEmpty() || isAvailable(editor.getDataContext());
    }

    
    @Override
    public Priority getPriority() {
        return myAction instanceof PriorityAction priorityAction ? priorityAction.getPriority() : Priority.NORMAL;
    }

    static AnActionEvent createActionEvent(DataContext dataContext) {
        return AnActionEvent.createFromDataContext(ActionPlaces.INTENTION_MENU, null, dataContext);
    }

    public boolean isAvailable(DataContext dataContext) {
        if (myTextValue == null) {
            AnActionEvent event = createActionEvent(dataContext);
            ActionUpdateInvoker.updateSync(myAction, event);
            if (event.getPresentation().isEnabled() && event.getPresentation().isVisible()) {
                myTextValue = event.getPresentation().getTextValue().orIfEmpty(() -> myAction.getTemplatePresentation().getTextValue());
            }
            else {
                myTextValue = LocalizeValue.empty();
            }
        }
        return myTextValue.isNotEmpty();
    }

    @Override
    public LocalizeValue getText() {
        return myTextValue;
    }

    @Override
    public int compareTo(IntentionAction o) {
        if (o instanceof GutterIntentionAction gutterIntentionAction) {
            return myOrder - gutterIntentionAction.myOrder;
        }
        return 0;
    }

    @Override
    public Image getIcon(@IconFlags int flags) {
        return myIcon;
    }

    @Override
    public @Nullable ShortcutSet getShortcut() {
        return myAction.getShortcutSet();
    }

    @Override
    public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
        return IntentionPreviewInfo.EMPTY;
    }
}
