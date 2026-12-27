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

import java.util.List;
import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-12-27
 */
@CompiledJson(objectFormatPolicy = CompiledJson.ObjectFormatPolicy.MINIMAL)
public class InspectionToolSettingsState extends InspectionToolOptionsState {
    /**
     * Whether it is on in the files outside of its {@link #scopes}. Missing if that is the same as {@link #enabled}.
     */
    @JsonAttribute(index = 12)
    public @Nullable Boolean enabledByDefault;

    /**
     * The first one which has a file counts.
     */
    @JsonAttribute(index = 16)
    public @Nullable List<InspectionScopeState> scopes;

    @Override
    public boolean equals(@Nullable Object o) {
        return super.equals(o)
            && o instanceof InspectionToolSettingsState that
            && Objects.equals(enabledByDefault, that.enabledByDefault)
            && Objects.equals(scopes, that.scopes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), enabledByDefault, scopes);
    }
}
