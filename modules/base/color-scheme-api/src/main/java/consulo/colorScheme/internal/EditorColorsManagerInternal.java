/*
 * Copyright 2013-2025 consulo.io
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
package consulo.colorScheme.internal;

import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2025-07-13
 */
public non-sealed interface EditorColorsManagerInternal extends EditorColorsManager {
    void setGlobalSchemeNoRefreshUI(EditorColorsScheme scheme);

    /**
     * @return a scheme with the settings the bundled one of the same name comes with, {@code null} if there is not a bundled one
     */
    @Nullable EditorColorsScheme createBundledCopy(String name);

    /**
     * @return whether the scheme does not have the settings of the bundled one of the same name
     */
    boolean differsFromBundled(EditorColorsScheme scheme);
}
