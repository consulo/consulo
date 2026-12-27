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
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

/**
 * An inspection profile as it is saved. Nobody changes it after it is read or written.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@CompiledJson
public class InspectionProfileState {
    @JsonAttribute(index = 10)
    public @Nullable String name;

    @JsonAttribute(index = 11)
    public @Nullable String description;

    /**
     * New inspections are off in a locked profile, so all of them are written.
     */
    @JsonAttribute(index = 12)
    public boolean locked;

    /**
     * Short name of the inspection -> its settings. The ones of a plugin which is not installed are kept as they are.
     */
    @JsonAttribute(index = 13)
    public @Nullable Map<String, InspectionToolSettingsState> tools;

    /**
     * @return whether there is nothing but the name
     */
    public boolean isEmpty() {
        return description == null && !locked && tools == null;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o == this
            || o instanceof InspectionProfileState that
            && Objects.equals(name, that.name)
            && Objects.equals(description, that.description)
            && locked == that.locked
            && Objects.equals(tools, that.tools);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, description, locked, tools);
    }
}
