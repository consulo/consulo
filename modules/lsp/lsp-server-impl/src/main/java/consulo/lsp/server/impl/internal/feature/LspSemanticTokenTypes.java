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
package consulo.lsp.server.impl.internal.feature;

import consulo.codeEditor.DefaultLanguageHighlighterColors;
import consulo.colorScheme.TextAttributesKey;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The token types the server reports, and which of them a colour key of a language stands for. A language key is
 * matched through its chain of fallback keys, so a plugin gets a token type by inheriting from a platform key.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspSemanticTokenTypes {
    public static final int NONE = -1;

    private static final List<String> TYPES = new ArrayList<>();
    private static final Map<TextAttributesKey, Integer> KEY_TO_TYPE = new HashMap<>();

    static {
        register(
            "keyword",
            DefaultLanguageHighlighterColors.KEYWORD
        );
        register(
            "string",
            DefaultLanguageHighlighterColors.STRING,
            DefaultLanguageHighlighterColors.VALID_STRING_ESCAPE,
            DefaultLanguageHighlighterColors.INVALID_STRING_ESCAPE
        );
        register(
            "number",
            DefaultLanguageHighlighterColors.NUMBER
        );
        register(
            "comment",
            DefaultLanguageHighlighterColors.LINE_COMMENT,
            DefaultLanguageHighlighterColors.BLOCK_COMMENT,
            DefaultLanguageHighlighterColors.DOC_COMMENT,
            DefaultLanguageHighlighterColors.DOC_COMMENT_MARKUP,
            DefaultLanguageHighlighterColors.DOC_COMMENT_TAG,
            DefaultLanguageHighlighterColors.DOC_COMMENT_TAG_VALUE
        );
        register(
            "operator",
            DefaultLanguageHighlighterColors.OPERATION_SIGN
        );
        register(
            "variable",
            DefaultLanguageHighlighterColors.IDENTIFIER,
            DefaultLanguageHighlighterColors.LOCAL_VARIABLE,
            DefaultLanguageHighlighterColors.GLOBAL_VARIABLE,
            DefaultLanguageHighlighterColors.CONSTANT
        );
        register(
            "function",
            DefaultLanguageHighlighterColors.FUNCTION_DECLARATION,
            DefaultLanguageHighlighterColors.FUNCTION_CALL
        );
        register(
            "method",
            DefaultLanguageHighlighterColors.INSTANCE_METHOD,
            DefaultLanguageHighlighterColors.STATIC_METHOD
        );
        register(
            "parameter",
            DefaultLanguageHighlighterColors.PARAMETER
        );
        register(
            "class",
            DefaultLanguageHighlighterColors.CLASS_NAME,
            DefaultLanguageHighlighterColors.CLASS_REFERENCE
        );
        register(
            "interface",
            DefaultLanguageHighlighterColors.INTERFACE_NAME
        );
        register(
            "type",
            DefaultLanguageHighlighterColors.TYPE_ALIAS_NAME
        );
        register(
            "property",
            DefaultLanguageHighlighterColors.INSTANCE_FIELD,
            DefaultLanguageHighlighterColors.STATIC_FIELD,
            DefaultLanguageHighlighterColors.MARKUP_ATTRIBUTE
        );
        register(
            "macro",
            DefaultLanguageHighlighterColors.MACRO_KEYWORD
        );
        register(
            "decorator",
            DefaultLanguageHighlighterColors.METADATA
        );
        register(
            "enumMember",
            DefaultLanguageHighlighterColors.MARKUP_ENTITY,
            DefaultLanguageHighlighterColors.PREDEFINED_SYMBOL
        );
    }

    public static List<String> getTypes() {
        return List.copyOf(TYPES);
    }

    public static int find(TextAttributesKey[] keys) {
        for (int i = keys.length - 1; i >= 0; i--) {
            TextAttributesKey key = keys[i];
            while (key != null) {
                Integer type = KEY_TO_TYPE.get(key);
                if (type != null) {
                    return type;
                }
                key = key.getFallbackAttributeKey();
            }
        }
        return NONE;
    }

    private static void register(String type, TextAttributesKey... keys) {
        int index = TYPES.size();
        TYPES.add(type);
        for (TextAttributesKey key : keys) {
            KEY_TO_TYPE.put(key, index);
        }
    }

    private LspSemanticTokenTypes() {
    }
}
