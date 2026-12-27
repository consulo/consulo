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

import consulo.application.ui.UISettings;
import consulo.colorScheme.*;
import consulo.colorScheme.internal.FontPreferences;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.colorScheme.internal.ModifiableFontPreferences;
import consulo.colorScheme.internal.TextAttributesState;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.font.Font;
import consulo.ui.font.FontManager;
import consulo.ui.style.StandardColors;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.List;

/**
 * @author Yura Cangea
 */
public abstract class AbstractColorsScheme implements EditorColorsScheme {
    private static final FontSize DEFAULT_FONT_SIZE = FontSize.SMALL;

    protected EditorColorsScheme myParentScheme;
    protected final EditorColorsManager myEditorColorsManager;
    protected final FontPreferencesManager myFontPreferencesManager;

    protected FontSize myQuickDocFontSize = DEFAULT_FONT_SIZE;
    protected float myLineSpacing;

    private final Map<EditorFontType, Font> myFonts = new EnumMap<>(EditorFontType.class);

    private final ModifiableFontPreferences myFontPreferences;

    private final ModifiableFontPreferences myConsoleFontPreferences;

    private String myFallbackFontName;
    private String mySchemeName;

    private float myConsoleLineSpacing = -1;

    protected Map<EditorColorKey, ColorValue> myColorsMap = Collections.synchronizedMap(new HashMap<>());
    protected Map<TextAttributesKey, TextAttributes> myAttributesMap = Collections.synchronizedMap(new HashMap<>());

    /**
     * Name of the parent scheme as it was read, there may be no scheme with it.
     */
    private @Nullable String myParentName;
    /**
     * Keys which follow another one here, though the parent scheme has a value for them -> the name of that other key.
     */
    private Map<TextAttributesKey, String> myInheritedKeys = new HashMap<>();

    protected AbstractColorsScheme(@Nullable EditorColorsScheme parentScheme,
                                   EditorColorsManager editorColorsManager,
                                   FontPreferencesManager fontPreferencesManager) {
        myParentScheme = parentScheme;
        myEditorColorsManager = editorColorsManager;
        myFontPreferencesManager = fontPreferencesManager;

        myFontPreferences = fontPreferencesManager.newFontPreferences();
        myConsoleFontPreferences = fontPreferencesManager.newFontPreferences();

        myFontPreferences.setChangeListener(this::initFonts);
    }

    @Override
    public ColorValue getDefaultBackground() {
        ColorValue c = getAttributes(StandardTextAttributesKeys.TEXT).getBackgroundColor();
        return c != null ? c : StandardColors.WHITE;
    }

    @Override
    public ColorValue getDefaultForeground() {
        ColorValue c = getAttributes(StandardTextAttributesKeys.TEXT).getForegroundColor();
        return c != null ? c : StandardColors.BLACK;
    }

    @Override
    public String getName() {
        return mySchemeName;
    }

    @Override
    public void setFont(EditorFontType key, Font font) {
        myFonts.put(key, font);
    }

    @Override
    public abstract EditorColorsScheme clone();

    public void copyTo(AbstractColorsScheme newScheme) {
        copyFontsTo(newScheme);

        newScheme.myAttributesMap = Collections.synchronizedMap(new HashMap<>(myAttributesMap));
        newScheme.myColorsMap = Collections.synchronizedMap(new HashMap<>(myColorsMap));
        newScheme.myInheritedKeys = new HashMap<>(myInheritedKeys);
        if (newScheme.myParentScheme == myParentScheme) {
            newScheme.myParentName = myParentName;
        }
    }

    protected final void copyFontsTo(AbstractColorsScheme newScheme) {
        myFontPreferences.copyTo(newScheme.myFontPreferences);
        newScheme.myLineSpacing = myLineSpacing;
        newScheme.myQuickDocFontSize = myQuickDocFontSize;
        myConsoleFontPreferences.copyTo(newScheme.myConsoleFontPreferences);
        newScheme.myConsoleLineSpacing = myConsoleLineSpacing;

        Set<EditorFontType> types = myFonts.keySet();
        for (EditorFontType type : types) {
            Font font = myFonts.get(type);
            newScheme.setFont(type, font);
        }
    }

