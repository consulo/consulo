/*
 * Copyright 2013-2022 consulo.io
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

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.language.editor.internal.InspectionCacheService;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * The profiles of a project and the choice of the one it uses.
 *
 * @author VISTALL
 * @since 17-Feb-22
 */
@ServiceAPI(ComponentScope.PROJECT)
public interface InspectionProjectProfileManager extends BaseInspectionProfileManager {
    static InspectionProjectProfileManager getInstance(Project project) {
        return project.getInstance(InspectionProjectProfileManager.class);
    }

    default InspectionProfile getCurrentProfile() {
        return getInspectionProfile();
    }

    Project getProject();

    InspectionProfile getInspectionProfile();

    /**
     * @return the name of the profile chosen for the project, {@code null} if the project uses the one of the application
     */
    @Nullable String getProjectProfile();

    void setProjectProfile(@Nullable String projectProfile);

    public static boolean isInformationLevel(String shortName, PsiElement element) {
        HighlightDisplayKey key = InspectionCacheService.getInstance().get().find(shortName);
        if (key != null) {
            HighlightDisplayLevel errorLevel = getInstance(element.getProject()).getCurrentProfile().getErrorLevel(key, element);
            return HighlightDisplayLevel.DO_NOT_SHOW.equals(errorLevel);
        }
        return false;
    }
}
