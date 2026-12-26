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

import consulo.language.codeStyle.CodeStyleConstraints;
import consulo.language.codeStyle.localize.CodeStyleLocalize;

/**
 * Options which do not belong to a language.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class GeneralCodeStyle {
    public static final CodeStylePropertyGroup GROUP = CodeStylePropertyGroup.create("General");

    public static final CodeStyleProperty<Integer> RIGHT_MARGIN = GROUP.integer("RIGHT_MARGIN", 1, CodeStyleConstraints.MAX_RIGHT_MARGIN)
        .title(CodeStyleLocalize.editboxRightMarginColumns())
        .defaultValue(120)
        .externalName("max_line_length")
        .build();

    public static final CodeStyleProperty<Boolean> WRAP_ON_TYPING = GROUP.bool("WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN")
        .title(CodeStyleLocalize.wrappingWrapOnTyping())
        .externalName("wrap_on_typing")
        .build();

    private GeneralCodeStyle() {
    }
}