    @Override
    public void setEditorFontName(String fontName) {
        int editorFontSize = getEditorFontSizeInternal();
        myFontPreferences.clear();
        myFontPreferences.register(fontName, editorFontSize);
        initFonts();
    }

    @Override
    public void setEditorFontSize(int fontSize) {
        myFontPreferences.register(getEditorFontName(), fontSize);
        initFonts();
    }

    @Override
    public void setQuickDocFontSize(FontSize fontSize) {
        myQuickDocFontSize = fontSize;
    }

    @Override
    public void setLineSpacing(float lineSpacing) {
        myLineSpacing = lineSpacing;
    }

    @Override
    public Font getFont(EditorFontType key) {
        if (UISettings.getInstance().PRESENTATION_MODE) {
            Font font = myFonts.get(key);
            return FontManager.get().createFont(font.getName(), font.getFontStyle(), UISettings.getInstance().PRESENTATION_MODE_FONT_SIZE);
        }
        return myFonts.get(key);
    }

    @Override
    public void setName(String name) {
        mySchemeName = name;
    }

    @Override
    public FontPreferences getFontPreferences() {
        return myFontPreferences;
    }

    @Override
    public void setFontPreferences(FontPreferences preferences) {
        preferences.copyTo(myFontPreferences);
        initFonts();
    }

    @Override
    public String getEditorFontName() {
        if (myFallbackFontName != null) {
            return myFallbackFontName;
        }
        return myFontPreferences.getFontFamily();
    }

    @Override
    public int getEditorFontSize() {
        return getEditorFontSize(true);
    }

    @Override
    public int getEditorFontSize(boolean scale) {
        int editorFontSizeInternal = getEditorFontSizeInternal();
        return scale ? JBUI.scale(editorFontSizeInternal) : editorFontSizeInternal;
    }

    public int getEditorFontSizeInternal() {
        return myFontPreferences.getSize(getEditorFontName());
    }

    @Override
    public FontSize getQuickDocFontSize() {
        return myQuickDocFontSize;
    }

    @Override
    public float getLineSpacing() {
        float spacing = myLineSpacing;
        return spacing <= 0 ? 1.0f : spacing;
    }

    @Override
    public boolean isUseLigatures() {
        return getFontPreferences().useLigatures();
    }

    @Override
    public void setUseLigatures(boolean useLigatures) {
        myFontPreferences.setUseLigatures(useLigatures);
    }

    protected void initFonts() {
        String editorFontName = getEditorFontName();
        int editorFontSize = getEditorFontSizeInternal();

        myFallbackFontName = myFontPreferencesManager.getFallbackName(editorFontName, editorFontSize, myParentScheme);
        if (myFallbackFontName != null) {
            editorFontName = myFallbackFontName;
        }

        FontManager fontManager = FontManager.get();

        Font plainFont = fontManager.createFont(editorFontName, editorFontSize, Font.PLAIN);
        Font boldFont = fontManager.createFont(editorFontName, editorFontSize, Font.BOLD);
        Font italicFont = fontManager.createFont(editorFontName, editorFontSize, Font.ITALIC);
        Font boldItalicFont = fontManager.createFont(editorFontName, editorFontSize, Font.BOLD | Font.ITALIC);

        myFonts.put(EditorFontType.PLAIN, plainFont);
        myFonts.put(EditorFontType.BOLD, boldFont);
        myFonts.put(EditorFontType.ITALIC, italicFont);
        myFonts.put(EditorFontType.BOLD_ITALIC, boldItalicFont);

        String consoleFontName = getConsoleFontName();
        int consoleFontSize = getConsoleFontSizeInternal();

        Font consolePlainFont = fontManager.createFont(consoleFontName, consoleFontSize, Font.PLAIN);
        Font consoleBoldFont = fontManager.createFont(consoleFontName, consoleFontSize, Font.BOLD);
        Font consoleItalicFont = fontManager.createFont(consoleFontName, consoleFontSize, Font.ITALIC);
        Font consoleBoldItalicFont = fontManager.createFont(consoleFontName, consoleFontSize, Font.BOLD | Font.ITALIC);

        myFonts.put(EditorFontType.CONSOLE_PLAIN, consolePlainFont);
        myFonts.put(EditorFontType.CONSOLE_BOLD, consoleBoldFont);
        myFonts.put(EditorFontType.CONSOLE_ITALIC, consoleItalicFont);
        myFonts.put(EditorFontType.CONSOLE_BOLD_ITALIC, consoleBoldItalicFont);
    }

