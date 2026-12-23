// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.refactoring.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.codeEditor.action.EditorAction;
import consulo.codeEditor.action.EditorActionHandler;
import consulo.dataContext.DataContext;
import consulo.language.editor.internal.action.LanguageEditorActions;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.inplace.VirtualTemplateElement;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateState;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * Selects the part of a running template which is no variable of it, the one
 * {@linkplain VirtualTemplateElement#installOnTemplate installed on the template}. The buttons of
 * {@link consulo.language.editor.refactoring.rename.inplace.TemplateInlayUtil} bind the shortcut of this action
 * themselves. It is one of the lookup actions, as the lookup of the name is open while the name is typed.
 */
@ActionImpl(
    id = VirtualTemplateElement.SELECT_ACTION_ID,
    parents = @ActionParentRef(@ActionRef(id = LanguageEditorActions.GROUP_LOOKUP_ACTIONS))
)
public class SelectVirtualTemplateElementAction extends EditorAction {
    private static class Handler extends EditorActionHandler {
        @Override
        @RequiredUIAccess
        protected void doExecute(Editor editor, @Nullable Caret caret, DataContext dataContext) {
            TemplateState templateState = templateState(editor);
            VirtualTemplateElement element = templateState == null ? null : VirtualTemplateElement.findInTemplate(templateState);
            if (element != null) {
                element.onSelect(templateState);
            }
        }

        @Override
        protected boolean isEnabledForCaret(Editor editor, Caret caret, DataContext dataContext) {
            TemplateState templateState = templateState(editor);
            return templateState != null
                && templateState.isLastVariable()
                && VirtualTemplateElement.findInTemplate(templateState) != null;
        }

        private static @Nullable TemplateState templateState(Editor editor) {
            if (editor.getProject() == null) {
                return null;
            }
            TemplateState templateState = TemplateManager.getInstance(editor.getProject()).getTemplateState(editor);
            return templateState == null || templateState.isFinished() ? null : templateState;
        }
    }

    public SelectVirtualTemplateElementAction() {
        super(RefactoringLocalize.actionSelectVirtualTemplateElementText(), new Handler());
        setInjectedContext(true);
    }
}
