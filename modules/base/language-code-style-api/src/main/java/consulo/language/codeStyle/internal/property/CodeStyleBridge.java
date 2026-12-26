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

import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleFileLayer;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings.IndentOptions;
import consulo.language.codeStyle.CommonCodeStyleSettings.WrapOnTyping;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.GeneralCodeStyle;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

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

        settings.DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS = values.get(DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS);

        settings.SPACE_BEFORE_METHOD_PARENTHESES = values.get(SPACE_BEFORE_METHOD_PARENTHESES);
        settings.SPACE_BEFORE_METHOD_CALL_PARENTHESES = values.get(SPACE_BEFORE_METHOD_CALL_PARENTHESES);
        settings.SPACE_BEFORE_IF_PARENTHESES = values.get(SPACE_BEFORE_IF_PARENTHESES);
        settings.SPACE_BEFORE_FOR_PARENTHESES = values.get(SPACE_BEFORE_FOR_PARENTHESES);
        settings.SPACE_BEFORE_WHILE_PARENTHESES = values.get(SPACE_BEFORE_WHILE_PARENTHESES);
        settings.SPACE_BEFORE_SWITCH_PARENTHESES = values.get(SPACE_BEFORE_SWITCH_PARENTHESES);
        settings.SPACE_BEFORE_TRY_PARENTHESES = values.get(SPACE_BEFORE_TRY_PARENTHESES);
        settings.SPACE_BEFORE_CATCH_PARENTHESES = values.get(SPACE_BEFORE_CATCH_PARENTHESES);
        settings.SPACE_BEFORE_SYNCHRONIZED_PARENTHESES = values.get(SPACE_BEFORE_SYNCHRONIZED_PARENTHESES);
        settings.SPACE_BEFORE_ANOTATION_PARAMETER_LIST = values.get(SPACE_BEFORE_ANOTATION_PARAMETER_LIST);
        settings.SPACE_AROUND_ASSIGNMENT_OPERATORS = values.get(SPACE_AROUND_ASSIGNMENT_OPERATORS);
        settings.SPACE_AROUND_LOGICAL_OPERATORS = values.get(SPACE_AROUND_LOGICAL_OPERATORS);
        settings.SPACE_AROUND_EQUALITY_OPERATORS = values.get(SPACE_AROUND_EQUALITY_OPERATORS);
        settings.SPACE_AROUND_RELATIONAL_OPERATORS = values.get(SPACE_AROUND_RELATIONAL_OPERATORS);
        settings.SPACE_AROUND_BITWISE_OPERATORS = values.get(SPACE_AROUND_BITWISE_OPERATORS);
        settings.SPACE_AROUND_ADDITIVE_OPERATORS = values.get(SPACE_AROUND_ADDITIVE_OPERATORS);
        settings.SPACE_AROUND_MULTIPLICATIVE_OPERATORS = values.get(SPACE_AROUND_MULTIPLICATIVE_OPERATORS);
        settings.SPACE_AROUND_SHIFT_OPERATORS = values.get(SPACE_AROUND_SHIFT_OPERATORS);
        settings.SPACE_AROUND_UNARY_OPERATOR = values.get(SPACE_AROUND_UNARY_OPERATOR);
        settings.SPACE_AROUND_LAMBDA_ARROW = values.get(SPACE_AROUND_LAMBDA_ARROW);
        settings.SPACE_AROUND_METHOD_REF_DBL_COLON = values.get(SPACE_AROUND_METHOD_REF_DBL_COLON);
        settings.SPACE_BEFORE_CLASS_LBRACE = values.get(SPACE_BEFORE_CLASS_LBRACE);
        settings.SPACE_BEFORE_METHOD_LBRACE = values.get(SPACE_BEFORE_METHOD_LBRACE);
        settings.SPACE_BEFORE_IF_LBRACE = values.get(SPACE_BEFORE_IF_LBRACE);
        settings.SPACE_BEFORE_ELSE_LBRACE = values.get(SPACE_BEFORE_ELSE_LBRACE);
        settings.SPACE_BEFORE_FOR_LBRACE = values.get(SPACE_BEFORE_FOR_LBRACE);
        settings.SPACE_BEFORE_WHILE_LBRACE = values.get(SPACE_BEFORE_WHILE_LBRACE);
        settings.SPACE_BEFORE_DO_LBRACE = values.get(SPACE_BEFORE_DO_LBRACE);
        settings.SPACE_BEFORE_SWITCH_LBRACE = values.get(SPACE_BEFORE_SWITCH_LBRACE);
        settings.SPACE_BEFORE_TRY_LBRACE = values.get(SPACE_BEFORE_TRY_LBRACE);
        settings.SPACE_BEFORE_CATCH_LBRACE = values.get(SPACE_BEFORE_CATCH_LBRACE);
        settings.SPACE_BEFORE_FINALLY_LBRACE = values.get(SPACE_BEFORE_FINALLY_LBRACE);
        settings.SPACE_BEFORE_SYNCHRONIZED_LBRACE = values.get(SPACE_BEFORE_SYNCHRONIZED_LBRACE);
        settings.SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE = values.get(SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE);
        settings.SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE = values.get(SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE);
        settings.SPACE_BEFORE_ELSE_KEYWORD = values.get(SPACE_BEFORE_ELSE_KEYWORD);
        settings.SPACE_BEFORE_WHILE_KEYWORD = values.get(SPACE_BEFORE_WHILE_KEYWORD);
        settings.SPACE_BEFORE_CATCH_KEYWORD = values.get(SPACE_BEFORE_CATCH_KEYWORD);
        settings.SPACE_BEFORE_FINALLY_KEYWORD = values.get(SPACE_BEFORE_FINALLY_KEYWORD);
        settings.SPACE_WITHIN_BRACES = values.get(SPACE_WITHIN_BRACES);
        settings.SPACE_WITHIN_BRACKETS = values.get(SPACE_WITHIN_BRACKETS);
        settings.SPACE_WITHIN_ARRAY_INITIALIZER_BRACES = values.get(SPACE_WITHIN_ARRAY_INITIALIZER_BRACES);
        settings.SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES = values.get(SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES);
        settings.SPACE_WITHIN_PARENTHESES = values.get(SPACE_WITHIN_PARENTHESES);
        settings.SPACE_WITHIN_METHOD_PARENTHESES = values.get(SPACE_WITHIN_METHOD_PARENTHESES);
        settings.SPACE_WITHIN_EMPTY_METHOD_PARENTHESES = values.get(SPACE_WITHIN_EMPTY_METHOD_PARENTHESES);
        settings.SPACE_WITHIN_METHOD_CALL_PARENTHESES = values.get(SPACE_WITHIN_METHOD_CALL_PARENTHESES);
        settings.SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES = values.get(SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES);
        settings.SPACE_WITHIN_IF_PARENTHESES = values.get(SPACE_WITHIN_IF_PARENTHESES);
        settings.SPACE_WITHIN_FOR_PARENTHESES = values.get(SPACE_WITHIN_FOR_PARENTHESES);
        settings.SPACE_WITHIN_WHILE_PARENTHESES = values.get(SPACE_WITHIN_WHILE_PARENTHESES);
        settings.SPACE_WITHIN_SWITCH_PARENTHESES = values.get(SPACE_WITHIN_SWITCH_PARENTHESES);
        settings.SPACE_WITHIN_TRY_PARENTHESES = values.get(SPACE_WITHIN_TRY_PARENTHESES);
        settings.SPACE_WITHIN_CATCH_PARENTHESES = values.get(SPACE_WITHIN_CATCH_PARENTHESES);
        settings.SPACE_WITHIN_SYNCHRONIZED_PARENTHESES = values.get(SPACE_WITHIN_SYNCHRONIZED_PARENTHESES);
        settings.SPACE_WITHIN_CAST_PARENTHESES = values.get(SPACE_WITHIN_CAST_PARENTHESES);
        settings.SPACE_WITHIN_ANNOTATION_PARENTHESES = values.get(SPACE_WITHIN_ANNOTATION_PARENTHESES);
        settings.SPACE_BEFORE_QUEST = values.get(SPACE_BEFORE_QUEST);
        settings.SPACE_AFTER_QUEST = values.get(SPACE_AFTER_QUEST);
        settings.SPACE_BEFORE_COLON = values.get(SPACE_BEFORE_COLON);
        settings.SPACE_AFTER_COLON = values.get(SPACE_AFTER_COLON);
        settings.SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS = values.get(SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS);
        settings.SPACE_BEFORE_TYPE_PARAMETER_LIST = values.get(SPACE_BEFORE_TYPE_PARAMETER_LIST);
        settings.SPACE_BEFORE_COMMA = values.get(SPACE_BEFORE_COMMA);
        settings.SPACE_AFTER_COMMA = values.get(SPACE_AFTER_COMMA);
        settings.SPACE_BEFORE_SEMICOLON = values.get(SPACE_BEFORE_SEMICOLON);
        settings.SPACE_AFTER_SEMICOLON = values.get(SPACE_AFTER_SEMICOLON);
        settings.SPACE_AFTER_TYPE_CAST = values.get(SPACE_AFTER_TYPE_CAST);

        settings.KEEP_BLANK_LINES_IN_DECLARATIONS = values.get(KEEP_BLANK_LINES_IN_DECLARATIONS);
        settings.KEEP_BLANK_LINES_IN_CODE = values.get(KEEP_BLANK_LINES_IN_CODE);
        settings.KEEP_BLANK_LINES_BEFORE_RBRACE = values.get(KEEP_BLANK_LINES_BEFORE_RBRACE);
        settings.BLANK_LINES_BEFORE_PACKAGE = values.get(BLANK_LINES_BEFORE_PACKAGE);
        settings.BLANK_LINES_AFTER_PACKAGE = values.get(BLANK_LINES_AFTER_PACKAGE);
        settings.BLANK_LINES_BEFORE_IMPORTS = values.get(BLANK_LINES_BEFORE_IMPORTS);
        settings.BLANK_LINES_AFTER_IMPORTS = values.get(BLANK_LINES_AFTER_IMPORTS);
        settings.BLANK_LINES_AROUND_CLASS = values.get(BLANK_LINES_AROUND_CLASS);
        settings.BLANK_LINES_AFTER_CLASS_HEADER = values.get(BLANK_LINES_AFTER_CLASS_HEADER);
        settings.BLANK_LINES_BEFORE_CLASS_END = values.get(BLANK_LINES_BEFORE_CLASS_END);
        settings.BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER = values.get(BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER);
        settings.BLANK_LINES_AROUND_FIELD_IN_INTERFACE = values.get(BLANK_LINES_AROUND_FIELD_IN_INTERFACE);
        settings.BLANK_LINES_AROUND_FIELD = values.get(BLANK_LINES_AROUND_FIELD);
        settings.BLANK_LINES_AROUND_METHOD_IN_INTERFACE = values.get(BLANK_LINES_AROUND_METHOD_IN_INTERFACE);
        settings.BLANK_LINES_AROUND_METHOD = values.get(BLANK_LINES_AROUND_METHOD);
        settings.BLANK_LINES_BEFORE_METHOD_BODY = values.get(BLANK_LINES_BEFORE_METHOD_BODY);

        settings.KEEP_LINE_BREAKS = values.get(KEEP_LINE_BREAKS);
        settings.KEEP_FIRST_COLUMN_COMMENT = values.get(KEEP_FIRST_COLUMN_COMMENT);
        settings.KEEP_CONTROL_STATEMENT_IN_ONE_LINE = values.get(KEEP_CONTROL_STATEMENT_IN_ONE_LINE);
        settings.KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE = values.get(KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE);
        settings.KEEP_SIMPLE_BLOCKS_IN_ONE_LINE = values.get(KEEP_SIMPLE_BLOCKS_IN_ONE_LINE);
        settings.KEEP_SIMPLE_METHODS_IN_ONE_LINE = values.get(KEEP_SIMPLE_METHODS_IN_ONE_LINE);
        settings.KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE = values.get(KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE);
        settings.KEEP_SIMPLE_CLASSES_IN_ONE_LINE = values.get(KEEP_SIMPLE_CLASSES_IN_ONE_LINE);
        settings.WRAP_LONG_LINES = values.get(WRAP_LONG_LINES);
        settings.WRAP_COMMENTS = values.get(WRAP_COMMENTS);
        settings.CLASS_BRACE_STYLE = values.get(CLASS_BRACE_STYLE).intValue();
        settings.METHOD_BRACE_STYLE = values.get(METHOD_BRACE_STYLE).intValue();
        settings.LAMBDA_BRACE_STYLE = values.get(LAMBDA_BRACE_STYLE).intValue();
        settings.BRACE_STYLE = values.get(BRACE_STYLE).intValue();
        settings.EXTENDS_LIST_WRAP = toInt(values.get(EXTENDS_LIST_WRAP));
        settings.ALIGN_MULTILINE_EXTENDS_LIST = values.get(ALIGN_MULTILINE_EXTENDS_LIST);
        settings.EXTENDS_KEYWORD_WRAP = toInt(values.get(EXTENDS_KEYWORD_WRAP));
        settings.THROWS_LIST_WRAP = toInt(values.get(THROWS_LIST_WRAP));
        settings.ALIGN_MULTILINE_THROWS_LIST = values.get(ALIGN_MULTILINE_THROWS_LIST);
        settings.ALIGN_THROWS_KEYWORD = values.get(ALIGN_THROWS_KEYWORD);
        settings.THROWS_KEYWORD_WRAP = toInt(values.get(THROWS_KEYWORD_WRAP));
        settings.METHOD_PARAMETERS_WRAP = toInt(values.get(METHOD_PARAMETERS_WRAP));
        settings.ALIGN_MULTILINE_PARAMETERS = values.get(ALIGN_MULTILINE_PARAMETERS);
        settings.METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE = values.get(METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE);
        settings.METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE = values.get(METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE);
        settings.CALL_PARAMETERS_WRAP = toInt(values.get(CALL_PARAMETERS_WRAP));
        settings.ALIGN_MULTILINE_PARAMETERS_IN_CALLS = values.get(ALIGN_MULTILINE_PARAMETERS_IN_CALLS);
        settings.PREFER_PARAMETERS_WRAP = values.get(PREFER_PARAMETERS_WRAP);
        settings.CALL_PARAMETERS_LPAREN_ON_NEXT_LINE = values.get(CALL_PARAMETERS_LPAREN_ON_NEXT_LINE);
        settings.CALL_PARAMETERS_RPAREN_ON_NEXT_LINE = values.get(CALL_PARAMETERS_RPAREN_ON_NEXT_LINE);
        settings.ALIGN_MULTILINE_METHOD_BRACKETS = values.get(ALIGN_MULTILINE_METHOD_BRACKETS);
        settings.METHOD_CALL_CHAIN_WRAP = toInt(values.get(METHOD_CALL_CHAIN_WRAP));
        settings.WRAP_FIRST_METHOD_IN_CALL_CHAIN = values.get(WRAP_FIRST_METHOD_IN_CALL_CHAIN);
        settings.ALIGN_MULTILINE_CHAINED_METHODS = values.get(ALIGN_MULTILINE_CHAINED_METHODS);
        settings.IF_BRACE_FORCE = values.get(IF_BRACE_FORCE).intValue();
        settings.ELSE_ON_NEW_LINE = values.get(ELSE_ON_NEW_LINE);
        settings.SPECIAL_ELSE_IF_TREATMENT = values.get(SPECIAL_ELSE_IF_TREATMENT);
        settings.FOR_STATEMENT_WRAP = toInt(values.get(FOR_STATEMENT_WRAP));
        settings.ALIGN_MULTILINE_FOR = values.get(ALIGN_MULTILINE_FOR);
        settings.FOR_STATEMENT_LPAREN_ON_NEXT_LINE = values.get(FOR_STATEMENT_LPAREN_ON_NEXT_LINE);
        settings.FOR_STATEMENT_RPAREN_ON_NEXT_LINE = values.get(FOR_STATEMENT_RPAREN_ON_NEXT_LINE);
        settings.FOR_BRACE_FORCE = values.get(FOR_BRACE_FORCE).intValue();
        settings.WHILE_BRACE_FORCE = values.get(WHILE_BRACE_FORCE).intValue();
        settings.DOWHILE_BRACE_FORCE = values.get(DOWHILE_BRACE_FORCE).intValue();
        settings.WHILE_ON_NEW_LINE = values.get(WHILE_ON_NEW_LINE);
        settings.INDENT_CASE_FROM_SWITCH = values.get(INDENT_CASE_FROM_SWITCH);
        settings.INDENT_BREAK_FROM_CASE = values.get(INDENT_BREAK_FROM_CASE);
        settings.CASE_STATEMENT_ON_NEW_LINE = values.get(CASE_STATEMENT_ON_NEW_LINE);
        settings.RESOURCE_LIST_WRAP = toInt(values.get(RESOURCE_LIST_WRAP));
        settings.ALIGN_MULTILINE_RESOURCES = values.get(ALIGN_MULTILINE_RESOURCES);
        settings.RESOURCE_LIST_LPAREN_ON_NEXT_LINE = values.get(RESOURCE_LIST_LPAREN_ON_NEXT_LINE);
        settings.RESOURCE_LIST_RPAREN_ON_NEXT_LINE = values.get(RESOURCE_LIST_RPAREN_ON_NEXT_LINE);
        settings.CATCH_ON_NEW_LINE = values.get(CATCH_ON_NEW_LINE);
        settings.FINALLY_ON_NEW_LINE = values.get(FINALLY_ON_NEW_LINE);
        settings.BINARY_OPERATION_WRAP = toInt(values.get(BINARY_OPERATION_WRAP));
        settings.ALIGN_MULTILINE_BINARY_OPERATION = values.get(ALIGN_MULTILINE_BINARY_OPERATION);
        settings.BINARY_OPERATION_SIGN_ON_NEXT_LINE = values.get(BINARY_OPERATION_SIGN_ON_NEXT_LINE);
        settings.ALIGN_MULTILINE_PARENTHESIZED_EXPRESSION = values.get(ALIGN_MULTILINE_PARENTHESIZED_EXPRESSION);
        settings.PARENTHESES_EXPRESSION_LPAREN_WRAP = values.get(PARENTHESES_EXPRESSION_LPAREN_WRAP);
        settings.PARENTHESES_EXPRESSION_RPAREN_WRAP = values.get(PARENTHESES_EXPRESSION_RPAREN_WRAP);
        settings.ASSIGNMENT_WRAP = toInt(values.get(ASSIGNMENT_WRAP));
        settings.ALIGN_MULTILINE_ASSIGNMENT = values.get(ALIGN_MULTILINE_ASSIGNMENT);
        settings.PLACE_ASSIGNMENT_SIGN_ON_NEXT_LINE = values.get(PLACE_ASSIGNMENT_SIGN_ON_NEXT_LINE);
        settings.ALIGN_GROUP_FIELD_DECLARATIONS = values.get(ALIGN_GROUP_FIELD_DECLARATIONS);
        settings.ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS = values.get(ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS);
        settings.ALIGN_SUBSEQUENT_SIMPLE_METHODS = values.get(ALIGN_SUBSEQUENT_SIMPLE_METHODS);
        settings.TERNARY_OPERATION_WRAP = toInt(values.get(TERNARY_OPERATION_WRAP));
        settings.ALIGN_MULTILINE_TERNARY_OPERATION = values.get(ALIGN_MULTILINE_TERNARY_OPERATION);
        settings.TERNARY_OPERATION_SIGNS_ON_NEXT_LINE = values.get(TERNARY_OPERATION_SIGNS_ON_NEXT_LINE);
        settings.ARRAY_INITIALIZER_WRAP = toInt(values.get(ARRAY_INITIALIZER_WRAP));
        settings.ALIGN_MULTILINE_ARRAY_INITIALIZER_EXPRESSION = values.get(ALIGN_MULTILINE_ARRAY_INITIALIZER_EXPRESSION);
        settings.ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE = values.get(ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE);
        settings.ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE = values.get(ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE);
        settings.MODIFIER_LIST_WRAP = values.get(MODIFIER_LIST_WRAP);
        settings.ASSERT_STATEMENT_WRAP = toInt(values.get(ASSERT_STATEMENT_WRAP));
        settings.ASSERT_STATEMENT_COLON_ON_NEXT_LINE = values.get(ASSERT_STATEMENT_COLON_ON_NEXT_LINE);
        settings.ENUM_CONSTANTS_WRAP = toInt(values.get(ENUM_CONSTANTS_WRAP));
        settings.CLASS_ANNOTATION_WRAP = toInt(values.get(CLASS_ANNOTATION_WRAP));
        settings.METHOD_ANNOTATION_WRAP = toInt(values.get(METHOD_ANNOTATION_WRAP));
        settings.FIELD_ANNOTATION_WRAP = toInt(values.get(FIELD_ANNOTATION_WRAP));
        settings.PARAMETER_ANNOTATION_WRAP = toInt(values.get(PARAMETER_ANNOTATION_WRAP));
        settings.VARIABLE_ANNOTATION_WRAP = toInt(values.get(VARIABLE_ANNOTATION_WRAP));

        settings.LINE_COMMENT_AT_FIRST_COLUMN = values.get(LINE_COMMENT_AT_FIRST_COLUMN);
        settings.LINE_COMMENT_ADD_SPACE = values.get(LINE_COMMENT_ADD_SPACE);
        settings.BLOCK_COMMENT_AT_FIRST_COLUMN = values.get(BLOCK_COMMENT_AT_FIRST_COLUMN);

        // the old settings look up the general value themselves when there is none
        Integer rightMargin = values.getOwn(RIGHT_MARGIN);
        settings.RIGHT_MARGIN = rightMargin == null ? -1 : rightMargin;
        settings.WRAP_ON_TYPING = toWrapOnTyping(values.getOwn(WRAP_ON_TYPING)).intValue;
    }

    /**
     * Writes what is changed for a file into the settings of a language which is not described yet. Only the options every language has
     * can be changed there.
     */
    public static void apply(CodeStyleFileLayer layer, CommonCodeStyleSettings settings) {
        Language language = settings.getLanguage();
        IndentOptions indents = settings.getIndentOptions();
        if (indents != null) {
            apply(layer, language, indents);
        }
        change(layer, language, RIGHT_MARGIN, value -> settings.RIGHT_MARGIN = value);
        change(layer, language, WRAP_ON_TYPING, value -> settings.WRAP_ON_TYPING = toWrapOnTyping(value).intValue);
    }

    /**
     * Writes what is changed for a file into indents which do not belong to a language.
     */
    public static void apply(CodeStyleFileLayer layer, IndentOptions indents) {
        apply(layer, null, indents);
    }

    public static void applyGeneral(CodeStyleFileLayer layer, CodeStyleSettings settings) {
        change(layer, null, RIGHT_MARGIN, settings::setDefaultRightMargin);
        change(layer, null, WRAP_ON_TYPING, value -> settings.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN = value);
    }

    private static void apply(CodeStyleFileLayer layer, @Nullable Language language, IndentOptions indents) {
        change(layer, language, USE_TAB_CHARACTER, value -> indents.USE_TAB_CHARACTER = value);
        change(layer, language, SMART_TABS, value -> indents.SMART_TABS = value);
        change(layer, language, TAB_SIZE, value -> indents.TAB_SIZE = value);
        change(layer, language, INDENT_SIZE, value -> indents.INDENT_SIZE = value);
        change(layer, language, CONTINUATION_INDENT_SIZE, value -> indents.CONTINUATION_INDENT_SIZE = value);
        change(layer, language, LABEL_INDENT_SIZE, value -> indents.LABEL_INDENT_SIZE = value);
        change(layer, language, LABEL_INDENT_ABSOLUTE, value -> indents.LABEL_INDENT_ABSOLUTE = value);
        change(layer, language, USE_RELATIVE_INDENTS, value -> indents.USE_RELATIVE_INDENTS = value);
        change(layer, language, KEEP_INDENTS_ON_EMPTY_LINES, value -> indents.KEEP_INDENTS_ON_EMPTY_LINES = value);
    }

    private static <T> void change(
        CodeStyleFileLayer layer,
        @Nullable Language language,
        CodeStyleProperty<T> property,
        Consumer<T> setter
    ) {
        T value = layer.get(language, property);
        if (value != null) {
            setter.accept(value);
        }
    }

    private static int toInt(WrapType type) {
        // the pages of the old settings write both flags
        return type == WrapType.CHOP_DOWN_IF_LONG
            ? CommonCodeStyleSettings.WRAP_AS_NEEDED | CommonCodeStyleSettings.WRAP_ON_EVERY_ITEM
            : type.getLegacyRepresentation();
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