    @Override
    public String toString() {
        return getName();
    }

    /**
     * @param parentScheme what the state has not is taken from it
     */
    protected final void readState(ColorSchemeState state, @Nullable AbstractColorsScheme parentScheme) {
        setName(state.name);
        myParentScheme = parentScheme;
        myParentName = state.parent;
        if (parentScheme != null) {
            parentScheme.copyFontsTo(this);
        }

        FontState editorFont = state.editorFont;
        if (editorFont != null) {
            readFont(editorFont, myFontPreferences);
            if (editorFont.lineSpacing != null) {
                myLineSpacing = editorFont.lineSpacing;
            }
        }
        FontState consoleFont = state.consoleFont;
        if (consoleFont != null) {
            readFont(consoleFont, myConsoleFontPreferences);
            if (consoleFont.lineSpacing != null) {
                myConsoleLineSpacing = consoleFont.lineSpacing;
            }
        }
        if (state.quickDocSize != null) {
            for (FontSize size : FontSize.values()) {
                if (size.name().equals(state.quickDocSize)) {
                    myQuickDocFontSize = size;
                }
            }
        }

        if (state.colors != null) {
            // not by setColor(): it skips a value which is the same now, by a fallback for example
            state.colors.forEach((name, color) -> myColorsMap.put(EditorColorKey.find(name), TextAttributesState.toColor(color)));
        }
        if (state.attributes != null) {
            state.attributes.forEach((name, attributes) -> {
                TextAttributesKey key = TextAttributesKey.find(name);
                myAttributesMap.put(key, attributes.toAttributes());
                if (attributes.inherit != null) {
                    myInheritedKeys.put(key, attributes.inherit);
                }
            });
        }
        initFonts();
    }

    private static void readFont(FontState state, ModifiableFontPreferences preferences) {
        if (state.families != null) {
            preferences.clear();
            for (FontState.Family family : state.families) {
                if (family.size() == null) {
                    preferences.addFontFamily(family.name());
                }
                else {
                    preferences.register(family.name(), family.size());
                }
            }
        }
        if (state.ligatures != null) {
            preferences.setUseLigatures(state.ligatures);
        }
    }

    /**
     * @return what is different from the parent scheme
     */
    public final ColorSchemeState writeState() {
        AbstractColorsScheme parentScheme = (AbstractColorsScheme) Objects.requireNonNull(myParentScheme);
        ColorSchemeState state = new ColorSchemeState();
        state.name = getName();
        // the bundled scheme may be of a plugin which is not installed
        state.parent = Objects.requireNonNullElse(myParentName, parentScheme.getName());
        state.editorFont = writeFont(
            myFontPreferences,
            parentScheme.myFontPreferences,
            getLineSpacing() == parentScheme.getLineSpacing() ? null : getLineSpacing()
        );
        // without a value of its own it is the one of the editor
        float inheritedConsoleLineSpacing =
            parentScheme.myConsoleLineSpacing == -1 ? getLineSpacing() : parentScheme.getConsoleLineSpacing();
        state.consoleFont = writeFont(
            myConsoleFontPreferences,
            parentScheme.myConsoleFontPreferences,
            getConsoleLineSpacing() == inheritedConsoleLineSpacing ? null : getConsoleLineSpacing()
        );
        state.quickDocSize = myQuickDocFontSize == parentScheme.myQuickDocFontSize ? null : myQuickDocFontSize.name();
        state.colors = writeColors(parentScheme);
        state.attributes = writeAttributes(parentScheme);
        return state;
    }

