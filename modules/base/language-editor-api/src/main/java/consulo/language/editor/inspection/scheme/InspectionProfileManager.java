/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
import consulo.application.Application;
import consulo.component.persist.StoragePathMacros;
import consulo.content.scope.NamedScopesHolder;
import consulo.disposer.Disposable;
import consulo.language.editor.inspection.scheme.event.ProfileChangeAdapter;
import org.jspecify.annotations.Nullable;

/**
 * The profiles of the application.
 *
 * @author anna
 * @since 2005-11-29
 */
@ServiceAPI(ComponentScope.APPLICATION)
public abstract class InspectionProfileManager implements BaseInspectionProfileManager {
    public static final String INSPECTION_DIR = "inspection";
    public static final String FILE_SPEC = StoragePathMacros.ROOT_CONFIG + '/' + INSPECTION_DIR;

    @Deprecated
    public static InspectionProfileManager getInstance() {
        return Application.get().getInstance(InspectionProfileManager.class);
    }

    public abstract InspectionProfile createProfile();

    public abstract void addProfile(InspectionProfile profile);

    public abstract InspectionProfile getRootProfile();

    public abstract void setRootProfile(String rootProfile);

    public abstract void addProfileChangeListener(ProfileChangeAdapter listener);

    public abstract void addProfileChangeListener(ProfileChangeAdapter listener, Disposable parentDisposable);

    public abstract void removeProfileChangeListener(ProfileChangeAdapter listener);

    public abstract void fireProfileChanged(InspectionProfile profile);

    @Override
    public final @Nullable NamedScopesHolder getScopesManager() {
        return null;
    }
}
