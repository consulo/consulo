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
package consulo.sandboxPlugin.lang.codeStyle;

import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.codeStyle.property.CodeStyleChoices;
import consulo.language.codeStyle.property.CodeStylePageType;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStylePropertyGroup;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.sandboxPlugin.localize.SandLocalize;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
public final class SandCodeStyle {
    public static final CodeStylePropertyGroup GROUP = CodeStylePropertyGroup.create("SandCodeStyleSettings");

    public static final CodeStylePageType DIRECTIVES = new CodeStylePageType("sand.directives", SandLocalize.codeStylePageDirectives());

    /**
     * As the indent when it is not set.
     */
    public static final CodeStyleProperty<Integer> STRING_INDENT_SIZE = GROUP.integer("STRING_INDENT_SIZE", 0, 32)
        .title(SandLocalize.codeStyleStringIndent())
        .inherits(StandardCodeStyle.INDENT_SIZE)
        .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_DEFINITION = GROUP.integer("BLANK_LINES_AROUND_DEFINITION", 0, 10)
        .title(SandLocalize.codeStyleBlankLinesAroundDefinition())
        .section(CodeStyleLocalize.titleMinimumBlankLines())
        .inherits(StandardCodeStyle.BLANK_LINES_AROUND_CLASS)
        .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_DIRECTIVES = GROUP.integer("BLANK_LINES_AROUND_DIRECTIVES", 0, 10)
        .title(SandLocalize.codeStyleBlankLinesAroundDirectives())
        .section(CodeStyleLocalize.titleMinimumBlankLines())
        .build();

    public static final CodeStyleProperty<WrapType> STRINGS_WRAP = GROUP.choice("STRINGS_WRAP", CodeStyleChoices.WRAP)
        .title(SandLocalize.codeStyleStrings())
        .section(SandLocalize.codeStyleStrings())
        .defaultValue(WrapType.CHOP_DOWN_IF_LONG)
        .build();

    private SandCodeStyle() {
    }
}