    private static @Nullable FontState writeFont(FontPreferences preferences, FontPreferences parentPreferences, @Nullable Float lineSpacing) {
        FontState state = new FontState();
        List<FontState.Family> families = getFamilies(preferences);
        state.families = families.equals(getFamilies(parentPreferences)) ? null : families;
        state.lineSpacing = lineSpacing;
        state.ligatures = preferences.useLigatures() == parentPreferences.useLigatures() ? null : preferences.useLigatures();
        return state.isEmpty() ? null : state;
    }

    /**
     * The real ones: a font which is missing here is there on another computer.
     */
    private static List<FontState.Family> getFamilies(FontPreferences preferences) {
        List<FontState.Family> families = new ArrayList<>();
        for (String family : preferences.getRealFontFamilies()) {
            families.add(new FontState.Family(family, preferences.hasSize(family) ? preferences.getSize(family) : null));
        }
        return families;
    }

    private @Nullable Map<String, TextAttributesState> writeAttributes(AbstractColorsScheme parentScheme) {
        Map<String, TextAttributesState> result = new TreeMap<>();
        myAttributesMap.forEach((key, attributes) -> {
            TextAttributesKey fallbackKey = key.getFallbackAttributeKey();
            if (attributes.isFallbackEnabled()) {
                // of a plugin which is not installed: only the state knows its fallback
                String inheritedKey = myInheritedKeys.get(key);
                if (inheritedKey == null && fallbackKey != null && parentScheme.findDefiningKey(key) == key) {
                    inheritedKey = fallbackKey.getExternalName();
                }
                if (inheritedKey != null) {
                    result.put(key.getExternalName(), TextAttributesState.inherit(inheritedKey));
                    return;
                }
                if (fallbackKey != null) {
                    return;
                }
            }

            TextAttributesState state = TextAttributesState.of(attributes);
            TextAttributes parentAttributes = parentScheme.getAttributes(key);
            // the parent has it from a fallback, which may be changed here
            boolean inheritedByParent = fallbackKey != null && parentScheme.findDefiningKey(key) != key;
            if (inheritedByParent || parentAttributes == null || !state.equals(TextAttributesState.of(parentAttributes))) {
                result.put(key.getExternalName(), state);
            }
        });
        return result.isEmpty() ? null : result;
    }

    private @Nullable Map<String, String> writeColors(AbstractColorsScheme parentScheme) {
        Map<String, String> result = new TreeMap<>();
        myColorsMap.forEach((key, color) -> {
            String text = TextAttributesState.toText(color);
            AbstractColorsScheme definingScheme = parentScheme.findSchemeDefiningColor(key);
            if (definingScheme == null || !Objects.equals(TextAttributesState.toText(definingScheme.getOwnColor(key)), text)) {
                result.put(key.getExternalName(), text == null ? "" : text);
            }
        });
        return result.isEmpty() ? null : result;
    }

    protected @Nullable ColorValue getOwnColor(EditorColorKey key) {
        return myColorsMap.get(key);
    }

    @Override
    public FontPreferences getConsoleFontPreferences() {
        return myConsoleFontPreferences;
    }

    @Override
    public void setConsoleFontPreferences(FontPreferences preferences) {
        preferences.copyTo(myConsoleFontPreferences);
        initFonts();
    }

    @Override
    public String getConsoleFontName() {
        return myConsoleFontPreferences.getFontFamily();
    }

    @Override
    public void setConsoleFontName(String fontName) {
        int consoleFontSize = getConsoleFontSizeInternal();
        myConsoleFontPreferences.clear();
        myConsoleFontPreferences.register(fontName, consoleFontSize);
    }

