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
package consulo.it.internal;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.usage.UsageTreeColorsScheme;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * The colors of the code in the trees are those of the editor.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.INTEGRATION_TEST)
public class HeadlessUsageTreeColorsScheme implements UsageTreeColorsScheme {
    private final EditorColorsManager myColorsManager;

    @Inject
    public HeadlessUsageTreeColorsScheme(EditorColorsManager colorsManager) {
        myColorsManager = colorsManager;
    }

    @Override
    public EditorColorsScheme getScheme() {
        return myColorsManager.getGlobalScheme();
    }
}
