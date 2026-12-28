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
package consulo.language.editor.impl.internal.template.setting;

import consulo.language.ast.IElementType;
import consulo.language.editor.impl.internal.template.TemplateImpl;
import consulo.language.editor.impl.internal.template.TemplateImplUtil;
import consulo.language.editor.impl.internal.template.TemplateTextLexer;
import consulo.language.editor.impl.internal.template.TemplateTokenType;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.Variable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the variables of a template in step with its text.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class LiveTemplateVariables {
    private LiveTemplateVariables() {
    }

    static List<Variable> parse(CharSequence text) {
        List<Variable> variables = new ArrayList<>();
        TemplateImplUtil.parseVariables(text, variables, Template.INTERNAL_VARS_SET);
        return variables;
    }

    /**
     * The variables of the text. The current ones keep their order and their expressions, as the user may have sorted them.
     *
     * @param known the variables which were there before. Half of a variable is not a variable while it is typed, and what was set for it
     *              must not be lost with the first key.
     */
    static List<Variable> update(CharSequence text, List<Variable> current, Map<String, Variable> known) {
        List<Variable> variables = parse(text);

        Map<String, Variable> parsed = new LinkedHashMap<>();
        variables.forEach(variable -> parsed.put(variable.getName(), variable));

        Map<String, Variable> kept = new LinkedHashMap<>();
        for (Variable variable : current) {
            if (parsed.containsKey(variable.getName())) {
                kept.put(variable.getName(), variable);
            }
        }

        Iterator<Variable> keptInOrder = kept.values().iterator();
        for (int i = 0; i < variables.size(); i++) {
            String name = variables.get(i).getName();
            if (kept.containsKey(name)) {
                variables.set(i, keptInOrder.next());
            }
            else {
                variables.set(i, known.getOrDefault(name, variables.get(i)));
            }
        }
        return variables;
    }

    /**
     * Gives the variables of the text other names. All at once, so two of them can swap theirs.
     */
    static String rename(String text, Map<String, String> newNames) {
        StringBuilder result = new StringBuilder();
        TemplateTextLexer lexer = new TemplateTextLexer();
        lexer.start(text);
        for (IElementType type = lexer.getTokenType(); type != null; type = lexer.getTokenType()) {
            String token = text.substring(lexer.getTokenStart(), lexer.getTokenEnd());
            if (type == TemplateTokenType.VARIABLE) {
                String name = token.substring(1, token.length() - 1);
                token = "$" + newNames.getOrDefault(name, name) + "$";
            }
            result.append(token);
            lexer.advance();
        }
        return result.toString();
    }

    static void set(TemplateImpl template, List<Variable> variables) {
        List<Variable> copy = List.copyOf(variables);
        template.removeAllParsed();
        for (Variable variable : copy) {
            template.addVariable(
                variable.getName(),
                variable.getExpressionString(),
                variable.getDefaultValueString(),
                variable.isAlwaysStopAt()
            );
        }
    }
}
