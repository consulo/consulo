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
package consulo.language.editor.inspection.scheme;

import consulo.content.scope.NamedScopesHolder;
import consulo.language.editor.rawHighlight.SeverityProvider;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * What the profiles of the application and the profiles of a project have in common.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public interface BaseInspectionProfileManager extends SeverityProvider {
    Collection<InspectionProfile> getProfiles();

    /**
     * @return the profile, or the one in use if there is no profile with the name
     */
    default InspectionProfile getProfile(String name) {
        return getProfile(name, true);
    }

    InspectionProfile getProfile(String name, boolean returnRootProfileIfNamedIsAbsent);

    String[] getAvailableProfileNames();

    void updateProfile(InspectionProfile profile);

    void deleteProfile(String name);

    /**
     * @return the scopes of the project, {@code null} for the profiles of the application
     */
    @Nullable NamedScopesHolder getScopesManager();
}
