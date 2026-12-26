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
package consulo.sandboxPlugin.lang.format;

import consulo.language.codeStyle.BraceStyle;
import consulo.language.codeStyle.Indent;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.sandboxPlugin.lang.codeStyle.SandCodeStyle;

/**
 * The code style of a file, asked once and not for every block.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
record SandFormatOptions(
    int indent,
    int stringIndent,
    boolean spaceBeforeBrace,
    boolean spaceWithinBraces,
    boolean spaceBeforeColon,
    boolean spaceAfterColon,
    int keepBlankLines,
    int blankLinesAroundClass,
    int blankLinesAroundDefinition,
    int blankLinesAroundDirectives,
    boolean keepLineBreaks,
    WrapType stringsWrap,
    BraceStyle braceStyle
) {
    static SandFormatOptions of(CodeStyleValues values) {
        return new SandFormatOptions(
            values.get(StandardCodeStyle.INDENT_SIZE),
            values.get(SandCodeStyle.STRING_INDENT_SIZE),
            values.get(StandardCodeStyle.SPACE_BEFORE_CLASS_LBRACE),
            values.get(StandardCodeStyle.SPACE_WITHIN_BRACES),
            values.get(StandardCodeStyle.SPACE_BEFORE_COLON),
            values.get(StandardCodeStyle.SPACE_AFTER_COLON),
            values.get(StandardCodeStyle.KEEP_BLANK_LINES_IN_DECLARATIONS),
            values.get(StandardCodeStyle.BLANK_LINES_AROUND_CLASS),
            values.get(SandCodeStyle.BLANK_LINES_AROUND_DEFINITION),
            values.get(SandCodeStyle.BLANK_LINES_AROUND_DIRECTIVES),
            values.get(StandardCodeStyle.KEEP_LINE_BREAKS),
            values.get(SandCodeStyle.STRINGS_WRAP),
            values.get(StandardCodeStyle.CLASS_BRACE_STYLE)
        );
    }

    int braceIndent() {
        return braceStyle == BraceStyle.NextLineShifted || braceStyle == BraceStyle.NextLineEachShifted ? indent : 0;
    }

    Indent contentIndent() {
        if (braceStyle != BraceStyle.NextLineEachShifted && stringIndent == indent) {
            // the indent of the file, which may have been found out from its text
            return Indent.getNormalIndent();
        }
        return Indent.getSpaceIndent(braceStyle == BraceStyle.NextLineEachShifted ? indent + stringIndent : stringIndent);
    }
}
