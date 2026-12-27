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
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.ForceBraces;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.localize.CodeStyleLocalize;

import java.util.List;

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

    public static final CodeStyleProperty<Boolean> DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS =
        GROUP.bool("DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS")
            .title(ApplicationLocalize.checkboxDoNotIndentTopLevelClassMembers())
            .build();

    // spaces

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_METHOD_PARENTHESES = GROUP.bool("SPACE_BEFORE_METHOD_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesMethodDeclarationParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_METHOD_CALL_PARENTHESES = GROUP.bool("SPACE_BEFORE_METHOD_CALL_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesMethodCallParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_IF_PARENTHESES = GROUP.bool("SPACE_BEFORE_IF_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesIfParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_FOR_PARENTHESES = GROUP.bool("SPACE_BEFORE_FOR_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesForParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_WHILE_PARENTHESES = GROUP.bool("SPACE_BEFORE_WHILE_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesWhileParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_SWITCH_PARENTHESES = GROUP.bool("SPACE_BEFORE_SWITCH_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesSwitchParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_TRY_PARENTHESES = GROUP.bool("SPACE_BEFORE_TRY_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesTryParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_CATCH_PARENTHESES = GROUP.bool("SPACE_BEFORE_CATCH_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesCatchParentheses())
        .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_SYNCHRONIZED_PARENTHESES =
        GROUP.bool("SPACE_BEFORE_SYNCHRONIZED_PARENTHESES")
            .title(CodeStyleLocalize.checkboxSpacesSynchronizedParentheses())
            .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_ANOTATION_PARAMETER_LIST =
        GROUP.bool("SPACE_BEFORE_ANOTATION_PARAMETER_LIST")
            .title(CodeStyleLocalize.checkboxSpacesAnnotationParameters())
            .section(CodeStyleLocalize.groupSpacesBeforeParentheses())
            .externalName("space_before_annotation_parameter_list")
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_ASSIGNMENT_OPERATORS = GROUP.bool("SPACE_AROUND_ASSIGNMENT_OPERATORS")
        .title(CodeStyleLocalize.checkboxSpacesAssignmentOperators())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_LOGICAL_OPERATORS = GROUP.bool("SPACE_AROUND_LOGICAL_OPERATORS")
        .title(CodeStyleLocalize.checkboxSpacesLogicalOperators())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_EQUALITY_OPERATORS = GROUP.bool("SPACE_AROUND_EQUALITY_OPERATORS")
        .title(CodeStyleLocalize.checkboxSpacesEqualityOperators())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_RELATIONAL_OPERATORS = GROUP.bool("SPACE_AROUND_RELATIONAL_OPERATORS")
        .title(CodeStyleLocalize.checkboxSpacesRelationalOperators())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_BITWISE_OPERATORS = GROUP.bool("SPACE_AROUND_BITWISE_OPERATORS")
        .title(CodeStyleLocalize.checkboxSpacesBitwiseOperators())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_ADDITIVE_OPERATORS = GROUP.bool("SPACE_AROUND_ADDITIVE_OPERATORS")
        .title(CodeStyleLocalize.checkboxSpacesAdditiveOperators())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_MULTIPLICATIVE_OPERATORS =
        GROUP.bool("SPACE_AROUND_MULTIPLICATIVE_OPERATORS")
            .title(CodeStyleLocalize.checkboxSpacesMultiplicativeOperators())
            .section(CodeStyleLocalize.groupSpacesAroundOperators())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_SHIFT_OPERATORS = GROUP.bool("SPACE_AROUND_SHIFT_OPERATORS")
        .title(CodeStyleLocalize.checkboxSpacesShiftOperators())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_UNARY_OPERATOR = GROUP.bool("SPACE_AROUND_UNARY_OPERATOR")
        .title(CodeStyleLocalize.checkboxSpacesAroundUnaryOperator())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_LAMBDA_ARROW = GROUP.bool("SPACE_AROUND_LAMBDA_ARROW")
        .title(CodeStyleLocalize.checkboxSpacesAroundLambdaArrow())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_METHOD_REF_DBL_COLON = GROUP.bool("SPACE_AROUND_METHOD_REF_DBL_COLON")
        .title(CodeStyleLocalize.checkboxSpacesAroundMethodRefDblColonArrow())
        .section(CodeStyleLocalize.groupSpacesAroundOperators())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_CLASS_LBRACE = GROUP.bool("SPACE_BEFORE_CLASS_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesClassLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_class_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_METHOD_LBRACE = GROUP.bool("SPACE_BEFORE_METHOD_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesMethodLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_method_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_IF_LBRACE = GROUP.bool("SPACE_BEFORE_IF_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesIfLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_if_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_ELSE_LBRACE = GROUP.bool("SPACE_BEFORE_ELSE_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesElseLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_else_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_FOR_LBRACE = GROUP.bool("SPACE_BEFORE_FOR_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesForLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_for_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_WHILE_LBRACE = GROUP.bool("SPACE_BEFORE_WHILE_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesWhileLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_while_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_DO_LBRACE = GROUP.bool("SPACE_BEFORE_DO_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesDoLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_do_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_SWITCH_LBRACE = GROUP.bool("SPACE_BEFORE_SWITCH_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesSwitchLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_switch_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_TRY_LBRACE = GROUP.bool("SPACE_BEFORE_TRY_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesTryLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_try_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_CATCH_LBRACE = GROUP.bool("SPACE_BEFORE_CATCH_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesCatchLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_catch_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_FINALLY_LBRACE = GROUP.bool("SPACE_BEFORE_FINALLY_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesFinallyLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_finally_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_SYNCHRONIZED_LBRACE = GROUP.bool("SPACE_BEFORE_SYNCHRONIZED_LBRACE")
        .title(CodeStyleLocalize.checkboxSpacesSynchronizedLeftBrace())
        .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
        .defaultValue(true)
        .externalName("space_before_synchronized_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE =
        GROUP.bool("SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE")
            .title(CodeStyleLocalize.checkboxSpacesArrayInitializerLeftBrace())
            .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
            .externalName("space_before_array_initializer_left_brace")
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE =
        GROUP.bool("SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE")
            .title(CodeStyleLocalize.checkboxSpacesAnnotationArrayInitializerLeftBrace())
            .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
            .externalName("space_before_annotation_array_initializer_left_brace")
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_ELSE_KEYWORD = GROUP.bool("SPACE_BEFORE_ELSE_KEYWORD")
        .title(CodeStyleLocalize.checkboxSpacesElseKeyword())
        .section(CodeStyleLocalize.groupSpacesAfterRightBrace())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_WHILE_KEYWORD = GROUP.bool("SPACE_BEFORE_WHILE_KEYWORD")
        .title(CodeStyleLocalize.checkboxSpacesWhileKeyword())
        .section(CodeStyleLocalize.groupSpacesAfterRightBrace())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_CATCH_KEYWORD = GROUP.bool("SPACE_BEFORE_CATCH_KEYWORD")
        .title(CodeStyleLocalize.checkboxSpacesCatchKeyword())
        .section(CodeStyleLocalize.groupSpacesAfterRightBrace())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_FINALLY_KEYWORD = GROUP.bool("SPACE_BEFORE_FINALLY_KEYWORD")
        .title(CodeStyleLocalize.checkboxSpacesFinallyKeyword())
        .section(CodeStyleLocalize.groupSpacesAfterRightBrace())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_BRACES = GROUP.bool("SPACE_WITHIN_BRACES")
        .title(CodeStyleLocalize.checkboxSpacesWithinBraces())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_BRACKETS = GROUP.bool("SPACE_WITHIN_BRACKETS")
        .title(CodeStyleLocalize.checkboxSpacesWithinBrackets())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_ARRAY_INITIALIZER_BRACES =
        GROUP.bool("SPACE_WITHIN_ARRAY_INITIALIZER_BRACES")
            .title(CodeStyleLocalize.checkboxSpacesWithinArrayInitializerBraces())
            .section(CodeStyleLocalize.groupSpacesWithin())
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES =
        GROUP.bool("SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES")
            .title(CodeStyleLocalize.checkboxSpacesWithinEmptyArrayInitializerBraces())
            .section(CodeStyleLocalize.groupSpacesWithin())
            .externalName("space_within_empty_array_initializer_braces")
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_PARENTHESES = GROUP.bool("SPACE_WITHIN_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesWithinParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_METHOD_PARENTHESES = GROUP.bool("SPACE_WITHIN_METHOD_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesCheckboxSpacesMethodDeclarationParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_EMPTY_METHOD_PARENTHESES =
        GROUP.bool("SPACE_WITHIN_EMPTY_METHOD_PARENTHESES")
            .title(CodeStyleLocalize.checkboxSpacesCheckboxSpacesEmptyMethodDeclarationParentheses())
            .section(CodeStyleLocalize.groupSpacesWithin())
            .externalName("space_within_empty_method_parentheses")
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_METHOD_CALL_PARENTHESES = GROUP.bool("SPACE_WITHIN_METHOD_CALL_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesCheckboxSpacesMethodCallParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES =
        GROUP.bool("SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES")
            .title(CodeStyleLocalize.checkboxSpacesCheckboxSpacesEmptyMethodCallParentheses())
            .section(CodeStyleLocalize.groupSpacesWithin())
            .externalName("space_within_empty_method_call_parentheses")
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_IF_PARENTHESES = GROUP.bool("SPACE_WITHIN_IF_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesIfParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_FOR_PARENTHESES = GROUP.bool("SPACE_WITHIN_FOR_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesForParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_WHILE_PARENTHESES = GROUP.bool("SPACE_WITHIN_WHILE_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesWhileParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_SWITCH_PARENTHESES = GROUP.bool("SPACE_WITHIN_SWITCH_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesSwitchParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_TRY_PARENTHESES = GROUP.bool("SPACE_WITHIN_TRY_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesTryParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_CATCH_PARENTHESES = GROUP.bool("SPACE_WITHIN_CATCH_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesCatchParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_SYNCHRONIZED_PARENTHESES =
        GROUP.bool("SPACE_WITHIN_SYNCHRONIZED_PARENTHESES")
            .title(CodeStyleLocalize.checkboxSpacesSynchronizedParentheses())
            .section(CodeStyleLocalize.groupSpacesWithin())
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_CAST_PARENTHESES = GROUP.bool("SPACE_WITHIN_CAST_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesTypeCastParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_ANNOTATION_PARENTHESES = GROUP.bool("SPACE_WITHIN_ANNOTATION_PARENTHESES")
        .title(CodeStyleLocalize.checkboxSpacesAnnotationParentheses())
        .section(CodeStyleLocalize.groupSpacesWithin())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_QUEST = GROUP.bool("SPACE_BEFORE_QUEST")
        .title(CodeStyleLocalize.checkboxSpacesBeforeQuestion())
        .section(CodeStyleLocalize.groupSpacesInTernaryOperator())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_QUEST = GROUP.bool("SPACE_AFTER_QUEST")
        .title(CodeStyleLocalize.checkboxSpacesAfterQuestion())
        .section(CodeStyleLocalize.groupSpacesInTernaryOperator())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_COLON = GROUP.bool("SPACE_BEFORE_COLON")
        .title(CodeStyleLocalize.checkboxSpacesBeforeColon())
        .section(CodeStyleLocalize.groupSpacesInTernaryOperator())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_COLON = GROUP.bool("SPACE_AFTER_COLON")
        .title(CodeStyleLocalize.checkboxSpacesAfterColon())
        .section(CodeStyleLocalize.groupSpacesInTernaryOperator())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS = GROUP.bool("SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS")
        .title(CodeStyleLocalize.checkboxSpacesAfterComma())
        .section(CodeStyleLocalize.groupSpacesInTypeArguments())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_TYPE_PARAMETER_LIST = GROUP.bool("SPACE_BEFORE_TYPE_PARAMETER_LIST")
        .title(CodeStyleLocalize.checkboxSpacesBeforeOpeningAngleBracket())
        .section(CodeStyleLocalize.groupSpacesInTypeArgumentsBlock())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_COMMA = GROUP.bool("SPACE_BEFORE_COMMA")
        .title(CodeStyleLocalize.checkboxSpacesBeforeComma())
        .section(CodeStyleLocalize.groupSpacesOther())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_COMMA = GROUP.bool("SPACE_AFTER_COMMA")
        .title(CodeStyleLocalize.checkboxSpacesAfterComma())
        .section(CodeStyleLocalize.groupSpacesOther())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_SEMICOLON = GROUP.bool("SPACE_BEFORE_SEMICOLON")
        .title(CodeStyleLocalize.checkboxSpacesBeforeSemicolon())
        .section(CodeStyleLocalize.groupSpacesOther())
        .externalName("space_before_for_semicolon")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_SEMICOLON = GROUP.bool("SPACE_AFTER_SEMICOLON")
        .title(CodeStyleLocalize.checkboxSpacesAfterSemicolon())
        .section(CodeStyleLocalize.groupSpacesOther())
        .defaultValue(true)
        .externalName("space_after_for_semicolon")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_TYPE_CAST = GROUP.bool("SPACE_AFTER_TYPE_CAST")
        .title(CodeStyleLocalize.checkboxSpacesAfterTypeCast())
        .section(CodeStyleLocalize.groupSpacesOther())
        .defaultValue(true)
        .build();

    // blank lines

    public static final CodeStyleProperty<Integer> KEEP_BLANK_LINES_IN_DECLARATIONS =
        GROUP.integer("KEEP_BLANK_LINES_IN_DECLARATIONS", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxKeepBlanklinesInDeclarations())
            .section(CodeStyleLocalize.titleKeepBlankLines())
            .defaultValue(2)
            .build();

    public static final CodeStyleProperty<Integer> KEEP_BLANK_LINES_IN_CODE = GROUP.integer("KEEP_BLANK_LINES_IN_CODE", 0, MAX_BLANK_LINES)
        .title(ApplicationLocalize.editboxKeepBlanklinesInCode())
        .section(CodeStyleLocalize.titleKeepBlankLines())
        .defaultValue(2)
        .build();

    public static final CodeStyleProperty<Integer> KEEP_BLANK_LINES_BEFORE_RBRACE =
        GROUP.integer("KEEP_BLANK_LINES_BEFORE_RBRACE", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxKeepBlanklinesBeforeRbrace())
            .section(CodeStyleLocalize.titleKeepBlankLines())
            .defaultValue(2)
            .externalName("keep_blank_lines_before_right_brace")
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_BEFORE_PACKAGE =
        GROUP.integer("BLANK_LINES_BEFORE_PACKAGE", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesBeforePackageStatement())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AFTER_PACKAGE =
        GROUP.integer("BLANK_LINES_AFTER_PACKAGE", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesAfterPackageStatement())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .defaultValue(1)
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_BEFORE_IMPORTS =
        GROUP.integer("BLANK_LINES_BEFORE_IMPORTS", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesBeforeImports())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .defaultValue(1)
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AFTER_IMPORTS =
        GROUP.integer("BLANK_LINES_AFTER_IMPORTS", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesAfterImports())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .defaultValue(1)
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_CLASS = GROUP.integer("BLANK_LINES_AROUND_CLASS", 0, MAX_BLANK_LINES)
        .title(ApplicationLocalize.editboxBlanklinesAroundClass())
        .section(CodeStyleLocalize.titleMinimumBlankLines())
        .defaultValue(1)
        .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AFTER_CLASS_HEADER =
        GROUP.integer("BLANK_LINES_AFTER_CLASS_HEADER", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesAfterClassHeader())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_BEFORE_CLASS_END =
        GROUP.integer("BLANK_LINES_BEFORE_CLASS_END", 0, MAX_BLANK_LINES)
            .title(CodeStyleLocalize.editboxBlanklinesBeforeClassEnd())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER =
        GROUP.integer("BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesAfterAnonymousClassHeader())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_FIELD_IN_INTERFACE =
        GROUP.integer("BLANK_LINES_AROUND_FIELD_IN_INTERFACE", 0, MAX_BLANK_LINES)
            .title(CodeStyleLocalize.editboxBlanklinesAroundFieldInInterface())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_FIELD = GROUP.integer("BLANK_LINES_AROUND_FIELD", 0, MAX_BLANK_LINES)
        .title(ApplicationLocalize.editboxBlanklinesAroundField())
        .section(CodeStyleLocalize.titleMinimumBlankLines())
        .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_METHOD_IN_INTERFACE =
        GROUP.integer("BLANK_LINES_AROUND_METHOD_IN_INTERFACE", 0, MAX_BLANK_LINES)
            .title(CodeStyleLocalize.editboxBlanklinesAroundMethodInInterface())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .defaultValue(1)
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_METHOD =
        GROUP.integer("BLANK_LINES_AROUND_METHOD", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesAroundMethod())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .defaultValue(1)
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_BEFORE_METHOD_BODY =
        GROUP.integer("BLANK_LINES_BEFORE_METHOD_BODY", 0, MAX_BLANK_LINES)
            .title(ApplicationLocalize.editboxBlanklinesBeforeMethodBody())
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .build();

    // wrapping

    public static final CodeStyleProperty<Integer> RIGHT_MARGIN = GROUP.integer("RIGHT_MARGIN", 1, CodeStyleConstraints.MAX_RIGHT_MARGIN)
        .title(CodeStyleLocalize.editboxRightMarginColumns())
        .section(CodeStyleLocalize.sectionGeneral())
        .externalName("max_line_length")
        .inherits(GeneralCodeStyle.RIGHT_MARGIN)
        .build();

    public static final CodeStyleProperty<List<Integer>> VISUAL_GUIDES = GeneralCodeStyle.visualGuides(GROUP)
        .section(CodeStyleLocalize.sectionGeneral())
        .inherits(GeneralCodeStyle.VISUAL_GUIDES)
        .build();

    /**
     * One of the {@code REARRANGE_*} of {@link CommonCodeStyleSettings}.
     */
    public static final CodeStyleProperty<Integer> FORCE_REARRANGE_MODE =
        GROUP.choice("FORCE_REARRANGE_MODE", CodeStyleChoices.FORCE_REARRANGE)
            .title(CodeStyleLocalize.arrangementSettingsAdditionalForceComboboxName())
            .build();

    public static final CodeStyleProperty<Boolean> WRAP_ON_TYPING = GROUP.bool("WRAP_ON_TYPING")
        .title(CodeStyleLocalize.wrappingWrapOnTyping())
        .section(CodeStyleLocalize.sectionGeneral())
        .oldText("0", false)
        .oldText("1", true)
        .inherits(GeneralCodeStyle.WRAP_ON_TYPING)
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_LINE_BREAKS = GROUP.bool("KEEP_LINE_BREAKS")
        .title(CodeStyleLocalize.wrappingKeepLineBreaks())
        .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_FIRST_COLUMN_COMMENT = GROUP.bool("KEEP_FIRST_COLUMN_COMMENT")
        .title(CodeStyleLocalize.wrappingKeepCommentAtFirstColumn())
        .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_CONTROL_STATEMENT_IN_ONE_LINE = GROUP.bool("KEEP_CONTROL_STATEMENT_IN_ONE_LINE")
        .title(CodeStyleLocalize.checkboxKeepWhenReformattingControlStatementInOneLine())
        .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE =
        GROUP.bool("KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE")
            .title(CodeStyleLocalize.wrappingKeepMultipleExpressionsInOneLine())
            .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
            .build();

    public static final CodeStyleProperty<Boolean> KEEP_SIMPLE_BLOCKS_IN_ONE_LINE = GROUP.bool("KEEP_SIMPLE_BLOCKS_IN_ONE_LINE")
        .title(CodeStyleLocalize.wrappingKeepSimpleBlocksInOneLine())
        .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_SIMPLE_METHODS_IN_ONE_LINE = GROUP.bool("KEEP_SIMPLE_METHODS_IN_ONE_LINE")
        .title(CodeStyleLocalize.wrappingKeepSimpleMethodsInOneLine())
        .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE = GROUP.bool("KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE")
        .title(CodeStyleLocalize.wrappingKeepSimpleLambdasInOneLine())
        .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_SIMPLE_CLASSES_IN_ONE_LINE = GROUP.bool("KEEP_SIMPLE_CLASSES_IN_ONE_LINE")
        .title(CodeStyleLocalize.wrappingKeepSimpleClassesInOneLine())
        .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
        .build();

    public static final CodeStyleProperty<Boolean> WRAP_LONG_LINES = GROUP.bool("WRAP_LONG_LINES")
        .title(CodeStyleLocalize.wrappingLongLines())
        .section(CodeStyleLocalize.sectionGeneral())
        .build();

    public static final CodeStyleProperty<Boolean> WRAP_COMMENTS = GROUP.bool("WRAP_COMMENTS")
        .title(CodeStyleLocalize.wrappingCommentsWrapAtRightMargin())
        .section(CodeStyleLocalize.wrappingComments())
        .build();

    public static final CodeStyleProperty<BraceStyle> CLASS_BRACE_STYLE =
        GROUP.choice("CLASS_BRACE_STYLE", CodeStyleChoices.BRACE_PLACEMENT)
            .title(CodeStyleLocalize.wrappingBracePlacementClassDeclaration())
            .section(CodeStyleLocalize.wrappingBracePlacement())
            .build();

    public static final CodeStyleProperty<BraceStyle> METHOD_BRACE_STYLE =
        GROUP.choice("METHOD_BRACE_STYLE", CodeStyleChoices.BRACE_PLACEMENT)
            .title(CodeStyleLocalize.wrappingBracePlacementMethodDeclaration())
            .section(CodeStyleLocalize.wrappingBracePlacement())
            .build();

    public static final CodeStyleProperty<BraceStyle> LAMBDA_BRACE_STYLE =
        GROUP.choice("LAMBDA_BRACE_STYLE", CodeStyleChoices.BRACE_PLACEMENT)
            .title(CodeStyleLocalize.wrappingBracePlacementLambda())
            .section(CodeStyleLocalize.wrappingBracePlacement())
            .build();

    public static final CodeStyleProperty<BraceStyle> BRACE_STYLE = GROUP.choice("BRACE_STYLE", CodeStyleChoices.BRACE_PLACEMENT)
        .title(CodeStyleLocalize.wrappingBracePlacementOther())
        .section(CodeStyleLocalize.wrappingBracePlacement())
        .externalName("block_brace_style")
        .build();

    public static final CodeStyleProperty<WrapType> EXTENDS_LIST_WRAP = GROUP.choice("EXTENDS_LIST_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingExtendsImplementsList())
        .section(CodeStyleLocalize.wrappingExtendsImplementsList())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_EXTENDS_LIST = GROUP.bool("ALIGN_MULTILINE_EXTENDS_LIST")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingExtendsImplementsList())
        .build();

    public static final CodeStyleProperty<WrapType> EXTENDS_KEYWORD_WRAP =
        GROUP.choice("EXTENDS_KEYWORD_WRAP", CodeStyleChoices.WRAP_SINGLE)
            .title(CodeStyleLocalize.wrappingExtendsImplementsKeyword())
            .section(CodeStyleLocalize.wrappingExtendsImplementsKeyword())
            .build();

    public static final CodeStyleProperty<WrapType> THROWS_LIST_WRAP = GROUP.choice("THROWS_LIST_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingThrowsList())
        .section(CodeStyleLocalize.wrappingThrowsList())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_THROWS_LIST = GROUP.bool("ALIGN_MULTILINE_THROWS_LIST")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingThrowsList())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_THROWS_KEYWORD = GROUP.bool("ALIGN_THROWS_KEYWORD")
        .title(CodeStyleLocalize.wrappingAlignThrowsKeyword())
        .section(CodeStyleLocalize.wrappingThrowsList())
        .build();

    public static final CodeStyleProperty<WrapType> THROWS_KEYWORD_WRAP = GROUP.choice("THROWS_KEYWORD_WRAP", CodeStyleChoices.WRAP_SINGLE)
        .title(CodeStyleLocalize.wrappingThrowsKeyword())
        .section(CodeStyleLocalize.wrappingThrowsKeyword())
        .build();

    public static final CodeStyleProperty<WrapType> METHOD_PARAMETERS_WRAP = GROUP.choice("METHOD_PARAMETERS_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingMethodParameters())
        .section(CodeStyleLocalize.wrappingMethodParameters())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_PARAMETERS = GROUP.bool("ALIGN_MULTILINE_PARAMETERS")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingMethodParameters())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE =
        GROUP.bool("METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE")
            .title(CodeStyleLocalize.wrappingNewLineAfterLpar())
            .section(CodeStyleLocalize.wrappingMethodParameters())
            .externalName("method_parameters_new_line_after_left_paren")
            .build();

    public static final CodeStyleProperty<Boolean> METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE =
        GROUP.bool("METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE")
            .title(CodeStyleLocalize.wrappingRparOnNewLine())
            .section(CodeStyleLocalize.wrappingMethodParameters())
            .externalName("method_parameters_right_paren_on_new_line")
            .build();

    public static final CodeStyleProperty<WrapType> CALL_PARAMETERS_WRAP = GROUP.choice("CALL_PARAMETERS_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingMethodArguments())
        .section(CodeStyleLocalize.wrappingMethodArguments())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_PARAMETERS_IN_CALLS = GROUP.bool("ALIGN_MULTILINE_PARAMETERS_IN_CALLS")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingMethodArguments())
        .build();

    public static final CodeStyleProperty<Boolean> PREFER_PARAMETERS_WRAP = GROUP.bool("PREFER_PARAMETERS_WRAP")
        .title(CodeStyleLocalize.wrappingTakePriorityOverCallChainWrapping())
        .section(CodeStyleLocalize.wrappingMethodArguments())
        .build();

    public static final CodeStyleProperty<Boolean> CALL_PARAMETERS_LPAREN_ON_NEXT_LINE = GROUP.bool("CALL_PARAMETERS_LPAREN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingNewLineAfterLpar())
        .section(CodeStyleLocalize.wrappingMethodArguments())
        .externalName("call_parameters_new_line_after_left_paren")
        .build();

    public static final CodeStyleProperty<Boolean> CALL_PARAMETERS_RPAREN_ON_NEXT_LINE = GROUP.bool("CALL_PARAMETERS_RPAREN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingRparOnNewLine())
        .section(CodeStyleLocalize.wrappingMethodArguments())
        .externalName("call_parameters_right_paren_on_new_line")
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_METHOD_BRACKETS = GROUP.bool("ALIGN_MULTILINE_METHOD_BRACKETS")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingMethodParentheses())
        .externalName("align_multiline_method_parentheses")
        .build();

    public static final CodeStyleProperty<WrapType> METHOD_CALL_CHAIN_WRAP = GROUP.choice("METHOD_CALL_CHAIN_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingChainedMethodCalls())
        .section(CodeStyleLocalize.wrappingChainedMethodCalls())
        .build();

    public static final CodeStyleProperty<Boolean> WRAP_FIRST_METHOD_IN_CALL_CHAIN = GROUP.bool("WRAP_FIRST_METHOD_IN_CALL_CHAIN")
        .title(CodeStyleLocalize.wrappingChainedMethodCallFirstOnNewLine())
        .section(CodeStyleLocalize.wrappingChainedMethodCalls())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_CHAINED_METHODS = GROUP.bool("ALIGN_MULTILINE_CHAINED_METHODS")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingChainedMethodCalls())
        .build();

    public static final CodeStyleProperty<ForceBraces> IF_BRACE_FORCE = GROUP.choice("IF_BRACE_FORCE", CodeStyleChoices.FORCE_BRACES)
        .title(CodeStyleLocalize.wrappingForceBraces())
        .section(CodeStyleLocalize.wrappingIfStatement())
        .build();

    public static final CodeStyleProperty<Boolean> ELSE_ON_NEW_LINE = GROUP.bool("ELSE_ON_NEW_LINE")
        .title(CodeStyleLocalize.wrappingElseOnNewLine())
        .section(CodeStyleLocalize.wrappingIfStatement())
        .build();

    public static final CodeStyleProperty<Boolean> SPECIAL_ELSE_IF_TREATMENT = GROUP.bool("SPECIAL_ELSE_IF_TREATMENT")
        .title(CodeStyleLocalize.wrappingSpecialElseIfBracesTreatment())
        .section(CodeStyleLocalize.wrappingIfStatement())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<WrapType> FOR_STATEMENT_WRAP = GROUP.choice("FOR_STATEMENT_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingForStatement())
        .section(CodeStyleLocalize.wrappingForStatement())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_FOR = GROUP.bool("ALIGN_MULTILINE_FOR")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingForStatement())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> FOR_STATEMENT_LPAREN_ON_NEXT_LINE = GROUP.bool("FOR_STATEMENT_LPAREN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingNewLineAfterLpar())
        .section(CodeStyleLocalize.wrappingForStatement())
        .externalName("for_statement_new_line_after_left_paren")
        .build();

    public static final CodeStyleProperty<Boolean> FOR_STATEMENT_RPAREN_ON_NEXT_LINE = GROUP.bool("FOR_STATEMENT_RPAREN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingRparOnNewLine())
        .section(CodeStyleLocalize.wrappingForStatement())
        .externalName("for_statement_right_paren_on_new_line")
        .build();

    public static final CodeStyleProperty<ForceBraces> FOR_BRACE_FORCE = GROUP.choice("FOR_BRACE_FORCE", CodeStyleChoices.FORCE_BRACES)
        .title(CodeStyleLocalize.wrappingForceBraces())
        .section(CodeStyleLocalize.wrappingForStatement())
        .build();

    public static final CodeStyleProperty<ForceBraces> WHILE_BRACE_FORCE = GROUP.choice("WHILE_BRACE_FORCE", CodeStyleChoices.FORCE_BRACES)
        .title(CodeStyleLocalize.wrappingForceBraces())
        .section(CodeStyleLocalize.wrappingWhileStatement())
        .build();

    public static final CodeStyleProperty<ForceBraces> DOWHILE_BRACE_FORCE =
        GROUP.choice("DOWHILE_BRACE_FORCE", CodeStyleChoices.FORCE_BRACES)
            .title(CodeStyleLocalize.wrappingForceBraces())
            .section(CodeStyleLocalize.wrappingDowhileStatement())
            .externalName("do_while_brace_force")
            .build();

    public static final CodeStyleProperty<Boolean> WHILE_ON_NEW_LINE = GROUP.bool("WHILE_ON_NEW_LINE")
        .title(CodeStyleLocalize.wrappingWhileOnNewLine())
        .section(CodeStyleLocalize.wrappingDowhileStatement())
        .build();

    public static final CodeStyleProperty<Boolean> INDENT_CASE_FROM_SWITCH = GROUP.bool("INDENT_CASE_FROM_SWITCH")
        .title(CodeStyleLocalize.wrappingIndentCaseFromSwitch())
        .section(CodeStyleLocalize.wrappingSwitchStatement())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> INDENT_BREAK_FROM_CASE = GROUP.bool("INDENT_BREAK_FROM_CASE")
        .title(CodeStyleLocalize.wrappingIndentBreakFromCase())
        .section(CodeStyleLocalize.wrappingSwitchStatement())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> CASE_STATEMENT_ON_NEW_LINE = GROUP.bool("CASE_STATEMENT_ON_NEW_LINE")
        .title(CodeStyleLocalize.wrappingCaseStatementsOnOneLine())
        .section(CodeStyleLocalize.wrappingSwitchStatement())
        .defaultValue(true)
        .externalName("case_statement_on_separate_line")
        .build();

    public static final CodeStyleProperty<WrapType> RESOURCE_LIST_WRAP = GROUP.choice("RESOURCE_LIST_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingTryResources())
        .section(CodeStyleLocalize.wrappingTryResources())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_RESOURCES = GROUP.bool("ALIGN_MULTILINE_RESOURCES")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingTryResources())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> RESOURCE_LIST_LPAREN_ON_NEXT_LINE = GROUP.bool("RESOURCE_LIST_LPAREN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingNewLineAfterLpar())
        .section(CodeStyleLocalize.wrappingTryResources())
        .externalName("resource_list_new_line_after_left_paren")
        .build();

    public static final CodeStyleProperty<Boolean> RESOURCE_LIST_RPAREN_ON_NEXT_LINE = GROUP.bool("RESOURCE_LIST_RPAREN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingRparOnNewLine())
        .section(CodeStyleLocalize.wrappingTryResources())
        .externalName("resource_list_right_paren_on_new_line")
        .build();

    public static final CodeStyleProperty<Boolean> CATCH_ON_NEW_LINE = GROUP.bool("CATCH_ON_NEW_LINE")
        .title(CodeStyleLocalize.wrappingCatchOnNewLine())
        .section(CodeStyleLocalize.wrappingTryStatement())
        .build();

    public static final CodeStyleProperty<Boolean> FINALLY_ON_NEW_LINE = GROUP.bool("FINALLY_ON_NEW_LINE")
        .title(CodeStyleLocalize.wrappingFinallyOnNewLine())
        .section(CodeStyleLocalize.wrappingTryStatement())
        .build();

    public static final CodeStyleProperty<WrapType> BINARY_OPERATION_WRAP = GROUP.choice("BINARY_OPERATION_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingBinaryOperations())
        .section(CodeStyleLocalize.wrappingBinaryOperations())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_BINARY_OPERATION = GROUP.bool("ALIGN_MULTILINE_BINARY_OPERATION")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingBinaryOperations())
        .build();

    public static final CodeStyleProperty<Boolean> BINARY_OPERATION_SIGN_ON_NEXT_LINE = GROUP.bool("BINARY_OPERATION_SIGN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingOperationSignOnNextLine())
        .section(CodeStyleLocalize.wrappingBinaryOperations())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_PARENTHESIZED_EXPRESSION =
        GROUP.bool("ALIGN_MULTILINE_PARENTHESIZED_EXPRESSION")
            .title(CodeStyleLocalize.wrappingAlignParenthesisedWhenMultiline())
            .section(CodeStyleLocalize.wrappingBinaryOperations())
            .build();

    public static final CodeStyleProperty<Boolean> PARENTHESES_EXPRESSION_LPAREN_WRAP = GROUP.bool("PARENTHESES_EXPRESSION_LPAREN_WRAP")
        .title(CodeStyleLocalize.wrappingNewLineAfterLpar())
        .section(CodeStyleLocalize.wrappingBinaryOperations())
        .externalName("parentheses_expression_new_line_after_left_paren")
        .build();

    public static final CodeStyleProperty<Boolean> PARENTHESES_EXPRESSION_RPAREN_WRAP = GROUP.bool("PARENTHESES_EXPRESSION_RPAREN_WRAP")
        .title(CodeStyleLocalize.wrappingRparOnNewLine())
        .section(CodeStyleLocalize.wrappingBinaryOperations())
        .externalName("parentheses_expression_right_paren_on_new_line")
        .build();

    public static final CodeStyleProperty<WrapType> ASSIGNMENT_WRAP = GROUP.choice("ASSIGNMENT_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingAssignmentStatement())
        .section(CodeStyleLocalize.wrappingAssignmentStatement())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_ASSIGNMENT = GROUP.bool("ALIGN_MULTILINE_ASSIGNMENT")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingAssignmentStatement())
        .build();

    public static final CodeStyleProperty<Boolean> PLACE_ASSIGNMENT_SIGN_ON_NEXT_LINE = GROUP.bool("PLACE_ASSIGNMENT_SIGN_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingAssignmentSignOnNextLine())
        .section(CodeStyleLocalize.wrappingAssignmentStatement())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_GROUP_FIELD_DECLARATIONS = GROUP.bool("ALIGN_GROUP_FIELD_DECLARATIONS")
        .title(CodeStyleLocalize.wrappingAlignFieldsInColumns())
        .section(CodeStyleLocalize.checkboxAlignMultilineFieldsGroups())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS =
        GROUP.bool("ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS")
            .title(CodeStyleLocalize.wrappingAlignVariablesInColumns())
            .section(CodeStyleLocalize.checkboxAlignMultilineFieldsGroups())
            .build();

    public static final CodeStyleProperty<Boolean> ALIGN_SUBSEQUENT_SIMPLE_METHODS = GROUP.bool("ALIGN_SUBSEQUENT_SIMPLE_METHODS")
        .title(CodeStyleLocalize.wrappingAlignSimpleMethodsInColumns())
        .section(CodeStyleLocalize.checkboxAlignMultilineFieldsGroups())
        .build();

    public static final CodeStyleProperty<WrapType> TERNARY_OPERATION_WRAP = GROUP.choice("TERNARY_OPERATION_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingTernaryOperation())
        .section(CodeStyleLocalize.wrappingTernaryOperation())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_TERNARY_OPERATION = GROUP.bool("ALIGN_MULTILINE_TERNARY_OPERATION")
        .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
        .section(CodeStyleLocalize.wrappingTernaryOperation())
        .build();

    public static final CodeStyleProperty<Boolean> TERNARY_OPERATION_SIGNS_ON_NEXT_LINE = GROUP.bool("TERNARY_OPERATION_SIGNS_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingQuestAndColonSignsOnNextLine())
        .section(CodeStyleLocalize.wrappingTernaryOperation())
        .build();

    public static final CodeStyleProperty<WrapType> ARRAY_INITIALIZER_WRAP = GROUP.choice("ARRAY_INITIALIZER_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingArrayInitializer())
        .section(CodeStyleLocalize.wrappingArrayInitializer())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_ARRAY_INITIALIZER_EXPRESSION =
        GROUP.bool("ALIGN_MULTILINE_ARRAY_INITIALIZER_EXPRESSION")
            .title(CodeStyleLocalize.wrappingAlignWhenMultiline())
            .section(CodeStyleLocalize.wrappingArrayInitializer())
            .build();

    public static final CodeStyleProperty<Boolean> ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE =
        GROUP.bool("ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE")
            .title(CodeStyleLocalize.wrappingNewLineAfterLbrace())
            .section(CodeStyleLocalize.wrappingArrayInitializer())
            .externalName("array_initializer_new_line_after_left_brace")
            .build();

    public static final CodeStyleProperty<Boolean> ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE =
        GROUP.bool("ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE")
            .title(CodeStyleLocalize.wrappingRbraceOnNewLine())
            .section(CodeStyleLocalize.wrappingArrayInitializer())
            .externalName("array_initializer_right_brace_on_new_line")
            .build();

    public static final CodeStyleProperty<Boolean> MODIFIER_LIST_WRAP = GROUP.bool("MODIFIER_LIST_WRAP")
        .title(CodeStyleLocalize.wrappingAfterModifierList())
        .section(CodeStyleLocalize.wrappingModifierList())
        .build();

    public static final CodeStyleProperty<WrapType> ASSERT_STATEMENT_WRAP = GROUP.choice("ASSERT_STATEMENT_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingAssertStatement())
        .section(CodeStyleLocalize.wrappingAssertStatement())
        .build();

    public static final CodeStyleProperty<Boolean> ASSERT_STATEMENT_COLON_ON_NEXT_LINE = GROUP.bool("ASSERT_STATEMENT_COLON_ON_NEXT_LINE")
        .title(CodeStyleLocalize.wrappingColonSignsOnNextLine())
        .section(CodeStyleLocalize.wrappingAssertStatement())
        .build();

    public static final CodeStyleProperty<WrapType> ENUM_CONSTANTS_WRAP = GROUP.choice("ENUM_CONSTANTS_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingEnumConstants())
        .section(CodeStyleLocalize.wrappingEnumConstants())
        .build();

    public static final CodeStyleProperty<WrapType> CLASS_ANNOTATION_WRAP = GROUP.choice("CLASS_ANNOTATION_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingClassesAnnotation())
        .section(CodeStyleLocalize.wrappingClassesAnnotation())
        .defaultValue(WrapType.ALWAYS)
        .build();

    public static final CodeStyleProperty<WrapType> METHOD_ANNOTATION_WRAP = GROUP.choice("METHOD_ANNOTATION_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingMethodsAnnotation())
        .section(CodeStyleLocalize.wrappingMethodsAnnotation())
        .defaultValue(WrapType.ALWAYS)
        .build();

    public static final CodeStyleProperty<WrapType> FIELD_ANNOTATION_WRAP = GROUP.choice("FIELD_ANNOTATION_WRAP", CodeStyleChoices.WRAP)
        .title(CodeStyleLocalize.wrappingFieldsAnnotation())
        .section(CodeStyleLocalize.wrappingFieldsAnnotation())
        .defaultValue(WrapType.ALWAYS)
        .build();

    public static final CodeStyleProperty<WrapType> PARAMETER_ANNOTATION_WRAP =
        GROUP.choice("PARAMETER_ANNOTATION_WRAP", CodeStyleChoices.WRAP)
            .title(CodeStyleLocalize.wrappingParametersAnnotation())
            .section(CodeStyleLocalize.wrappingParametersAnnotation())
            .build();

    public static final CodeStyleProperty<WrapType> VARIABLE_ANNOTATION_WRAP =
        GROUP.choice("VARIABLE_ANNOTATION_WRAP", CodeStyleChoices.WRAP)
            .title(CodeStyleLocalize.wrappingLocalVariablesAnnotation())
            .section(CodeStyleLocalize.wrappingLocalVariablesAnnotation())
            .build();

    // comments

    public static final CodeStyleProperty<Boolean> LINE_COMMENT_AT_FIRST_COLUMN = GROUP.bool("LINE_COMMENT_AT_FIRST_COLUMN")
        .title(CodeStyleLocalize.checkboxLineCommentAtFirstColumn())
        .section(CodeStyleLocalize.titleNamingCommentCode())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> LINE_COMMENT_ADD_SPACE = GROUP.bool("LINE_COMMENT_ADD_SPACE")
        .title(CodeStyleLocalize.checkboxLineCommentAddSpace())
        .section(CodeStyleLocalize.titleNamingCommentCode())
        .build();

    public static final CodeStyleProperty<Boolean> BLOCK_COMMENT_AT_FIRST_COLUMN = GROUP.bool("BLOCK_COMMENT_AT_FIRST_COLUMN")
        .title(CodeStyleLocalize.checkboxBlockCommentAtFirstColumn())
        .section(CodeStyleLocalize.titleNamingCommentCode())
        .defaultValue(true)
        .build();

    private StandardCodeStyle() {
    }

    private static boolean canUseSmartTabs(CodeStyleValues values) {
        return values.get(USE_TAB_CHARACTER) && values.get(INDENT_SIZE) % values.get(TAB_SIZE) == 0;
    }
}
