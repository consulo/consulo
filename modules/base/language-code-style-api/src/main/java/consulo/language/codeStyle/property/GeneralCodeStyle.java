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

import consulo.application.localize.ApplicationLocalize;
import consulo.language.codeStyle.CodeStyleConstraints;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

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

    /**
     * Columns of the vertical lines, sorted.
     */
    public static final CodeStyleProperty<List<Integer>> VISUAL_GUIDES = visualGuides(GROUP).build();

    public static final CodeStyleProperty<Boolean> FORMATTER_TAGS_ENABLED = GROUP.bool("FORMATTER_TAGS_ENABLED").build();

    public static final CodeStyleProperty<String> FORMATTER_ON_TAG = GROUP.string("FORMATTER_ON_TAG")
        .defaultValue("@formatter:on")
        .build();

    public static final CodeStyleProperty<String> FORMATTER_OFF_TAG = GROUP.string("FORMATTER_OFF_TAG")
        .defaultValue("@formatter:off")
        .build();

    public static final CodeStyleProperty<Boolean> FORMATTER_TAGS_ACCEPT_REGEXP = GROUP.bool("FORMATTER_TAGS_ACCEPT_REGEXP").build();

    /**
     * Only for a single file, a scheme has a list of excluded files.
     */
    public static final CodeStyleProperty<Boolean> FORMATTER_ENABLED = GROUP.bool("FORMATTER_ENABLED").defaultValue(true).build();

    private GeneralCodeStyle() {
    }

    static CodeStyleProperty.Builder<List<Integer>> visualGuides(CodeStylePropertyGroup group) {
        return group.<List<Integer>>value(
                "SOFT_MARGINS",
                List.of(),
                GeneralCodeStyle::parseColumns,
                columns -> columns.stream().map(String::valueOf).collect(Collectors.joining(","))
            )
            .title(ApplicationLocalize.settingsCodeStyleVisualGuides())
            .input(
                columns -> columns.stream().allMatch(column -> column <= CodeStyleConstraints.MAX_RIGHT_MARGIN),
                ApplicationLocalize.settingsCodeStyleGeneralVisualGuidesInvalid(String.valueOf(CodeStyleConstraints.MAX_RIGHT_MARGIN))
            )
            .externalName("visual_guides");
    }

    private static @Nullable List<Integer> parseColumns(String text) {
        List<Integer> columns = new ArrayList<>();
        for (String part : text.split(",")) {
            String column = part.trim();
            if (column.isEmpty()) {
                continue;
            }
            try {
                columns.add(Integer.valueOf(column));
            }
            catch (NumberFormatException e) {
                return null;
            }
        }
        return columns.stream().filter(column -> column >= 0).sorted().toList();
    }
}
