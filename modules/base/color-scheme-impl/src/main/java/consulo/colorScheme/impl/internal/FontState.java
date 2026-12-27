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
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * The font of the editor or of the console. What is missing is taken from the parent scheme.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@CompiledJson(objectFormatPolicy = CompiledJson.ObjectFormatPolicy.MINIMAL)
public class FontState {
    /**
     * @param size {@code null} for the size of the family before
     */
    @CompiledJson(objectFormatPolicy = CompiledJson.ObjectFormatPolicy.MINIMAL)
    public record Family(@JsonAttribute(index = 1) String name, @JsonAttribute(index = 2) @Nullable Integer size) {
    }

    /**
     * The first one is used, the others for the characters it does not have.
     */
    @JsonAttribute(index = 10)
    public @Nullable List<Family> families;

    @JsonAttribute(index = 11)
    public @Nullable Float lineSpacing;

    @JsonAttribute(index = 12)
    public @Nullable Boolean ligatures;

    boolean isEmpty() {
        return families == null && lineSpacing == null && ligatures == null;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o == this
            || o instanceof FontState that
            && Objects.equals(families, that.families)
            && Objects.equals(lineSpacing, that.lineSpacing)
            && Objects.equals(ligatures, that.ligatures);
    }

    @Override
    public int hashCode() {
        return Objects.hash(families, lineSpacing, ligatures);
    }
}
