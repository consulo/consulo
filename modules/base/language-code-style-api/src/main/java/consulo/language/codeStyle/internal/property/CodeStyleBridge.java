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
package consulo.language.codeStyle.internal.property;

import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings.IndentOptions;
import consulo.language.codeStyle.CommonCodeStyleSettings.WrapOnTyping;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.GeneralCodeStyle;
import org.jspecify.annotations.Nullable;

import static consulo.language.codeStyle.property.StandardCodeStyle.*;

/**
 * Keeps the fields of the old settings in step with the properties, as long as the formatter and the languages which are not
 * described yet read them.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStyleBridge {
    private CodeStyleBridge() {
    }

    /**
     * Writes the values into the old settings of their language.
     */
    public static void apply(CodeStyleValues values) {
        CommonCodeStyleSettings settings = values.getSettings().findOwnCommonSettings(values.getLanguage());
        if (settings == null) {
            return;
        }

        IndentOptions indents = settings.getIndentOptions();
        if (indents != null) {
            indents.USE_TAB_CHARACTER = values.get(USE_TAB_CHARACTER);
            indents.SMART_TABS = values.get(SMART_TABS);
            indents.TAB_SIZE = values.get(TAB_SIZE);
            indents.INDENT_SIZE = values.get(INDENT_SIZE);
            indents.CONTINUATION_INDENT_SIZE = values.get(CONTINUATION_INDENT_SIZE);
            indents.LABEL_INDENT_SIZE = values.get(LABEL_INDENT_SIZE);
            indents.LABEL_INDENT_ABSOLUTE = values.get(LABEL_INDENT_ABSOLUTE);
            indents.USE_RELATIVE_INDENTS = values.get(USE_RELATIVE_INDENTS);
            indents.KEEP_INDENTS_ON_EMPTY_LINES = values.get(KEEP_INDENTS_ON_EMPTY_LINES);
        }

        settings.SPACE_BEFORE_CLASS_LBRACE = values.get(SPACE_BEFORE_CLASS_LBRACE);
        settings.SPACE_WITHIN_BRACES = values.get(SPACE_WITHIN_BRACES);
        settings.SPACE_BEFORE_COLON = values.get(SPACE_BEFORE_COLON);
        settings.SPACE_AFTER_COLON = values.get(SPACE_AFTER_COLON);
        settings.KEEP_BLANK_LINES_IN_DECLARATIONS = values.get(KEEP_BLANK_LINES_IN_DECLARATIONS);
        settings.BLANK_LINES_AROUND_CLASS = values.get(BLANK_LINES_AROUND_CLASS);
        settings.KEEP_LINE_BREAKS = values.get(KEEP_LINE_BREAKS);
        settings.CLASS_BRACE_STYLE = values.get(CLASS_BRACE_STYLE).intValue();

        // the old settings look up the general value themselves when there is none
        Integer rightMargin = values.getOwn(RIGHT_MARGIN);
        settings.RIGHT_MARGIN = rightMargin == null ? -1 : rightMargin;
        settings.WRAP_ON_TYPING = toWrapOnTyping(values.getOwn(WRAP_ON_TYPING)).intValue;
    }

    private static WrapOnTyping toWrapOnTyping(@Nullable Boolean value) {
        if (value == null) {
            return WrapOnTyping.DEFAULT;
        }
        return value ? WrapOnTyping.WRAP : WrapOnTyping.NO_WRAP;
    }

    @SuppressWarnings("unchecked")
    public static <T> T getGeneral(CodeStyleSettings settings, CodeStyleProperty<T> property) {
        if (property == GeneralCodeStyle.RIGHT_MARGIN) {
            return (T) Integer.valueOf(settings.getDefaultRightMargin());
        }
        if (property == GeneralCodeStyle.WRAP_ON_TYPING) {
            return (T) Boolean.valueOf(settings.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN);
        }
        return property.getDefaultValue();
    }
}
