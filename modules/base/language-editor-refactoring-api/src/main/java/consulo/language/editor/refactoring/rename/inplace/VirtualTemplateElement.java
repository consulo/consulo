// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.refactoring.rename.inplace;

import consulo.codeEditor.Editor;
import consulo.disposer.Disposer;
import consulo.language.editor.template.TemplateState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

/**
 * A part of a running template which is no variable of it - the options gear after the name an in-place refactoring
 * lets the user type: the {@code SelectVirtualTemplateElement} action selects it.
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
