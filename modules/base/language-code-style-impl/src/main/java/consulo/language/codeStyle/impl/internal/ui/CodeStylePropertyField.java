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

import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.codeStyle.property.CodeStyleChoice;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.GeneralCodeStyle;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.style.ComponentColors;
import consulo.ui.Hyperlink;
import consulo.ui.IntBox;
import consulo.ui.Label;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;

/**
 * The field of a property on a page of the code style settings.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class CodeStylePropertyField<T> {
    private final CodeStyleProperty<T> myProperty;
    private final ValueComponent<Object> myValueComponent;
    private final Function<Object, @Nullable T> myFromComponent;
    private final Function<T, Object> myToComponent;
    private final Component myComponent;
    // both only for a property which inherits the value of another one
    private @Nullable Label myInheritedLabel;
    private @Nullable Hyperlink myResetLink;

    private @Nullable CodeStyleValues myValues;
    private boolean myUpdating;

    @RequiredUIAccess
    private CodeStylePropertyField(
        CodeStyleProperty<T> property,
        ValueComponent<Object> valueComponent,
        Function<Object, @Nullable T> fromComponent,
        Function<T, Object> toComponent,
        Runnable onChange
    ) {
        myProperty = property;
        myValueComponent = valueComponent;
        myFromComponent = fromComponent;
        myToComponent = toComponent;
        myComponent = property.getInherited() == null ? valueComponent : createWithSource(property.getInherited(), onChange);

        valueComponent.addValueListener(event -> {
            T value = event.getValue() == null ? null : fromComponent.apply(event.getValue());
            CodeStyleValues values = myValues;
            if (myUpdating || values == null || value == null || value.equals(values.getEnabled(property))) {
                return;
            }
            values.set(property, value);
            onChange.run();
        });
    }

    /**
     * @return {@code null} if there is no field for the type of the property
     */
    @RequiredUIAccess
    static <T> @Nullable CodeStylePropertyField<T> create(CodeStyleProperty<T> property, LocalizeValue title, Runnable onChange) {
        return switch (property.getKind()) {
            case BOOLEAN -> new CodeStylePropertyField<>(
                property,
                cast(CheckBox.create(title)),
                CodeStylePropertyField::cast,
                value -> value,
                onChange
            );
            case INTEGER -> new CodeStylePropertyField<>(
                property,
                cast(IntBox.create().withRange(property.getMin(), property.getMax())),
                CodeStylePropertyField::cast,
                value -> value,
                onChange
            );
            case STRING -> new CodeStylePropertyField<>(
                property,
                cast(TextBox.create()),
                CodeStylePropertyField::cast,
                value -> value,
                onChange
            );
            case CHOICE -> createChoice(property, onChange);
            case VALUE -> null;
        };
    }

    @RequiredUIAccess
    private static <T> CodeStylePropertyField<T> createChoice(CodeStyleProperty<T> property, Runnable onChange) {
        ComboBox<CodeStyleChoice<T>> comboBox = ComboBox.create(property.getChoices());
        comboBox.setTextRenderer(choice -> choice == null ? LocalizeValue.empty() : choice.title());
        return new CodeStylePropertyField<>(
            property,
            cast(comboBox),
            choice -> CodeStylePropertyField.<CodeStyleChoice<T>>cast(choice).value(),
            value -> {
                for (CodeStyleChoice<T> choice : property.getChoices()) {
                    if (choice.value().equals(value)) {
                        return choice;
                    }
                }
                return property.getChoices().getFirst();
            },
            onChange
        );
    }

    @SuppressWarnings("unchecked")
    private static <V> V cast(Object value) {
        return (V) value;
    }

    @RequiredUIAccess
    private Component createWithSource(CodeStyleProperty<T> inherited, Runnable onChange) {
        LocalizeValue source = inherited.getGroup() == GeneralCodeStyle.GROUP
            ? CodeStyleLocalize.codeStyleValueInheritedGeneral()
            // titles of fields end with a colon
            : CodeStyleLocalize.codeStyleValueInherited(inherited.getTitle().map(text -> StringUtil.trimEnd(text, ":")));
        Label label = Label.create(source);
        label.setForegroundColor(ComponentColors.DISABLED_TEXT);

        Hyperlink link = Hyperlink.create(CommonLocalize.linkReset(), event -> {
            CodeStyleValues values = myValues;
            if (values != null) {
                values.reset(myProperty);
                onChange.run();
            }
        });
        link.setToolTipText(source);

        myInheritedLabel = label;
        myResetLink = link;

        return DockLayout.create()
            .center(myValueComponent)
            .right(DockLayout.create().left(label).right(link));
    }

    CodeStyleProperty<T> getProperty() {
        return myProperty;
    }

    Component getComponent() {
        return myComponent;
    }

    /**
     * Shows the value of the given settings, and whether it can be changed.
     */
    @RequiredUIAccess
    void update(CodeStyleValues values) {
        myValues = values;

        T value = values.getEnabled(myProperty);
        myUpdating = true;
        try {
            Object current = myValueComponent.getValue();
            if (current == null || !value.equals(myFromComponent.apply(current))) {
                myValueComponent.setValue(myToComponent.apply(value), false);
            }
        }
        finally {
            myUpdating = false;
        }

        boolean enabled = values.isEnabled(myProperty);
        myValueComponent.setEnabled(enabled);
        myValueComponent.setToolTipText(enabled ? LocalizeValue.empty() : myProperty.getDisabledReason());

        if (myInheritedLabel != null && myResetLink != null) {
            boolean set = values.isSet(myProperty);
            myInheritedLabel.setVisible(!set);
            myResetLink.setVisible(set);
        }
    }
}
