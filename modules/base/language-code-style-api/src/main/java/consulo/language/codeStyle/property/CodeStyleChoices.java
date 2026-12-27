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

import consulo.language.codeStyle.BraceStyle;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.ForceBraces;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.localize.CodeStyleLocalize;

import java.util.List;

/**
 * Values which properties of many languages share.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStyleChoices {
    public static final List<CodeStyleChoice<WrapType>> WRAP = List.of(
        new CodeStyleChoice<>(WrapType.NONE, "off", CodeStyleLocalize.wrappingDoNotWrap(), List.of("0")),
        new CodeStyleChoice<>(WrapType.NORMAL, "normal", CodeStyleLocalize.wrappingWrapIfLong(), List.of("1")),
        new CodeStyleChoice<>(WrapType.CHOP_DOWN_IF_LONG, "on_every_item", CodeStyleLocalize.wrappingChopDownIfLong(), List.of("5", "4")),
        new CodeStyleChoice<>(WrapType.ALWAYS, "split_into_lines", CodeStyleLocalize.wrappingWrapAlways(), List.of("2"))
    );

    /**
     * For something which is there once, so there is nothing to chop down.
     */
    public static final List<CodeStyleChoice<WrapType>> WRAP_SINGLE =
        WRAP.stream().filter(choice -> choice.value() != WrapType.CHOP_DOWN_IF_LONG).toList();

    public static final List<CodeStyleChoice<BraceStyle>> BRACE_PLACEMENT = List.of(
        new CodeStyleChoice<>(
            BraceStyle.EndOfLine,
            "end_of_line",
            CodeStyleLocalize.wrappingBracePlacementEndOfLine(),
            List.of("1")
        ),
        new CodeStyleChoice<>(
            BraceStyle.NextLineIfWrapped,
            "next_line_if_wrapped",
            CodeStyleLocalize.wrappingBracePlacementNextLineIfWrapped(),
            List.of("5")
        ),
        new CodeStyleChoice<>(
            BraceStyle.NextLine,
            "next_line",
            CodeStyleLocalize.wrappingBracePlacementNextLine(),
            List.of("2")
        ),
        new CodeStyleChoice<>(
            BraceStyle.NextLineShifted,
            "whitesmiths",
            CodeStyleLocalize.wrappingBracePlacementNextLineShifted(),
            List.of("3")
        ),
        new CodeStyleChoice<>(
            BraceStyle.NextLineEachShifted,
            "gnu",
            CodeStyleLocalize.wrappingBracePlacementNextLineEachShifted(),
            List.of("4")
        )
    );

    public static final List<CodeStyleChoice<ForceBraces>> FORCE_BRACES = List.of(
        new CodeStyleChoice<>(ForceBraces.Never, "never", CodeStyleLocalize.wrappingForceBracesDoNotForce(), List.of("0")),
        new CodeStyleChoice<>(ForceBraces.IfMultiline, "if_multiline", CodeStyleLocalize.wrappingForceBracesWhenMultiline(), List.of("1")),
        new CodeStyleChoice<>(ForceBraces.Always, "always", CodeStyleLocalize.wrappingForceBracesAlways(), List.of("3"))
    );

    static final List<CodeStyleChoice<Integer>> FORCE_REARRANGE = List.of(
        new CodeStyleChoice<>(
            CommonCodeStyleSettings.REARRANGE_ACCORDIND_TO_DIALOG,
            "0",
            CodeStyleLocalize.arrangementSettingsAdditionalForceRearrangeAccordingToDialog(),
            List.of()
        ),
        new CodeStyleChoice<>(
            CommonCodeStyleSettings.REARRANGE_ALWAYS,
            "1",
            CodeStyleLocalize.arrangementSettingsAdditionalForceRearrangeAlways(),
            List.of()
        ),
        new CodeStyleChoice<>(
            CommonCodeStyleSettings.REARRANGE_NEVER,
            "2",
            CodeStyleLocalize.arrangementSettingsAdditionalForceRearrangeNever(),
            List.of()
        )
    );

    private CodeStyleChoices() {
    }
}
