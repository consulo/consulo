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
package consulo.language.editor.impl.internal.inspection.state;

import com.dslplatform.json.CompiledJson;
import com.dslplatform.json.JsonAttribute;
import consulo.colorScheme.internal.TextAttributesState;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * A severity the user made.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@CompiledJson(objectFormatPolicy = CompiledJson.ObjectFormatPolicy.MINIMAL)
public class SeverityState {
    @JsonAttribute(index = 10)
    public @Nullable String name;

    /**
     * The one of the errors is 400, of the warnings 300.
     */
    @JsonAttribute(index = 11)
    public @Nullable Integer value;

    /**
     * Name of the text attributes key, missing if it is the same as {@link #name}.
     */
    @JsonAttribute(index = 12)
    public @Nullable String key;

    /**
     * Color of the icon.
     */
    @JsonAttribute(index = 13)
    public @Nullable String color;

    @JsonAttribute(index = 14)
    public @Nullable TextAttributesState attributes;

    @Override
    public boolean equals(@Nullable Object o) {
        return o == this
            || o instanceof SeverityState that
            && Objects.equals(name, that.name)
            && Objects.equals(value, that.value)
            && Objects.equals(key, that.key)
            && Objects.equals(color, that.color)
            && Objects.equals(attributes, that.attributes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, value, key, color, attributes);
    }
}
