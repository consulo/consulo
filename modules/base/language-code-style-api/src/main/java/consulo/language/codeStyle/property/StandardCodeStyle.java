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
package consulo.language.codeStyle.property;

import consulo.application.localize.ApplicationLocalize;
import consulo.language.codeStyle.BraceStyle;
import consulo.language.codeStyle.CodeStyleConstraints;
import consulo.language.codeStyle.CodeStyleDefaults;
import consulo.language.codeStyle.localize.CodeStyleLocalize;

/**
 * Options many languages have. Every language has its own values of them.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class StandardCodeStyle {
    private static final int MAX_BLANK_LINES = 10;

    public static final CodeStylePropertyGroup GROUP = CodeStylePropertyGroup.create("Standard");

    // indents

    public static final CodeStyleProperty<Boolean> USE_TAB_CHARACTER = GROUP.bool("USE_TAB_CHARACTER")
        .title(CodeStyleLocalize.checkboxIndentUseTabCharacter())
        .externalName("use_tab_character")
        .build();

    public static final CodeStyleProperty<Integer> TAB_SIZE =
        GROUP.integer("TAB_SIZE", CodeStyleConstraints.MIN_TAB_SIZE, CodeStyleConstraints.MAX_TAB_SIZE)
            .title(CodeStyleLocalize.editboxIndentTabSize())
            .defaultValue(CodeStyleDefaults.DEFAULT_TAB_SIZE)
            .externalName("tab_width")
            .build();

    public static final CodeStyleProperty<Integer> INDENT_SIZE =
        GROUP.integer("INDENT_SIZE", CodeStyleConstraints.MIN_INDENT_SIZE, CodeStyleConstraints.MAX_INDENT_SIZE)
            .title(CodeStyleLocalize.editboxIndentIndent())
            .defaultValue(CodeStyleDefaults.DEFAULT_INDENT_SIZE)
            .build();

    public static final CodeStyleProperty<Integer> CONTINUATION_INDENT_SIZE =
        GROUP.integer("CONTINUATION_INDENT_SIZE", CodeStyleConstraints.MIN_INDENT_SIZE, CodeStyleConstraints.MAX_INDENT_SIZE)
            .title(CodeStyleLocalize.editboxIndentContinuationIndent())
            .defaultValue(CodeStyleDefaults.DEFAULT_CONTINUATION_INDENT_SIZE)
            .build();

    public static final CodeStyleProperty<Boolean> SMART_TABS = GROUP.bool("SMART_TABS")
        .title(CodeStyleLocalize.checkboxIndentSmartTabs())
        .enabledWhen(StandardCodeStyle::canUseSmartTabs, false, CodeStyleLocalize.checkboxIndentSmartTabsDisabledReason())
        .build();

    public static final CodeStyleProperty<Integer> LABEL_INDENT_SIZE =
        GROUP.integer("LABEL_INDENT_SIZE", -CodeStyleConstraints.MAX_INDENT_SIZE, CodeStyleConstraints.MAX_INDENT_SIZE)
            .title(ApplicationLocalize.editboxIndentLabelIndent())
            .defaultValue(0)
            .build();

    public static final CodeStyleProperty<Boolean> LABEL_INDENT_ABSOLUTE = GROUP.bool("LABEL_INDENT_ABSOLUTE")
        .title(ApplicationLocalize.checkboxIndentAbsoluteLabelIndent())
        .build();

    public static final CodeStyleProperty<Boolean> USE_RELATIVE_INDENTS = GROUP.bool("USE_RELATIVE_INDENTS")
        .title(ApplicationLocalize.checkboxUseRelativeIndents())
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_INDENTS_ON_EMPTY_LINES = GROUP.bool("KEEP_INDENTS_ON_EMPTY_LINES")
        .title(ApplicationLocalize.checkboxIndentKeepIndentsOnEmptyLines())
        .build();

    // spaces

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_CLASS_LBRACE = GROUP.bool("SPACE_BEFORE_CLASS_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesClassLeftBrace())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_BRACES = GROUP.bool("SPACE_WITHIN_BRACES")
        .title(CodeStyleLocalize.checkboxSpacesWithinBraces())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_COLON = GROUP.bool("SPACE_BEFORE_COLON")
        .title(CodeStyleLocalize.checkboxSpacesBeforeColon())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_COLON = GROUP.bool("SPACE_AFTER_COLON")
        .title(CodeStyleLocalize.checkboxSpacesAfterColon())
        .defaultValue(true)
        .build();

    // blank lines

    public static final CodeStyleProperty<Integer> KEEP_BLANK_LINES_IN_DECLARATIONS =
        GROUP.integer("KEEP_BLANK_LINES_IN_DECLARATIONS", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxKeepBlanklinesInDeclarations())
            .defaultValue(2)
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_CLASS =
        GROUP.integer("BLANK_LINES_AROUND_CLASS", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesAroundClass())
            .defaultValue(1)
            .build();

    // wrapping

    public static final CodeStyleProperty<Integer> RIGHT_MARGIN = GROUP.integer("RIGHT_MARGIN", 1, CodeStyleConstraints.MAX_RIGHT_MARGIN)
        .title(CodeStyleLocalize.editboxRightMarginColumns())
        .externalName("max_line_length")
        .inherits(GeneralCodeStyle.RIGHT_MARGIN)
        .build();

    public static final CodeStyleProperty<Boolean> WRAP_ON_TYPING = GROUP.bool("WRAP_ON_TYPING")
        .title(CodeStyleLocalize.wrappingWrapOnTyping())
        .oldText("0", false)
        .oldText("1", true)
        .inherits(GeneralCodeStyle.WRAP_ON_TYPING)
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_LINE_BREAKS = GROUP.bool("KEEP_LINE_BREAKS")
        .title(CodeStyleLocalize.wrappingKeepLineBreaks())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<BraceStyle> CLASS_BRACE_STYLE =
        GROUP.choice("CLASS_BRACE_STYLE", CodeStyleChoices.BRACE_PLACEMENT)
            .title(CodeStyleLocalize.wrappingBracePlacementClassDeclaration())
            .build();

    private StandardCodeStyle() {
    }

    private static boolean canUseSmartTabs(CodeStyleValues values) {
        return values.get(USE_TAB_CHARACTER) && values.get(INDENT_SIZE) % values.get(TAB_SIZE) == 0;
    }
}
