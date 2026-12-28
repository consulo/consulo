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
import consulo.language.codeStyle.property.CodeStyleField;
import consulo.language.codeStyle.property.CodeStylePage;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.GeneralCodeStyle;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.HasValidator;
import consulo.ui.style.ComponentColors;
import consulo.ui.Hyperlink;
import consulo.ui.IntBox;
import consulo.ui.Label;
import consulo.ui.TextBox;
import consulo.ui.TextBoxWithExpandAction;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The field of a property on a page of the code style settings.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class CodeStylePropertyField<T> {
    private static final int INHERITED_TEXT_COLUMNS = 10;

    /**
     * Shows a value and tells a changed one.
     */
    private interface Editor<T> {
        Component getComponent();

        @RequiredUIAccess
        void setValue(T value);
    }

    private final CodeStyleProperty<T> myProperty;
    private final @Nullable TextBox myTextBox;
    private final Editor<T> myEditor;
    private final Component myComponent;
    // both only for a property which inherits the value of another one
    private @Nullable Label myInheritedLabel;
    private @Nullable Hyperlink myResetLink;

    private @Nullable CodeStyleValues myValues;
    private boolean myUpdating;

    @RequiredUIAccess
    private CodeStylePropertyField(
        CodeStyleProperty<T> property,
        @Nullable TextBox textBox,
        Function<Consumer<T>, Editor<T>> editorFactory,
        Runnable onChange
    ) {
        myProperty = property;
        myTextBox = textBox;
        myEditor = editorFactory.apply(value -> {
            CodeStyleValues values = myValues;
            if (!myUpdating && values != null && !value.equals(values.getEnabled(property))) {
                values.set(property, value);
                onChange.run();
            }
        });
        myComponent = property.getInherited() == null
            ? myEditor.getComponent()
            : createWithSource(property.getInherited(), onChange);
    }

    @RequiredUIAccess
    static <T> CodeStylePropertyField<T> create(CodeStylePage.Row<T> row, Runnable onChange) {
        CodeStyleProperty<T> property = row.property();
        CodeStyleField.Factory<T> factory = row.field();
        if (factory != null) {
            return new CodeStylePropertyField<>(property, null, listener -> ofField(factory.create(listener)), onChange);
        }

        return switch (property.getKind()) {
            case BOOLEAN -> create(
                property,
                CheckBox.create(plain(row.title())),
                CodeStylePropertyField::<T>cast,
                CodeStylePropertyField::<Boolean>cast,
                onChange
            );
            case INTEGER -> create(
                property,
                IntBox.create().withRange(property.getMin(), property.getMax()),
                CodeStylePropertyField::<T>cast,
                CodeStylePropertyField::<Integer>cast,
                onChange
            );
            case STRING, VALUE -> create(property, createTextBox(property), property::parseInput, property::toText, onChange);
            case LIST -> create(property, createListBox(property, row.title()), property::fromText, property::toText, onChange);
            case CHOICE -> createChoice(property, onChange);
        };
    }

    /**
     * The title of a property is a plain text, {@code &} in it is an operator and not the mark of a mnemonic.
     */
    static LocalizeValue plain(LocalizeValue title) {
        return title.map(text -> StringUtil.escapeMnemonics(text));
    }

    @RequiredUIAccess
    private static TextBox createTextBox(CodeStyleProperty<?> property) {
        TextBox textBox = TextBox.create();
        if (property.getInherited() != null) {
            // leaves room for the note where the value comes from
            textBox.setVisibleLength(INHERITED_TEXT_COLUMNS);
        }
        textBox.addValidator(
            text -> property.parseInput(StringUtil.notNullize(text)) == null
                ? new HasValidator.ValidationInfo(property.getInvalidText().get())
                : null
        );
        return textBox;
    }

    /**
     * Shows the texts in one line, they can be opened as a list with a line for each.
     */
    @RequiredUIAccess
    private static <T> TextBox createListBox(CodeStyleProperty<T> property, LocalizeValue title) {
        return TextBoxWithExpandAction.create(
            null,
            title.get(),
            text -> CodeStylePropertyField.<List<String>>cast(property.fromText(text)),
            values -> property.toText(CodeStylePropertyField.<T>cast(values))
        );
    }

    private static <T> Editor<T> ofField(CodeStyleField<T> field) {
        return new Editor<>() {
            @Override
            public Component getComponent() {
                return field.getComponent();
            }

            @Override
            @RequiredUIAccess
            public void setValue(T value) {
                field.setValue(value);
            }
        };
    }

    /**
     * @param fromComponent {@code null} if what the user has typed is not a value yet
     */
    @RequiredUIAccess
    private static <T, V> CodeStylePropertyField<T> create(
        CodeStyleProperty<T> property,
        ValueComponent<V> component,
        Function<V, @Nullable T> fromComponent,
        Function<T, V> toComponent,
        Runnable onChange
    ) {
        return new CodeStylePropertyField<>(
            property,
            component instanceof TextBox textBox ? textBox : null,
            listener -> {
                component.addValueListener(event -> {
                    T value = event.getValue() == null ? null : fromComponent.apply(event.getValue());
                    if (value != null) {
                        listener.accept(value);
                    }
                });
                return new Editor<>() {
                    @Override
                    public Component getComponent() {
                        return component;
                    }

                    @Override
                    @RequiredUIAccess
                    public void setValue(T value) {
                        V current = component.getValue();
                        // the text stays as the user types it when it has the same meaning
                        if (current == null || !value.equals(fromComponent.apply(current))) {
                            component.setValue(toComponent.apply(value), false);
                        }
                    }
                };
            },
            onChange
        );
    }

    @RequiredUIAccess
    private static <T> CodeStylePropertyField<T> createChoice(CodeStyleProperty<T> property, Runnable onChange) {
        ComboBox<CodeStyleChoice<T>> comboBox = ComboBox.create(property.getChoices());
        comboBox.setTextRenderer(choice -> choice == null ? LocalizeValue.empty() : choice.title());
        return create(
            property,
            comboBox,
            CodeStyleChoice::value,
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
            .center(myEditor.getComponent())
            .right(DockLayout.create().left(label).right(link));
    }

    CodeStyleProperty<T> getProperty() {
        return myProperty;
    }

    Component getComponent() {
        return myComponent;
    }

    /**
     * @return why the text of the field is not a value, {@code null} if it is one
     */
    @RequiredUIAccess
    @Nullable LocalizeValue getProblem() {
        if (myTextBox == null || myProperty.parseInput(StringUtil.notNullize(myTextBox.getValue())) != null) {
            return null;
        }
        return myProperty.getInvalidText();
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
            myEditor.setValue(value);
        }
        finally {
            myUpdating = false;
        }

        boolean enabled = values.isEnabled(myProperty);
        myEditor.getComponent().setEnabled(enabled);
        myEditor.getComponent().setToolTipText(enabled ? LocalizeValue.empty() : myProperty.getDisabledReason());

        if (myInheritedLabel != null && myResetLink != null) {
            boolean set = values.isSet(myProperty);
            myInheritedLabel.setVisible(!set);
            myResetLink.setVisible(set);
        }
    }
}
