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

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static consulo.language.codeStyle.property.StandardCodeStyle.*;

/**
 * Keeps the fields of the old settings in step with the properties, as long as the formatter and the languages which are not
 * described yet read them.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStyleBridge {
    /**
     * A property and the field of the old settings it is written to.
     */
    private record Option<S, T>(CodeStyleProperty<T> property, BiConsumer<S, T> setter) {
        void apply(CodeStyleValues values, S settings) {
            setter.accept(settings, values.get(property));
        }

        void apply(CodeStyleFileLayer layer, @Nullable Language language, S settings) {
            T value = layer.get(language, property);
            if (value != null) {
                setter.accept(settings, value);
            }
        }
    }

    private static final List<Option<IndentOptions, ?>> INDENTS = new ArrayList<>();
    private static final List<Option<CommonCodeStyleSettings, ?>> OPTIONS = new ArrayList<>();
    private static final List<Option<CodeStyleSettings, ?>> GENERAL = new ArrayList<>();

    static {
        indent(USE_TAB_CHARACTER, (indents, value) -> indents.USE_TAB_CHARACTER = value);
        indent(SMART_TABS, (indents, value) -> indents.SMART_TABS = value);
        indent(TAB_SIZE, (indents, value) -> indents.TAB_SIZE = value);
        indent(INDENT_SIZE, (indents, value) -> indents.INDENT_SIZE = value);
        indent(CONTINUATION_INDENT_SIZE, (indents, value) -> indents.CONTINUATION_INDENT_SIZE = value);
        indent(LABEL_INDENT_SIZE, (indents, value) -> indents.LABEL_INDENT_SIZE = value);
        indent(LABEL_INDENT_ABSOLUTE, (indents, value) -> indents.LABEL_INDENT_ABSOLUTE = value);
        indent(USE_RELATIVE_INDENTS, (indents, value) -> indents.USE_RELATIVE_INDENTS = value);
        indent(KEEP_INDENTS_ON_EMPTY_LINES, (indents, value) -> indents.KEEP_INDENTS_ON_EMPTY_LINES = value);

        option(DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS, (settings, value) -> settings.DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS = value);
        option(SPACE_BEFORE_METHOD_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_METHOD_PARENTHESES = value);
        option(SPACE_BEFORE_METHOD_CALL_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_METHOD_CALL_PARENTHESES = value);
        option(SPACE_BEFORE_IF_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_IF_PARENTHESES = value);
        option(SPACE_BEFORE_FOR_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_FOR_PARENTHESES = value);
        option(SPACE_BEFORE_WHILE_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_WHILE_PARENTHESES = value);
        option(SPACE_BEFORE_SWITCH_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_SWITCH_PARENTHESES = value);
        option(SPACE_BEFORE_TRY_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_TRY_PARENTHESES = value);
        option(SPACE_BEFORE_CATCH_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_CATCH_PARENTHESES = value);
        option(SPACE_BEFORE_SYNCHRONIZED_PARENTHESES, (settings, value) -> settings.SPACE_BEFORE_SYNCHRONIZED_PARENTHESES = value);
        option(SPACE_BEFORE_ANOTATION_PARAMETER_LIST, (settings, value) -> settings.SPACE_BEFORE_ANOTATION_PARAMETER_LIST = value);
        option(SPACE_AROUND_ASSIGNMENT_OPERATORS, (settings, value) -> settings.SPACE_AROUND_ASSIGNMENT_OPERATORS = value);
        option(SPACE_AROUND_LOGICAL_OPERATORS, (settings, value) -> settings.SPACE_AROUND_LOGICAL_OPERATORS = value);
        option(SPACE_AROUND_EQUALITY_OPERATORS, (settings, value) -> settings.SPACE_AROUND_EQUALITY_OPERATORS = value);
        option(SPACE_AROUND_RELATIONAL_OPERATORS, (settings, value) -> settings.SPACE_AROUND_RELATIONAL_OPERATORS = value);
        option(SPACE_AROUND_BITWISE_OPERATORS, (settings, value) -> settings.SPACE_AROUND_BITWISE_OPERATORS = value);
        option(SPACE_AROUND_ADDITIVE_OPERATORS, (settings, value) -> settings.SPACE_AROUND_ADDITIVE_OPERATORS = value);
        option(SPACE_AROUND_MULTIPLICATIVE_OPERATORS, (settings, value) -> settings.SPACE_AROUND_MULTIPLICATIVE_OPERATORS = value);
        option(SPACE_AROUND_SHIFT_OPERATORS, (settings, value) -> settings.SPACE_AROUND_SHIFT_OPERATORS = value);
        option(SPACE_AROUND_UNARY_OPERATOR, (settings, value) -> settings.SPACE_AROUND_UNARY_OPERATOR = value);
        option(SPACE_AROUND_LAMBDA_ARROW, (settings, value) -> settings.SPACE_AROUND_LAMBDA_ARROW = value);
        option(SPACE_AROUND_METHOD_REF_DBL_COLON, (settings, value) -> settings.SPACE_AROUND_METHOD_REF_DBL_COLON = value);
        option(SPACE_BEFORE_CLASS_LBRACE, (settings, value) -> settings.SPACE_BEFORE_CLASS_LBRACE = value);
        option(SPACE_BEFORE_METHOD_LBRACE, (settings, value) -> settings.SPACE_BEFORE_METHOD_LBRACE = value);
        option(SPACE_BEFORE_IF_LBRACE, (settings, value) -> settings.SPACE_BEFORE_IF_LBRACE = value);
        option(SPACE_BEFORE_ELSE_LBRACE, (settings, value) -> settings.SPACE_BEFORE_ELSE_LBRACE = value);
        option(SPACE_BEFORE_FOR_LBRACE, (settings, value) -> settings.SPACE_BEFORE_FOR_LBRACE = value);
        option(SPACE_BEFORE_WHILE_LBRACE, (settings, value) -> settings.SPACE_BEFORE_WHILE_LBRACE = value);
        option(SPACE_BEFORE_DO_LBRACE, (settings, value) -> settings.SPACE_BEFORE_DO_LBRACE = value);
        option(SPACE_BEFORE_SWITCH_LBRACE, (settings, value) -> settings.SPACE_BEFORE_SWITCH_LBRACE = value);
        option(SPACE_BEFORE_TRY_LBRACE, (settings, value) -> settings.SPACE_BEFORE_TRY_LBRACE = value);
        option(SPACE_BEFORE_CATCH_LBRACE, (settings, value) -> settings.SPACE_BEFORE_CATCH_LBRACE = value);
        option(SPACE_BEFORE_FINALLY_LBRACE, (settings, value) -> settings.SPACE_BEFORE_FINALLY_LBRACE = value);
        option(SPACE_BEFORE_SYNCHRONIZED_LBRACE, (settings, value) -> settings.SPACE_BEFORE_SYNCHRONIZED_LBRACE = value);
        option(SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE, (settings, value) -> settings.SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE = value);
        option(
            SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE,
            (settings, value) -> settings.SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE = value
        );
        option(SPACE_BEFORE_ELSE_KEYWORD, (settings, value) -> settings.SPACE_BEFORE_ELSE_KEYWORD = value);
        option(SPACE_BEFORE_WHILE_KEYWORD, (settings, value) -> settings.SPACE_BEFORE_WHILE_KEYWORD = value);
        option(SPACE_BEFORE_CATCH_KEYWORD, (settings, value) -> settings.SPACE_BEFORE_CATCH_KEYWORD = value);
        option(SPACE_BEFORE_FINALLY_KEYWORD, (settings, value) -> settings.SPACE_BEFORE_FINALLY_KEYWORD = value);
        option(SPACE_WITHIN_BRACES, (settings, value) -> settings.SPACE_WITHIN_BRACES = value);
        option(SPACE_WITHIN_BRACKETS, (settings, value) -> settings.SPACE_WITHIN_BRACKETS = value);
        option(SPACE_WITHIN_ARRAY_INITIALIZER_BRACES, (settings, value) -> settings.SPACE_WITHIN_ARRAY_INITIALIZER_BRACES = value);
        option(
            SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES,
            (settings, value) -> settings.SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES = value
        );
        option(SPACE_WITHIN_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_PARENTHESES = value);
        option(SPACE_WITHIN_METHOD_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_METHOD_PARENTHESES = value);
        option(SPACE_WITHIN_EMPTY_METHOD_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_EMPTY_METHOD_PARENTHESES = value);
        option(SPACE_WITHIN_METHOD_CALL_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_METHOD_CALL_PARENTHESES = value);
        option(
            SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES,
            (settings, value) -> settings.SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES = value
        );
        option(SPACE_WITHIN_IF_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_IF_PARENTHESES = value);
        option(SPACE_WITHIN_FOR_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_FOR_PARENTHESES = value);
        option(SPACE_WITHIN_WHILE_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_WHILE_PARENTHESES = value);
        option(SPACE_WITHIN_SWITCH_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_SWITCH_PARENTHESES = value);
        option(SPACE_WITHIN_TRY_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_TRY_PARENTHESES = value);
        option(SPACE_WITHIN_CATCH_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_CATCH_PARENTHESES = value);
        option(SPACE_WITHIN_SYNCHRONIZED_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_SYNCHRONIZED_PARENTHESES = value);
        option(SPACE_WITHIN_CAST_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_CAST_PARENTHESES = value);
        option(SPACE_WITHIN_ANNOTATION_PARENTHESES, (settings, value) -> settings.SPACE_WITHIN_ANNOTATION_PARENTHESES = value);
        option(SPACE_BEFORE_QUEST, (settings, value) -> settings.SPACE_BEFORE_QUEST = value);
        option(SPACE_AFTER_QUEST, (settings, value) -> settings.SPACE_AFTER_QUEST = value);
        option(SPACE_BEFORE_COLON, (settings, value) -> settings.SPACE_BEFORE_COLON = value);
        option(SPACE_AFTER_COLON, (settings, value) -> settings.SPACE_AFTER_COLON = value);
        option(SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS, (settings, value) -> settings.SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS = value);
        option(SPACE_BEFORE_TYPE_PARAMETER_LIST, (settings, value) -> settings.SPACE_BEFORE_TYPE_PARAMETER_LIST = value);
        option(SPACE_BEFORE_COMMA, (settings, value) -> settings.SPACE_BEFORE_COMMA = value);
        option(SPACE_AFTER_COMMA, (settings, value) -> settings.SPACE_AFTER_COMMA = value);
        option(SPACE_BEFORE_SEMICOLON, (settings, value) -> settings.SPACE_BEFORE_SEMICOLON = value);
        option(SPACE_AFTER_SEMICOLON, (settings, value) -> settings.SPACE_AFTER_SEMICOLON = value);
        option(SPACE_AFTER_TYPE_CAST, (settings, value) -> settings.SPACE_AFTER_TYPE_CAST = value);
        option(KEEP_BLANK_LINES_IN_DECLARATIONS, (settings, value) -> settings.KEEP_BLANK_LINES_IN_DECLARATIONS = value);
        option(KEEP_BLANK_LINES_IN_CODE, (settings, value) -> settings.KEEP_BLANK_LINES_IN_CODE = value);
        option(KEEP_BLANK_LINES_BEFORE_RBRACE, (settings, value) -> settings.KEEP_BLANK_LINES_BEFORE_RBRACE = value);
        option(BLANK_LINES_BEFORE_PACKAGE, (settings, value) -> settings.BLANK_LINES_BEFORE_PACKAGE = value);
        option(BLANK_LINES_AFTER_PACKAGE, (settings, value) -> settings.BLANK_LINES_AFTER_PACKAGE = value);
        option(BLANK_LINES_BEFORE_IMPORTS, (settings, value) -> settings.BLANK_LINES_BEFORE_IMPORTS = value);
        option(BLANK_LINES_AFTER_IMPORTS, (settings, value) -> settings.BLANK_LINES_AFTER_IMPORTS = value);
        option(BLANK_LINES_AROUND_CLASS, (settings, value) -> settings.BLANK_LINES_AROUND_CLASS = value);
        option(BLANK_LINES_AFTER_CLASS_HEADER, (settings, value) -> settings.BLANK_LINES_AFTER_CLASS_HEADER = value);
        option(BLANK_LINES_BEFORE_CLASS_END, (settings, value) -> settings.BLANK_LINES_BEFORE_CLASS_END = value);
        option(BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER, (settings, value) -> settings.BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER = value);
        option(BLANK_LINES_AROUND_FIELD_IN_INTERFACE, (settings, value) -> settings.BLANK_LINES_AROUND_FIELD_IN_INTERFACE = value);
        option(BLANK_LINES_AROUND_FIELD, (settings, value) -> settings.BLANK_LINES_AROUND_FIELD = value);
        option(BLANK_LINES_AROUND_METHOD_IN_INTERFACE, (settings, value) -> settings.BLANK_LINES_AROUND_METHOD_IN_INTERFACE = value);
        option(BLANK_LINES_AROUND_METHOD, (settings, value) -> settings.BLANK_LINES_AROUND_METHOD = value);
        option(BLANK_LINES_BEFORE_METHOD_BODY, (settings, value) -> settings.BLANK_LINES_BEFORE_METHOD_BODY = value);
        option(KEEP_LINE_BREAKS, (settings, value) -> settings.KEEP_LINE_BREAKS = value);
        option(KEEP_FIRST_COLUMN_COMMENT, (settings, value) -> settings.KEEP_FIRST_COLUMN_COMMENT = value);
        option(KEEP_CONTROL_STATEMENT_IN_ONE_LINE, (settings, value) -> settings.KEEP_CONTROL_STATEMENT_IN_ONE_LINE = value);
        option(KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE, (settings, value) -> settings.KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE = value);
        option(KEEP_SIMPLE_BLOCKS_IN_ONE_LINE, (settings, value) -> settings.KEEP_SIMPLE_BLOCKS_IN_ONE_LINE = value);
        option(KEEP_SIMPLE_METHODS_IN_ONE_LINE, (settings, value) -> settings.KEEP_SIMPLE_METHODS_IN_ONE_LINE = value);
        option(KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE, (settings, value) -> settings.KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE = value);
        option(KEEP_SIMPLE_CLASSES_IN_ONE_LINE, (settings, value) -> settings.KEEP_SIMPLE_CLASSES_IN_ONE_LINE = value);
        option(WRAP_LONG_LINES, (settings, value) -> settings.WRAP_LONG_LINES = value);
        option(WRAP_COMMENTS, (settings, value) -> settings.WRAP_COMMENTS = value);
        option(CLASS_BRACE_STYLE, (settings, value) -> settings.CLASS_BRACE_STYLE = value.intValue());
        option(METHOD_BRACE_STYLE, (settings, value) -> settings.METHOD_BRACE_STYLE = value.intValue());
        option(LAMBDA_BRACE_STYLE, (settings, value) -> settings.LAMBDA_BRACE_STYLE = value.intValue());
        option(BRACE_STYLE, (settings, value) -> settings.BRACE_STYLE = value.intValue());
        option(EXTENDS_LIST_WRAP, (settings, value) -> settings.EXTENDS_LIST_WRAP = toInt(value));
        option(ALIGN_MULTILINE_EXTENDS_LIST, (settings, value) -> settings.ALIGN_MULTILINE_EXTENDS_LIST = value);
        option(EXTENDS_KEYWORD_WRAP, (settings, value) -> settings.EXTENDS_KEYWORD_WRAP = toInt(value));
        option(THROWS_LIST_WRAP, (settings, value) -> settings.THROWS_LIST_WRAP = toInt(value));
        option(ALIGN_MULTILINE_THROWS_LIST, (settings, value) -> settings.ALIGN_MULTILINE_THROWS_LIST = value);
        option(ALIGN_THROWS_KEYWORD, (settings, value) -> settings.ALIGN_THROWS_KEYWORD = value);
        option(THROWS_KEYWORD_WRAP, (settings, value) -> settings.THROWS_KEYWORD_WRAP = toInt(value));
        option(METHOD_PARAMETERS_WRAP, (settings, value) -> settings.METHOD_PARAMETERS_WRAP = toInt(value));
        option(ALIGN_MULTILINE_PARAMETERS, (settings, value) -> settings.ALIGN_MULTILINE_PARAMETERS = value);
        option(METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE, (settings, value) -> settings.METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE = value);
        option(METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE, (settings, value) -> settings.METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE = value);
        option(CALL_PARAMETERS_WRAP, (settings, value) -> settings.CALL_PARAMETERS_WRAP = toInt(value));
        option(ALIGN_MULTILINE_PARAMETERS_IN_CALLS, (settings, value) -> settings.ALIGN_MULTILINE_PARAMETERS_IN_CALLS = value);
        option(PREFER_PARAMETERS_WRAP, (settings, value) -> settings.PREFER_PARAMETERS_WRAP = value);
        option(CALL_PARAMETERS_LPAREN_ON_NEXT_LINE, (settings, value) -> settings.CALL_PARAMETERS_LPAREN_ON_NEXT_LINE = value);
        option(CALL_PARAMETERS_RPAREN_ON_NEXT_LINE, (settings, value) -> settings.CALL_PARAMETERS_RPAREN_ON_NEXT_LINE = value);
        option(ALIGN_MULTILINE_METHOD_BRACKETS, (settings, value) -> settings.ALIGN_MULTILINE_METHOD_BRACKETS = value);
        option(METHOD_CALL_CHAIN_WRAP, (settings, value) -> settings.METHOD_CALL_CHAIN_WRAP = toInt(value));
        option(WRAP_FIRST_METHOD_IN_CALL_CHAIN, (settings, value) -> settings.WRAP_FIRST_METHOD_IN_CALL_CHAIN = value);
        option(ALIGN_MULTILINE_CHAINED_METHODS, (settings, value) -> settings.ALIGN_MULTILINE_CHAINED_METHODS = value);
        option(IF_BRACE_FORCE, (settings, value) -> settings.IF_BRACE_FORCE = value.intValue());
        option(ELSE_ON_NEW_LINE, (settings, value) -> settings.ELSE_ON_NEW_LINE = value);
        option(SPECIAL_ELSE_IF_TREATMENT, (settings, value) -> settings.SPECIAL_ELSE_IF_TREATMENT = value);
        option(FOR_STATEMENT_WRAP, (settings, value) -> settings.FOR_STATEMENT_WRAP = toInt(value));
        option(ALIGN_MULTILINE_FOR, (settings, value) -> settings.ALIGN_MULTILINE_FOR = value);
        option(FOR_STATEMENT_LPAREN_ON_NEXT_LINE, (settings, value) -> settings.FOR_STATEMENT_LPAREN_ON_NEXT_LINE = value);
        option(FOR_STATEMENT_RPAREN_ON_NEXT_LINE, (settings, value) -> settings.FOR_STATEMENT_RPAREN_ON_NEXT_LINE = value);
        option(FOR_BRACE_FORCE, (settings, value) -> settings.FOR_BRACE_FORCE = value.intValue());
        option(WHILE_BRACE_FORCE, (settings, value) -> settings.WHILE_BRACE_FORCE = value.intValue());
        option(DOWHILE_BRACE_FORCE, (settings, value) -> settings.DOWHILE_BRACE_FORCE = value.intValue());
        option(WHILE_ON_NEW_LINE, (settings, value) -> settings.WHILE_ON_NEW_LINE = value);
        option(INDENT_CASE_FROM_SWITCH, (settings, value) -> settings.INDENT_CASE_FROM_SWITCH = value);
        option(INDENT_BREAK_FROM_CASE, (settings, value) -> settings.INDENT_BREAK_FROM_CASE = value);
        option(CASE_STATEMENT_ON_NEW_LINE, (settings, value) -> settings.CASE_STATEMENT_ON_NEW_LINE = value);
        option(RESOURCE_LIST_WRAP, (settings, value) -> settings.RESOURCE_LIST_WRAP = toInt(value));
        option(ALIGN_MULTILINE_RESOURCES, (settings, value) -> settings.ALIGN_MULTILINE_RESOURCES = value);
        option(RESOURCE_LIST_LPAREN_ON_NEXT_LINE, (settings, value) -> settings.RESOURCE_LIST_LPAREN_ON_NEXT_LINE = value);
        option(RESOURCE_LIST_RPAREN_ON_NEXT_LINE, (settings, value) -> settings.RESOURCE_LIST_RPAREN_ON_NEXT_LINE = value);
        option(CATCH_ON_NEW_LINE, (settings, value) -> settings.CATCH_ON_NEW_LINE = value);
        option(FINALLY_ON_NEW_LINE, (settings, value) -> settings.FINALLY_ON_NEW_LINE = value);
        option(BINARY_OPERATION_WRAP, (settings, value) -> settings.BINARY_OPERATION_WRAP = toInt(value));
        option(ALIGN_MULTILINE_BINARY_OPERATION, (settings, value) -> settings.ALIGN_MULTILINE_BINARY_OPERATION = value);
        option(BINARY_OPERATION_SIGN_ON_NEXT_LINE, (settings, value) -> settings.BINARY_OPERATION_SIGN_ON_NEXT_LINE = value);
        option(ALIGN_MULTILINE_PARENTHESIZED_EXPRESSION, (settings, value) -> settings.ALIGN_MULTILINE_PARENTHESIZED_EXPRESSION = value);
        option(PARENTHESES_EXPRESSION_LPAREN_WRAP, (settings, value) -> settings.PARENTHESES_EXPRESSION_LPAREN_WRAP = value);
        option(PARENTHESES_EXPRESSION_RPAREN_WRAP, (settings, value) -> settings.PARENTHESES_EXPRESSION_RPAREN_WRAP = value);
        option(ASSIGNMENT_WRAP, (settings, value) -> settings.ASSIGNMENT_WRAP = toInt(value));
        option(ALIGN_MULTILINE_ASSIGNMENT, (settings, value) -> settings.ALIGN_MULTILINE_ASSIGNMENT = value);
        option(PLACE_ASSIGNMENT_SIGN_ON_NEXT_LINE, (settings, value) -> settings.PLACE_ASSIGNMENT_SIGN_ON_NEXT_LINE = value);
        option(ALIGN_GROUP_FIELD_DECLARATIONS, (settings, value) -> settings.ALIGN_GROUP_FIELD_DECLARATIONS = value);
        option(ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS, (settings, value) -> settings.ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS = value);
        option(ALIGN_SUBSEQUENT_SIMPLE_METHODS, (settings, value) -> settings.ALIGN_SUBSEQUENT_SIMPLE_METHODS = value);
        option(TERNARY_OPERATION_WRAP, (settings, value) -> settings.TERNARY_OPERATION_WRAP = toInt(value));
        option(ALIGN_MULTILINE_TERNARY_OPERATION, (settings, value) -> settings.ALIGN_MULTILINE_TERNARY_OPERATION = value);
        option(TERNARY_OPERATION_SIGNS_ON_NEXT_LINE, (settings, value) -> settings.TERNARY_OPERATION_SIGNS_ON_NEXT_LINE = value);
        option(ARRAY_INITIALIZER_WRAP, (settings, value) -> settings.ARRAY_INITIALIZER_WRAP = toInt(value));
        option(
            ALIGN_MULTILINE_ARRAY_INITIALIZER_EXPRESSION,
            (settings, value) -> settings.ALIGN_MULTILINE_ARRAY_INITIALIZER_EXPRESSION = value
        );
        option(ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE, (settings, value) -> settings.ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE = value);
        option(ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE, (settings, value) -> settings.ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE = value);
        option(MODIFIER_LIST_WRAP, (settings, value) -> settings.MODIFIER_LIST_WRAP = value);
        option(ASSERT_STATEMENT_WRAP, (settings, value) -> settings.ASSERT_STATEMENT_WRAP = toInt(value));
        option(ASSERT_STATEMENT_COLON_ON_NEXT_LINE, (settings, value) -> settings.ASSERT_STATEMENT_COLON_ON_NEXT_LINE = value);
        option(ENUM_CONSTANTS_WRAP, (settings, value) -> settings.ENUM_CONSTANTS_WRAP = toInt(value));
        option(CLASS_ANNOTATION_WRAP, (settings, value) -> settings.CLASS_ANNOTATION_WRAP = toInt(value));
        option(METHOD_ANNOTATION_WRAP, (settings, value) -> settings.METHOD_ANNOTATION_WRAP = toInt(value));
        option(FIELD_ANNOTATION_WRAP, (settings, value) -> settings.FIELD_ANNOTATION_WRAP = toInt(value));
        option(PARAMETER_ANNOTATION_WRAP, (settings, value) -> settings.PARAMETER_ANNOTATION_WRAP = toInt(value));
        option(VARIABLE_ANNOTATION_WRAP, (settings, value) -> settings.VARIABLE_ANNOTATION_WRAP = toInt(value));
        option(LINE_COMMENT_AT_FIRST_COLUMN, (settings, value) -> settings.LINE_COMMENT_AT_FIRST_COLUMN = value);
        option(LINE_COMMENT_ADD_SPACE, (settings, value) -> settings.LINE_COMMENT_ADD_SPACE = value);
        option(BLOCK_COMMENT_AT_FIRST_COLUMN, (settings, value) -> settings.BLOCK_COMMENT_AT_FIRST_COLUMN = value);

        general(RIGHT_MARGIN, CodeStyleSettings::setDefaultRightMargin);
        general(WRAP_ON_TYPING, (settings, value) -> settings.WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN = value);
        option(FORCE_REARRANGE_MODE, (settings, value) -> settings.FORCE_REARRANGE_MODE = value);

        general(VISUAL_GUIDES, CodeStyleSettings::setDefaultSoftMargins);
        general(GeneralCodeStyle.FORMATTER_TAGS_ENABLED, (settings, value) -> settings.FORMATTER_TAGS_ENABLED = value);
        general(GeneralCodeStyle.FORMATTER_ON_TAG, (settings, value) -> settings.FORMATTER_ON_TAG = value);
        general(GeneralCodeStyle.FORMATTER_OFF_TAG, (settings, value) -> settings.FORMATTER_OFF_TAG = value);
        general(GeneralCodeStyle.FORMATTER_TAGS_ACCEPT_REGEXP, (settings, value) -> settings.FORMATTER_TAGS_ACCEPT_REGEXP = value);
        general(GeneralCodeStyle.FORMATTER_ENABLED, (settings, value) -> settings.getExcludedFiles()
            .setDescriptors(value ? List.of() : List.of(new AnyFileDescriptor())));
    }

    private static <T> void indent(CodeStyleProperty<T> property, BiConsumer<IndentOptions, T> setter) {
        INDENTS.add(new Option<>(property, setter));
    }

    private static <T> void option(CodeStyleProperty<T> property, BiConsumer<CommonCodeStyleSettings, T> setter) {
        OPTIONS.add(new Option<>(property, setter));
    }

    private static <T> void general(CodeStyleProperty<T> property, BiConsumer<CodeStyleSettings, T> setter) {
        GENERAL.add(new Option<>(property, setter));
    }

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
            INDENTS.forEach(option -> option.apply(values, indents));
        }
        OPTIONS.forEach(option -> option.apply(values, settings));

        // the old settings look up the general value themselves when there is none
        Integer rightMargin = values.getOwn(RIGHT_MARGIN);
        settings.RIGHT_MARGIN = rightMargin == null ? -1 : rightMargin;
        settings.WRAP_ON_TYPING = toWrapOnTyping(values.getOwn(WRAP_ON_TYPING)).intValue;
        List<Integer> visualGuides = values.getOwn(VISUAL_GUIDES);
        settings.setVisualGuides(visualGuides == null ? List.of() : visualGuides);
    }

    /**
     * Writes what is changed for a file into the settings of a language which is not described yet.
     */
    public static void apply(CodeStyleFileLayer layer, CommonCodeStyleSettings settings) {
        Language language = settings.getLanguage();
        IndentOptions indents = settings.getIndentOptions();
        if (indents != null) {
            INDENTS.forEach(option -> option.apply(layer, language, indents));
        }
        OPTIONS.forEach(option -> option.apply(layer, language, settings));

        Integer rightMargin = layer.get(language, RIGHT_MARGIN);
        if (rightMargin != null) {
            settings.RIGHT_MARGIN = rightMargin;
        }
        Boolean wrapOnTyping = layer.get(language, WRAP_ON_TYPING);
        if (wrapOnTyping != null) {
            settings.WRAP_ON_TYPING = toWrapOnTyping(wrapOnTyping).intValue;
        }
        List<Integer> visualGuides = layer.get(language, VISUAL_GUIDES);
        if (visualGuides != null) {
            settings.setVisualGuides(visualGuides);
        }
    }

    /**
     * Writes what is changed for a file into indents which do not belong to a language.
     */
    public static void apply(CodeStyleFileLayer layer, IndentOptions indents) {
        INDENTS.forEach(option -> option.apply(layer, null, indents));
    }

    public static void applyGeneral(CodeStyleFileLayer layer, CodeStyleSettings settings) {
        GENERAL.forEach(option -> option.apply(layer, null, settings));
        settings.setFormatterOnPattern(null);
        settings.setFormatterOffPattern(null);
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
        if (property == GeneralCodeStyle.VISUAL_GUIDES) {
            return (T) settings.getDefaultSoftMargins();
        }
        if (property == GeneralCodeStyle.FORMATTER_TAGS_ENABLED) {
            return (T) Boolean.valueOf(settings.FORMATTER_TAGS_ENABLED);
        }
        if (property == GeneralCodeStyle.FORMATTER_ON_TAG) {
            return (T) settings.FORMATTER_ON_TAG;
        }
        if (property == GeneralCodeStyle.FORMATTER_OFF_TAG) {
            return (T) settings.FORMATTER_OFF_TAG;
        }
        if (property == GeneralCodeStyle.FORMATTER_TAGS_ACCEPT_REGEXP) {
            return (T) Boolean.valueOf(settings.FORMATTER_TAGS_ACCEPT_REGEXP);
        }
        return property.getDefaultValue();
    }
}
