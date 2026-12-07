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
package consulo.colorScheme;

import consulo.logging.Logger;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.style.StandardColors;
import consulo.util.dataholder.Key;

import org.jspecify.annotations.Nullable;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

/**
 * @author VISTALL
 * @since 11/28/2020
 */
public final class EditorColorKey implements ColorValue, Comparable<EditorColorKey> {
    public static final Key<Function<EditorColorKey, ColorValue>> FUNCTION_KEY = Key.create("COLOR_KEY_FUNCTION");

    private static final Logger LOG = Logger.getInstance(EditorColorKey.class);
    private static final ConcurrentMap<String, EditorColorKey> ourRegistry = new ConcurrentHashMap<>();

    private final String myExternalName;

    private volatile @Nullable ColorValue myDefaultColorValue = null;
    private volatile @Nullable EditorColorKey myFallbackColorKey = null;

    private EditorColorKey(String externalName) {
        myExternalName = externalName;
    }

    public static EditorColorKey find(String externalName) {
        return ourRegistry.computeIfAbsent(externalName, EditorColorKey::new);
    }

    @Override
    public String toString() {
        return myExternalName;
    }

    public @Nullable EditorColorKey getFallbackColorKey() {
        return myFallbackColorKey;
    }

    public String getExternalName() {
        return myExternalName;
    }

    @Override
    public int compareTo(EditorColorKey key) {
        return myExternalName.compareTo(key.myExternalName);
    }

    public @Nullable ColorValue getDefaultColorValue() {
        return myDefaultColorValue;
    }

    public static EditorColorKey createColorKey(String externalName) {
        return find(externalName);
    }

    /**
     * @param fallbackColorKey the key which gives the color when no scheme defines one for the created key
     */
    public static EditorColorKey createColorKeyWithFallback(String externalName, EditorColorKey fallbackColorKey) {
        EditorColorKey key = find(externalName);
        for (EditorColorKey current = fallbackColorKey; current != null; current = current.myFallbackColorKey) {
            if (current == key) {
                LOG.error("Fallback " + fallbackColorKey + " of " + key + " leads back to it");
                return key;
            }
        }
        key.myFallbackColorKey = fallbackColorKey;
        return key;
    }

    public static EditorColorKey createColorKey(String externalName, ColorValue defaultColor) {
        EditorColorKey key = find(externalName);
        if (key.getDefaultColorValue() == null) {
            key.myDefaultColorValue = defaultColor;
        }
        return key;
    }

    @Override
    public RGBColor toRGB() {
        EditorColorsScheme currentScheme = EditorColorsManager.getInstance().getCurrentScheme();

        ColorValue color = currentScheme.getColor(this);
        if (color != null) {
            return color.toRGB();
        }

        if (myDefaultColorValue != null) {
            return myDefaultColorValue.toRGB();
        }

        return StandardColors.BLACK.toRGB();
    }
}
