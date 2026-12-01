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

import consulo.language.editor.template.Template;

import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Writes a live template as a snippet of the protocol: a variable becomes a tab stop, the same variable the same
 * tab stop wherever it occurs, and the end of the template the final caret position. The default of a variable is
 * taken over when it is a plain text or number; one that has to be computed is left as the name of the variable,
 * unless it is computed from another variable, which it then follows.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class LspSnippets {
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");

    public static String toSnippet(Template template) {
        template.parseSegments();

        String text = template.getTemplateText();
        Map<String, Integer> tabStops = new LinkedHashMap<>();
        StringBuilder snippet = new StringBuilder();

        int position = 0;
        int segmentCount = template.getSegmentsCount();
        for (int i = 0; i < segmentCount; i++) {
            int offset = Math.min(template.getSegmentOffset(i), text.length());
            if (offset > position) {
                appendEscaped(snippet, text.substring(position, offset));
                position = offset;
            }

            String name = template.getSegmentName(i);
            if (Template.END.equals(name)) {
                snippet.append("$0");
            }
            else if (Template.SELECTION.equals(name)) {
                snippet.append("$TM_SELECTED_TEXT");
            }
            else if (!Template.INTERNAL_VARS_SET.contains(name)) {
                Integer known = tabStops.get(name);
                if (known == null) {
                    known = mirrored(template, name, tabStops);
                }

                if (known != null) {
                    snippet.append('$').append(known);
                }
                else {
                    int tabStop = tabStops.size() + 1;
                    tabStops.put(name, tabStop);

                    String placeholder = placeholder(template, name);
                    if (placeholder.isEmpty()) {
                        snippet.append('$').append(tabStop);
                    }
                    else {
                        snippet.append("${").append(tabStop).append(':');
                        appendEscaped(snippet, placeholder);
                        snippet.append('}');
                    }
                }
            }
        }

        if (position < text.length()) {
            appendEscaped(snippet, text.substring(position));
        }
        return snippet.toString();
    }

    /**
     * A variable whose value is computed from another one follows that one: it gets the same tab stop, so it is
     * filled as the other is typed.
     */
    private static @Nullable Integer mirrored(Template template, String name, Map<String, Integer> tabStops) {
        int index = indexOf(template, name);
        if (index < 0) {
            return null;
        }

        String expression = template.getExpressionStringAt(index);
        if (expression == null || expression.isEmpty()) {
            return null;
        }

        for (Map.Entry<String, Integer> entry : tabStops.entrySet()) {
            if (Pattern.compile("\\b" + Pattern.quote(entry.getKey()) + "\\b").matcher(expression).find()) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String placeholder(Template template, String name) {
        int index = indexOf(template, name);
        if (index < 0) {
            return name;
        }

        String defaultValue = template.getDefaultValueStringAt(index);
        if (defaultValue == null || defaultValue.isEmpty()) {
            return name;
        }
        if (defaultValue.length() >= 2 && defaultValue.startsWith("\"") && defaultValue.endsWith("\"")) {
            return defaultValue.substring(1, defaultValue.length() - 1);
        }
        if (NUMBER.matcher(defaultValue).matches()) {
            return defaultValue;
        }
        return name;
    }

    private static int indexOf(Template template, String name) {
        int variableCount = template.getVariableCount();
        for (int i = 0; i < variableCount; i++) {
            if (name.equals(template.getVariableNameAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static void appendEscaped(StringBuilder builder, String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '$' || c == '}' || c == '\\') {
                builder.append('\\');
            }
            builder.append(c);
        }
    }

    private LspSnippets() {
    }
}
