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

import consulo.language.codeStyle.DocCommentSettings;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;

import java.util.List;

/**
 * @param keepEmptyTags every kind of an empty tag has its own option
 * @author VISTALL
 * @since 2026-12-27
 */
public record PropertyDocCommentSettings(
    CodeStyleValues values,
    CodeStyleProperty<Boolean> formattingEnabled,
    CodeStyleProperty<Boolean> leadingAsterisk,
    List<CodeStyleProperty<Boolean>> keepEmptyTags
) implements DocCommentSettings {
    @Override
    public boolean isDocFormattingEnabled() {
        return values.get(formattingEnabled);
    }

    @Override
    public void setDocFormattingEnabled(boolean enabled) {
        change(formattingEnabled, enabled);
    }

    @Override
    public boolean isLeadingAsteriskEnabled() {
        return values.get(leadingAsterisk);
    }

    @Override
    public boolean isRemoveEmptyTags() {
        return keepEmptyTags.stream().anyMatch(property -> !values.get(property));
    }

    @Override
    public void setRemoveEmptyTags(boolean removeEmptyTags) {
        keepEmptyTags.forEach(property -> change(property, !removeEmptyTags));
    }

    /**
     * The settings of a scheme are used by others at the same time and are saved, so they stay as they are.
     */
    private void change(CodeStyleProperty<Boolean> property, boolean value) {
        values.override(property, null);
        if (values.get(property) != value) {
            values.override(property, value);
        }
    }
}
