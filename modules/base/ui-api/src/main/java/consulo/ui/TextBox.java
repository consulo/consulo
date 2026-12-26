/*
 * Copyright 2013-2016 consulo.io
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
package consulo.ui;

import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.internal.UIInternal;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2016-11-19
 */
public interface TextBox extends ValueComponent<String>, HasValidator<String>, HasFocus, HasSuffixComponent, HasPrefixComponent,
    HasPlaceholder, HasComponentStyle<TextBoxStyle> {
    static TextBox create() {
        return create(null);
    }

    static TextBox create(@Nullable String text) {
        return UIInternal.get()._Components_textBox(text == null ? "" : text);
    }

    default TextBox withPlaceholder(LocalizeValue text) {
        setPlaceholder(text);
        return this;
    }

    @Deprecated
    default TextBox withPlaceholder(@Nullable String text) {
        setPlaceholder(LocalizeValue.ofNullable(text));
        return this;
    }

    default void setVisibleLength(int columns) {
        // unwarranted action
    }

    default TextBox withVisibleLength(int columns) {
        setVisibleLength(columns);
        return this;
    }

    void selectAll();

    default void select(int from, int to) {
    }

    default void moveCaretTo(int index) {
    }

    /**
     * Puts the text in place of the selection, or at the caret when nothing is selected, as if it was typed.
     */
    @RequiredUIAccess
    default void replaceSelection(String text) {
        String value = getValue();
        setValue(value == null ? text : value + text);
    }

    void setEditable(boolean editable);

    boolean isEditable();

    default TextBox withEditable(boolean editable) {
        setEditable(editable);
        return this;
    }
}
