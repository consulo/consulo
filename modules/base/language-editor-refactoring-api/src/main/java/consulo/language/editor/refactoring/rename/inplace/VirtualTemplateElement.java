// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.refactoring.rename.inplace;

import consulo.codeEditor.Editor;
import consulo.disposer.Disposer;
import consulo.language.editor.template.TemplateState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

/**
 * A part of a running template which is no variable of it, as a button after the name an in-place refactoring lets the
 * user type. The shortcut of the {@code SelectVirtualTemplateElement} action selects it: a button of
 * {@link TemplateInlayUtil} binds that shortcut itself for as long as it is shown, and the action selects the element
 * {@linkplain #installOnTemplate installed on the template}.
 */
public interface VirtualTemplateElement {
    String SELECT_ACTION_ID = "SelectVirtualTemplateElement";

    Key<VirtualTemplateElement> VIRTUAL_TEMPLATE_ELEMENT = Key.create("virtual_template_element");

    static void installOnTemplate(TemplateState templateState, VirtualTemplateElement element) {
        Editor editor = templateState.getEditor();
        editor.putUserData(VIRTUAL_TEMPLATE_ELEMENT, element);
        Disposer.register(templateState, () -> {
            if (editor.getUserData(VIRTUAL_TEMPLATE_ELEMENT) == element) {
                editor.putUserData(VIRTUAL_TEMPLATE_ELEMENT, null);
            }
        });
    }

    static @Nullable VirtualTemplateElement findInTemplate(TemplateState templateState) {
        return templateState.getEditor().getUserData(VIRTUAL_TEMPLATE_ELEMENT);
    }

    @RequiredUIAccess
    void onSelect(TemplateState templateState);
}
