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

import com.dslplatform.json.JsonAttribute;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

/**
 * What an inspection is set to, everywhere or in a scope.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public abstract class InspectionToolOptionsState {
    @JsonAttribute(index = 11)
    public @Nullable Boolean enabled;

    /**
     * Name of the severity.
     */
    @JsonAttribute(index = 13)
    public @Nullable String level;

    /**
     * Options of the inspection which are not the default ones.
     */
    @JsonAttribute(index = 14)
    public @Nullable Map<String, Object> options;

    /**
     * The same as XML, of a file of an older version, or of an inspection whose options are not annotated by
     * {@link com.dslplatform.json.CompiledJson} yet.
     */
    @JsonAttribute(index = 15)
    public @Nullable String xml;

    @Override
    public boolean equals(@Nullable Object o) {
        return o == this
            || o instanceof InspectionToolOptionsState that
            && getClass() == that.getClass()
            && Objects.equals(enabled, that.enabled)
            && Objects.equals(level, that.level)
            && Objects.equals(options, that.options)
            && Objects.equals(xml, that.xml);
    }

    @Override
    public int hashCode() {
        return Objects.hash(enabled, level, options, xml);
    }
}
