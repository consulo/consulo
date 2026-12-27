/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.colorScheme.impl.internal;

import consulo.colorScheme.*;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.colorScheme.internal.ReadOnlyColorsScheme;
import consulo.ui.color.ColorValue;
import consulo.ui.font.Font;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * @author Yura Cangea
 */
public class DefaultColorsScheme extends AbstractColorsScheme implements ReadOnlyColorsScheme {
    private String myName;

    public DefaultColorsScheme(EditorColorsManager editorColorsManager, FontPreferencesManager fontPreferencesManager) {
        super(null, editorColorsManager, fontPreferencesManager);
    }

    @Override
    public @Nullable TextAttributes getAttributes(TextAttributesKey key) {
        if (key != null) {
            TextAttributesKey fallbackKey = key.getFallbackAttributeKey();
            TextAttributes attributes = myAttributesMap.get(key);
            if (fallbackKey == null) {
                if (attributes != null) {
                    return attributes;
                }
            }
            else {
                if (attributes != null && !attributes.isFallbackEnabled()) {
                    return attributes;
                }
                attributes = getFallbackAttributes(fallbackKey);
                if (attributes != null) {
                    return attributes;
                }
            }
        }
        return myParentScheme == null ? null : myParentScheme.getAttributes(key);
    }

    @Override
    protected @Nullable TextAttributesKey findDefiningKey(TextAttributesKey key) {
        for (TextAttributesKey each = key; each != null; each = each.getFallbackAttributeKey()) {
            if (isDefinedHere(each)) {
                return each;
            }
        }
        return myParentScheme instanceof AbstractColorsScheme parentScheme ? parentScheme.findDefiningKey(key) : null;
    }

    @Override
    public @Nullable ColorValue getColor(EditorColorKey key) {
        if (key == null) {
            return null;
        }
        ColorValue color = myColorsMap.get(key);
        if (color != null) {
            return color;
        }
        // a fallback defined here goes before the one of the parent scheme
        if (findSchemeDefiningColor(key) == null) {
            color = getFallbackColor(key);
            if (color != null) {
                return color;
            }
        }
        if (myParentScheme != null) {
            color = myParentScheme.getColor(key);
            if (color != null) {
                return color;
            }
        }

        ColorValue defaultColor = key.getDefaultColorValue();
        EditorColorKey fallbackColorKey = key.getFallbackColorKey();
        return defaultColor != null || fallbackColorKey == null ? defaultColor : fallbackColorKey.getDefaultColorValue();
    }

    /**
     * @param bundledSchemes the schemes which are read already, by their names
     */
    public static DefaultColorsScheme read(
        Element element,
        Map<String, EditorColorsScheme> bundledSchemes,
        EditorColorsManager editorColorsManager,
        FontPreferencesManager fontPreferencesManager
    ) {
        ColorSchemeState state = ColorSchemeXml.read(element);
        DefaultColorsScheme scheme = new DefaultColorsScheme(editorColorsManager, fontPreferencesManager);
        scheme.readState(state, ColorSchemeXml.isRoot(element) ? null : (AbstractColorsScheme) bundledSchemes.get(state.parent));
        scheme.myName = state.name;
        return scheme;
    }

    @Override
    public String getName() {
        return myName;
    }

    @Override
    public void setAttributes(TextAttributesKey key, TextAttributes attributes) {
    }

    @Override
    public void setColor(EditorColorKey key, @Nullable ColorValue color) {
    }

    @Override
    public void setFont(EditorFontType key, Font font) {
    }

    /**
     * @return a scheme with the same name and nothing of its own yet
     */
    public EditorColorsSchemeImpl createEditableCopy() {
        EditorColorsSchemeImpl copy = new EditorColorsSchemeImpl(this, myEditorColorsManager, myFontPreferencesManager);
        copyFontsTo(copy);
        copy.setName(myName);
        return copy;
    }

    @Override
    public EditorColorsScheme clone() {
        EditorColorsSchemeImpl newScheme = new EditorColorsSchemeImpl(this, myEditorColorsManager, myFontPreferencesManager);
        copyTo(newScheme);
        newScheme.setName(myName);
        return newScheme;
    }
}
