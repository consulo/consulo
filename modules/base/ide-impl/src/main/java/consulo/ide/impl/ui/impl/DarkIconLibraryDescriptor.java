/*
 * Copyright 2013-2020 consulo.io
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
package consulo.ide.impl.ui.impl;

import consulo.localize.LocalizeValue;
import consulo.ui.image.IconLibraryDescriptor;
import consulo.ui.image.IconLibraryManager;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2020-10-08
 */
public class DarkIconLibraryDescriptor implements IconLibraryDescriptor {
    
    @Override
    public String getLibraryId() {
        return IconLibraryManager.DARK_LIBRARY_ID;
    }

    @Override
    public @Nullable String getBaseLibraryId() {
        return IconLibraryManager.LIGHT_LIBRARY_ID;
    }

    
    @Override
    public LocalizeValue getName() {
        return LocalizeValue.localizeTODO("Dark");
    }

    @Override
    public boolean isDark() {
        return true;
    }

    /**
     * Used by {@link IconLibraryManager#inverseIcon} - e.g. touch bars, which are always dark.
     */
    @Override
    public @Nullable String getInverseLibraryId() {
        return IconLibraryManager.LIGHT_LIBRARY_ID;
    }
}
