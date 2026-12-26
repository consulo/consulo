/*
 * Copyright 2013-2019 consulo.io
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
package consulo.desktop.awt.ui.impl.textBox;

import consulo.desktop.awt.ui.impl.event.DesktopAWTInputDetails;
import consulo.desktop.awt.ui.impl.facade.FromSwingComponentWrapper;
import consulo.desktop.awt.ui.impl.validableComponent.DocumentSwingValidator;
import consulo.desktop.awt.ui.impl.plaf.extend.textBox.SupportTextBoxWithExpandActionExtender;
import consulo.desktop.awt.ui.impl.components.fields.ExpandableTextField;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.TextBoxStyle;
import consulo.ui.TextBoxWithExpandAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.ex.awt.event.DocumentAdapter;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import java.util.List;
import java.util.function.Function;

/**
 * @author VISTALL
 * @since 2019-04-26
 */
public class DesktopTextBoxWithExpandAction {
    @RequiredUIAccess
    public static TextBoxWithExpandAction create(@Nullable Image editButtonImage, String dialogTitle, Function<String, List<String>> parser, Function<List<String>, String> joiner) {
        return new SupportedTextBoxWithExpandAction(parser, joiner, SupportTextBoxWithExpandActionExtender.INSTANCE);
    }

    private static class SupportedTextBoxWithExpandAction extends DocumentSwingValidator<String, ExpandableTextField> implements TextBoxWithExpandAction, TextBoxWithTextField {
        private class MyExpandableTextField extends ExpandableTextField implements FromSwingComponentWrapper {
            private MyExpandableTextField(Function<? super String, ? extends List<String>> parser,
                                          Function<? super List<String>, String> joiner,
                                          SupportTextBoxWithExpandActionExtender lookAndFeel) {
                super(parser, joiner, lookAndFeel);
            }

            
            @Override
            public Component toUIComponent() {
                return SupportedTextBoxWithExpandAction.this;
            }
        }

        private final Function<String, List<String>> myParser;
        private final Function<List<String>, String> myJoiner;
        private final SupportTextBoxWithExpandActionExtender myLookAndFeel;

        private SupportedTextBoxWithExpandAction(Function<String, List<String>> parser,
                                                 Function<List<String>, String> joiner,
                                                 SupportTextBoxWithExpandActionExtender lookAndFeel) {

            myParser = parser;
            myJoiner = joiner;
            myLookAndFeel = lookAndFeel;
        }

        @Override
        protected ExpandableTextField createComponent() {
            ExpandableTextField field = new MyExpandableTextField(myParser, myJoiner, myLookAndFeel);
            field.setColumns(DEFAULT_COLUMNS);
            TextFieldPlaceholderFunction.install(field);
            addDocumentListenerForValidator(field.getDocument());

            field.getDocument().addDocumentListener(new DocumentAdapter() {
                @Override
                @SuppressWarnings("unchecked")
                @RequiredUIAccess
                protected void textChanged(DocumentEvent e) {
                    getListenerDispatcher(ValueComponentEvent.class)
                        .onEvent(new ValueComponentEvent(SupportedTextBoxWithExpandAction.this, getValue(), DesktopAWTInputDetails.currentEvent(field)));
                }
            });
            return field;
        }

        
        @Override
        public JTextField getTextField() {
            return toAWTComponent();
        }

        @Override
        public void setSuffixComponent(@Nullable Component suffixComponent) {

        }

        @Override
        public @Nullable Component getSuffixComponent() {
            return null;
        }

        @Override
        public @Nullable String getValue() {
            return toAWTComponent().getText();
        }

        @RequiredUIAccess
        @Override
        public void setValue(String value, boolean fireListeners) {
            toAWTComponent().setText(value);
        }

        
        @Override
        public TextBoxWithExpandAction withDialogTitle(String text) {
            return this;
        }

        @Override
        public void addStyle(TextBoxStyle style) {
            switch (style) {
                case HAS_CLEAR_BUTTON -> toAWTComponent().putClientProperty("JTextField.showClearButton", true);
            }
        }

        @Override
        public void setPlaceholder(LocalizeValue text) {
            JTextField field = toAWTComponent();
            field.putClientProperty("JTextField.placeholderText", text.getNullIfEmpty());
        }

        @Override
        public void setVisibleLength(int columns) {
            toAWTComponent().setColumns(columns);
        }

        @RequiredUIAccess
        @Override
        public void replaceSelection(String text) {
            toAWTComponent().replaceSelection(text);
        }

        @Override
        public void selectAll() {
            toAWTComponent().selectAll();
        }

        @Override
        public void select(int from, int to) {
            toAWTComponent().setCaretPosition(from);
            toAWTComponent().moveCaretPosition(to);
        }

        @Override
        public void moveCaretTo(int index) {
            toAWTComponent().setCaretPosition(index);
            toAWTComponent().moveCaretPosition(index);
        }

        @Override
        public void setEditable(boolean editable) {
            toAWTComponent().setEditable(editable);
        }

        @Override
        public boolean isEditable() {
            return toAWTComponent().isEditable();
        }
    }
}
