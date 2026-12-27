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
package consulo.ide.impl.idea.application.options.codeStyle;

import consulo.language.codeStyle.CodeStyleConstraints;
import consulo.language.codeStyle.CommonCodeStyleSettings.IndentOptions;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.ui.CheckBox;
import consulo.ui.IntBox;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/**
 * Indents of the files whose language has no code style, a plain text for example.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public class OtherFileTypesCodeStylePanel extends SchemeCodeStylePanel {
    private final CheckBox myUseTabBox = CheckBox.create(CodeStyleLocalize.checkboxIndentUseTabCharacter());
    private final CheckBox mySmartTabsBox = CheckBox.create(CodeStyleLocalize.checkboxIndentSmartTabs());
    private final IntBox myTabSizeBox = IntBox.create().withRange(CodeStyleConstraints.MIN_TAB_SIZE, CodeStyleConstraints.MAX_TAB_SIZE);
    private final IntBox myIndentBox =
        IntBox.create().withRange(CodeStyleConstraints.MIN_INDENT_SIZE, CodeStyleConstraints.MAX_INDENT_SIZE);

    private @Nullable IndentOptions myOptions;
    private boolean myUpdating;

    @RequiredUIAccess
    public OtherFileTypesCodeStylePanel(CodeStyleSchemesModelImpl model) {
        super(model);

        onChange(myUseTabBox, (options, value) -> {
            options.USE_TAB_CHARACTER = value;
            mySmartTabsBox.setEnabled(value);
        });
        onChange(mySmartTabsBox, (options, value) -> options.SMART_TABS = value);
        onChange(myTabSizeBox, (options, value) -> options.TAB_SIZE = value);
        onChange(myIndentBox, (options, value) -> options.INDENT_SIZE = value);

        mySmartTabsBox.paddingBuilder().leftSet(Space.X_LARGE).apply();

        VerticalLayout checkBoxes = VerticalLayout.create(Space.MEDIUM);
        checkBoxes.add(myUseTabBox);
        checkBoxes.add(mySmartTabsBox);

        FormBuilder form = FormBuilder.create();
        form.addLabeled(CodeStyleLocalize.editboxIndentTabSize(), myTabSizeBox);
        form.addLabeled(CodeStyleLocalize.editboxIndentIndent(), myIndentBox);

        VerticalLayout layout = VerticalLayout.create(Space.MEDIUM);
        layout.add(Label.create(CodeStyleLocalize.codeStyleOtherLabel()));
        layout.add(checkBoxes);
        layout.add(form.build());
        layout.paddingBuilder().allSet(Space.LARGE).apply();
        init(ScrollableLayout.create(layout));
    }

    @RequiredUIAccess
    private <V> void onChange(ValueComponent<V> component, BiConsumer<IndentOptions, V> setter) {
        component.addValueListener(event -> {
            V value = event.getValue();
            if (!myUpdating && myOptions != null && value != null) {
                setter.accept(myOptions, value);
            }
        });
    }

    @Override
    @RequiredUIAccess
    protected void show(EditedScheme scheme) {
        IndentOptions options = scheme.edited().OTHER_INDENT_OPTIONS;
        myOptions = options;
        myUpdating = true;
        try {
            myUseTabBox.setValue(options.USE_TAB_CHARACTER, false);
            mySmartTabsBox.setValue(options.SMART_TABS, false);
            mySmartTabsBox.setEnabled(options.USE_TAB_CHARACTER);
            myTabSizeBox.setValue(options.TAB_SIZE, false);
            myIndentBox.setValue(options.INDENT_SIZE, false);
        }
        finally {
            myUpdating = false;
        }
    }

    @Override
    @RequiredUIAccess
    protected boolean isModified(EditedScheme scheme) {
        IndentOptions edited = scheme.edited().OTHER_INDENT_OPTIONS;
        IndentOptions target = scheme.target().OTHER_INDENT_OPTIONS;
        return edited.USE_TAB_CHARACTER != target.USE_TAB_CHARACTER
            || edited.SMART_TABS != target.SMART_TABS
            || edited.TAB_SIZE != target.TAB_SIZE
            || edited.INDENT_SIZE != target.INDENT_SIZE;
    }

    @Override
    @RequiredUIAccess
    protected void apply(EditedScheme scheme) {
        IndentOptions edited = scheme.edited().OTHER_INDENT_OPTIONS;
        IndentOptions target = scheme.target().OTHER_INDENT_OPTIONS;
        target.USE_TAB_CHARACTER = edited.USE_TAB_CHARACTER;
        target.SMART_TABS = edited.SMART_TABS;
        target.TAB_SIZE = edited.TAB_SIZE;
        target.INDENT_SIZE = edited.INDENT_SIZE;
    }
}