    @Override
    public int getConsoleFontSize() {
        return getConsoleFontSize(true);
    }

    @Override
    public int getConsoleFontSize(boolean scale) {
        int consoleFontSizeInternal = getConsoleFontSizeInternal();
        return scale ? JBUI.scale(consoleFontSizeInternal) : consoleFontSizeInternal;
    }

    public int getConsoleFontSizeInternal() {
        String font = getConsoleFontName();
        UISettings uiSettings = UISettings.getInstanceOrNull();
        if ((uiSettings == null || !uiSettings.PRESENTATION_MODE) && myConsoleFontPreferences.hasSize(font)) {
            return myConsoleFontPreferences.getSize(font);
        }
        return getEditorFontSizeInternal();
    }

    @Override
    public void setConsoleFontSize(int fontSize) {
        myConsoleFontPreferences.register(getConsoleFontName(), fontSize);
        initFonts();
    }

    @Override
    public float getConsoleLineSpacing() {
        float consoleLineSpacing = myConsoleLineSpacing;
        if (consoleLineSpacing == -1) {
            return getLineSpacing();
        }
        return consoleLineSpacing;
    }

    @Override
    public void setConsoleLineSpacing(float lineSpacing) {
        myConsoleLineSpacing = lineSpacing;
    }

    protected TextAttributes getFallbackAttributes(TextAttributesKey fallbackKey) {
        if (fallbackKey == null) {
            return null;
        }
        if (myAttributesMap.containsKey(fallbackKey)) {
            TextAttributes fallbackAttributes = myAttributesMap.get(fallbackKey);
            if (fallbackAttributes != null && (!fallbackAttributes.isFallbackEnabled() || fallbackKey.getFallbackAttributeKey() == null)) {
                return fallbackAttributes;
            }
        }
        return getFallbackAttributes(fallbackKey.getFallbackAttributeKey());
    }

    /**
     * @return whether the scheme has a value for the key, and does not only say that the key follows its fallback
     */
    protected final boolean isDefinedHere(TextAttributesKey key) {
        TextAttributes attributes = myAttributesMap.get(key);
        return attributes != null && (key.getFallbackAttributeKey() == null || !attributes.isFallbackEnabled());
    }

    /**
     * @return the key itself or the one of its fallbacks whose attributes are used for the key, {@code null} if there are none
     */
    protected abstract @Nullable TextAttributesKey findDefiningKey(TextAttributesKey key);

    /**
     * @return the closest scheme, from this one up, which defines the color of the key itself. That color may be {@code null}.
     */
    protected @Nullable AbstractColorsScheme findSchemeDefiningColor(EditorColorKey key) {
        if (myColorsMap.containsKey(key)) {
            return this;
        }
        return myParentScheme instanceof AbstractColorsScheme parentScheme ? parentScheme.findSchemeDefiningColor(key) : null;
    }

    /**
     * @return the color of the first fallback of the key any scheme, from this one up, defines
     */
    protected @Nullable ColorValue getFallbackColor(EditorColorKey key) {
        EditorColorKey fallbackKey = key.getFallbackColorKey();
        while (fallbackKey != null) {
            AbstractColorsScheme scheme = findSchemeDefiningColor(fallbackKey);
            if (scheme != null) {
                return scheme.getOwnColor(fallbackKey);
            }
            fallbackKey = fallbackKey.getFallbackColorKey();
        }
        return null;
    }

    public boolean containsKey(TextAttributesKey key) {
        return myAttributesMap.containsKey(key);
    }

    public boolean setColorValueIfNew(EditorColorKey colorKey, ColorValue colorValue) {
        if (myColorsMap.containsKey(colorKey)) {
            return false;
        }

        myColorsMap.put(colorKey, colorValue);
        return true;
    }

    public boolean setTextAttributesIfNew(TextAttributesKey key, TextAttributes attributes) {
        if (myAttributesMap.containsKey(key)) {
            return false;
        }

        myAttributesMap.put(key, attributes);
        return true;
    }
}
