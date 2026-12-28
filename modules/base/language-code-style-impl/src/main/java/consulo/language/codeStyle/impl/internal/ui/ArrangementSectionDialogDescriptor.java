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
package consulo.language.codeStyle.impl.internal.ui;

import consulo.disposer.Disposable;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;

import java.util.List;

/**
 * The comment which is written before or after the entries of a section.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class ArrangementSectionDialogDescriptor extends DialogDescriptor {
    private final ComboBox<Boolean> myKindBox = ComboBox.create(List.of(true, false));
    private final TextBox myCommentBox;

    @RequiredUIAccess
    ArrangementSectionDialogDescriptor(LocalizeValue title, ArrangementRules.Section section) {
        super(title);
        myKindBox.setTextRenderer(start -> Boolean.FALSE.equals(start)
            ? CodeStyleLocalize.arrangementRuleSectionEnd()
            : CodeStyleLocalize.arrangementRuleSectionStart());
        myKindBox.setValue(section.start(), false);
        myCommentBox = TextBox.create(section.comment());
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(35, 11);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        return FormBuilder.create()
            .addLabeled(CodeStyleLocalize.arrangementSettingsTextGeneralType(), myKindBox)
            .addLabeled(CodeStyleLocalize.arrangementSettingsTextGeneralText(), myCommentBox)
            .build();
    }

    @RequiredUIAccess
    @Override
    public Component getPreferredFocusedComponent() {
        return myCommentBox;
    }

    ArrangementRules.Section getSection() {
        return new ArrangementRules.Section(!Boolean.FALSE.equals(myKindBox.getValue()), StringUtil.notNullize(myCommentBox.getValue()));
    }
}
