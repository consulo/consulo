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
package consulo.it.colorScheme;

import consulo.codeEditor.EditorColors;
import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.it.HeadlessApplicationExtension;
import consulo.ui.color.RGBColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A color key with a fallback has its own color in a scheme, and the color of the fallback when no scheme defines it.
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class EditorColorKeyFallbackTest {
    private static final RGBColor RED = new RGBColor(255, 0, 0);
    private static final RGBColor BLUE = new RGBColor(0, 0, 255);

    @Test
    public void keyWithFallbackIsItself() {
        assertEquals("TABS", EditorColors.TABS_COLOR.getExternalName());
        assertSame(EditorColors.WHITESPACES_COLOR, EditorColors.TABS_COLOR.getFallbackColorKey());
        assertSame(EditorColors.TABS_COLOR, EditorColorKey.find("TABS"));
    }

    @Test
    public void bundledSchemesUseFallback(EditorColorsManager manager) {
        for (EditorColorsScheme scheme : manager.getAllSchemes()) {
            assertNotNull(scheme.getColor(EditorColors.TABS_COLOR), scheme.getName());
            assertEquals(scheme.getColor(EditorColors.WHITESPACES_COLOR), scheme.getColor(EditorColors.TABS_COLOR), scheme.getName());
        }
    }

    @Test
    public void fallbackChangedInSchemeIsFollowedUntilKeyIsDefined(EditorColorsManager manager) {
        EditorColorsScheme scheme = editableCopy(manager);

        scheme.setColor(EditorColors.WHITESPACES_COLOR, RED);
        assertEquals(RED, scheme.getColor(EditorColors.TABS_COLOR));

        scheme.setColor(EditorColors.TABS_COLOR, BLUE);
        assertEquals(BLUE, scheme.getColor(EditorColors.TABS_COLOR));
        assertEquals(RED, scheme.getColor(EditorColors.WHITESPACES_COLOR));
    }

    private static EditorColorsScheme editableCopy(EditorColorsManager manager) {
        return (EditorColorsScheme) manager.getScheme(EditorColorsScheme.DEFAULT_SCHEME_NAME).clone();
    }
}
