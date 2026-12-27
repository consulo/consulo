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
package consulo.colorScheme.impl.internal;

import com.dslplatform.json.CompiledJson;
import com.dslplatform.json.JsonAttribute;
import consulo.colorScheme.internal.TextAttributesState;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

/**
 * A color scheme as it is saved: what is different from its parent, which is a bundled scheme.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@CompiledJson
public class ColorSchemeState {
    @JsonAttribute(index = 10)
    public @Nullable String name;

    @JsonAttribute(index = 11)
    public @Nullable String parent;

    @JsonAttribute(index = 12)
    public @Nullable FontState editorFont;

    @JsonAttribute(index = 13)
    public @Nullable FontState consoleFont;

    /**
     * Name of a {@link consulo.colorScheme.FontSize}.
     */
    @JsonAttribute(index = 14)
    public @Nullable String quickDocSize;

    /**
     * Name of the key -> its color, an empty text if there has to be none.
     */
    @JsonAttribute(index = 15)
    public @Nullable Map<String, String> colors;

    @JsonAttribute(index = 16)
    public @Nullable Map<String, TextAttributesState> attributes;

    @Override
    public boolean equals(@Nullable Object o) {
        return o == this
            || o instanceof ColorSchemeState that
            && Objects.equals(name, that.name)
            && Objects.equals(parent, that.parent)
            && Objects.equals(editorFont, that.editorFont)
            && Objects.equals(consoleFont, that.consoleFont)
            && Objects.equals(quickDocSize, that.quickDocSize)
            && Objects.equals(colors, that.colors)
            && Objects.equals(attributes, that.attributes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, parent, editorFont, consoleFont, quickDocSize, colors, attributes);
    }
}
