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

import consulo.annotation.component.ExtensionImpl;
import consulo.application.localize.ApplicationLocalize;
import consulo.language.Language;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.LanguageCodeStyleProvider;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.codeStyle.property.StandardCodeStylePages;
import consulo.language.codeStyle.property.StandardIndents;
import consulo.sandboxPlugin.lang.Sand2FileType;
import consulo.sandboxPlugin.lang.SandFileType;
import consulo.sandboxPlugin.lang.SandLanguage;
import consulo.sandboxPlugin.localize.SandLocalize;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
@ExtensionImpl
public class SandCodeStyleProvider implements LanguageCodeStyleProvider {
    @Override
    public Language getLanguage() {
        return SandLanguage.INSTANCE;
    }

    @Override
    public void describe(CodeStyleDescription description) {
        description.group(SandCodeStyle.GROUP);

        description.defaults()
            .set(StandardCodeStyle.SPACE_WITHIN_BRACES, true)
            .set(StandardCodeStyle.KEEP_BLANK_LINES_IN_DECLARATIONS, 1);

        description.indents(StandardIndents.SMART)
            .add(SandCodeStyle.STRING_INDENT_SIZE);
        description.page(StandardCodeStylePages.INDENTS)
            .sample(SandLocalize.codestyleIndents(), SandFileType.INSTANCE);

        description.page(StandardCodeStylePages.SPACES)
            .sample(SandLocalize.codestyleSpaces(), SandFileType.INSTANCE)
            .section(CodeStyleLocalize.groupSpacesBeforeLeftBrace())
            .add(StandardCodeStyle.SPACE_BEFORE_CLASS_LBRACE)
            .section(CodeStyleLocalize.groupSpacesWithin())
            .add(StandardCodeStyle.SPACE_WITHIN_BRACES)
            .section(SandLocalize.codeStyleSectionColon())
            .add(StandardCodeStyle.SPACE_BEFORE_COLON)
            .add(StandardCodeStyle.SPACE_AFTER_COLON);

        description.page(StandardCodeStylePages.BLANK_LINES)
            .sample(SandLocalize.codestyleBlanklines(), Sand2FileType.INSTANCE)
            .section(CodeStyleLocalize.titleKeepBlankLines())
            .add(StandardCodeStyle.KEEP_BLANK_LINES_IN_DECLARATIONS)
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .add(StandardCodeStyle.BLANK_LINES_AROUND_CLASS)
            .add(SandCodeStyle.BLANK_LINES_AROUND_DEFINITION);

        description.page(StandardCodeStylePages.WRAPPING)
            .sample(SandLocalize.codestyleWrapping(), SandFileType.INSTANCE)
            .sampleRightMargin(40)
            .section(ApplicationLocalize.titleGeneral())
            .add(StandardCodeStyle.RIGHT_MARGIN)
            .add(StandardCodeStyle.WRAP_ON_TYPING)
            .section(CodeStyleLocalize.wrappingKeepWhenReformatting())
            .add(StandardCodeStyle.KEEP_LINE_BREAKS)
            .section(CodeStyleLocalize.wrappingAndBraces())
            .add(SandCodeStyle.STRINGS_WRAP)
            .add(StandardCodeStyle.CLASS_BRACE_STYLE);

        description.page(SandCodeStyle.DIRECTIVES)
            .sample(SandLocalize.codestyleDirectives(), SandFileType.INSTANCE)
            .section(CodeStyleLocalize.titleMinimumBlankLines())
            .add(SandCodeStyle.BLANK_LINES_AROUND_DIRECTIVES);
    }
}
