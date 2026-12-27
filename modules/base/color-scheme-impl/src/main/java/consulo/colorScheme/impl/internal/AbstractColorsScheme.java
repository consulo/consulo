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
import consulo.platform.Platform;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.font.Font;
import consulo.ui.font.FontManager;
import consulo.ui.style.StandardColors;
import consulo.util.lang.Comparing;
import consulo.util.xml.serializer.WriteExternalException;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.List;

/**
 * @author Yura Cangea
 */
public abstract class AbstractColorsScheme implements EditorColorsScheme {
    private static final int CURR_VERSION = 124;

    private static final FontSize DEFAULT_FONT_SIZE = FontSize.SMALL;

    protected EditorColorsScheme myParentScheme;
    protected final EditorColorsManager myEditorColorsManager;
    protected final FontPreferencesManager myFontPreferencesManager;

    protected FontSize myQuickDocFontSize = DEFAULT_FONT_SIZE;
    protected float myLineSpacing;

    private final Map<EditorFontType, Font> myFonts = new EnumMap<>(EditorFontType.class);

    private final ModifiableFontPreferences myFontPreferences;

    private final ModifiableFontPreferences myConsoleFontPreferences;

    private final ValueElementReader myValueReader = new TextAttributesReader();
    private String myFallbackFontName;
    private String mySchemeName;

    private float myConsoleLineSpacing = -1;

    // version influences XML format and triggers migration
    private int myVersion = CURR_VERSION;

    protected Map<EditorColorKey, ColorValue> myColorsMap = new HashMap<>();
    protected Map<TextAttributesKey, TextAttributes> myAttributesMap = new HashMap<>();

    private static final String EDITOR_FONT = "font";
    private static final String CONSOLE_FONT = "console-font";
    private static final String EDITOR_FONT_NAME = "EDITOR_FONT_NAME";
    private static final String CONSOLE_FONT_NAME = "CONSOLE_FONT_NAME";
    private ColorValue myDeprecatedBackgroundColor = null;
    private static final String SCHEME_ELEMENT = "scheme";
    public static final String NAME_ATTR = "name";
    private static final String VERSION_ATTR = "version";
    private static final String DEFAULT_SCHEME_ATTR = "default_scheme";
    private static final String PARENT_SCHEME_ATTR = "parent_scheme";
    /**
     * Instead of a value: the key follows its fallback again, although the parent scheme has a value for it.
     */
    private static final String BASE_ATTRIBUTES_ATTR = "baseAttributes";
    private static final String OPTION_ELEMENT = "option";
    private static final String COLORS_ELEMENT = "colors";
    private static final String ATTRIBUTES_ELEMENT = "attributes";
    private static final String VALUE_ELEMENT = "value";
    private static final String BACKGROUND_COLOR_NAME = "BACKGROUND";
    private static final String LINE_SPACING = "LINE_SPACING";
    private static final String CONSOLE_LINE_SPACING = "CONSOLE_LINE_SPACING";
    private static final String EDITOR_FONT_SIZE = "EDITOR_FONT_SIZE";
    private static final String CONSOLE_FONT_SIZE = "CONSOLE_FONT_SIZE";
    private static final String EDITOR_LIGATURES = "EDITOR_LIGATURES";
    private static final String CONSOLE_LIGATURES = "CONSOLE_LIGATURES";
    private static final String EDITOR_QUICK_JAVADOC_FONT_SIZE = "EDITOR_QUICK_DOC_FONT_SIZE";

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

        newScheme.myAttributesMap = new HashMap<>(myAttributesMap);
        newScheme.myColorsMap = new HashMap<>(myColorsMap);
        newScheme.myVersion = myVersion;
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

    @Override
    public void readExternal(Element parentNode) {
        if (SCHEME_ELEMENT.equals(parentNode.getName())) {
            readScheme(parentNode);
        }
        else {
            for (Element element : parentNode.getChildren(SCHEME_ELEMENT)) {
                readScheme(element);
            }
        }
        initFonts();
        myVersion = CURR_VERSION;
    }

    private void readScheme(Element node) {
        myDeprecatedBackgroundColor = null;
        if (!SCHEME_ELEMENT.equals(node.getName())) {
            return;
        }

        setName(node.getAttributeValue(NAME_ATTR));
        int readVersion = Integer.parseInt(node.getAttributeValue(VERSION_ATTR, "0"));
        if (readVersion > CURR_VERSION) {
            throw new IllegalStateException("Unsupported color scheme version: " + readVersion);
        }

        myVersion = readVersion;
        String isDefaultScheme = node.getAttributeValue(DEFAULT_SCHEME_ATTR);
        if (isDefaultScheme == null || !Boolean.parseBoolean(isDefaultScheme)) {
            String defaultAttributeValue = node.getAttributeValue(PARENT_SCHEME_ATTR, DEFAULT_SCHEME_NAME);
            myParentScheme = myEditorColorsManager.getBundledSchemes().get(defaultAttributeValue);
        }

        for (Element childNode : node.getChildren()) {
            String childName = childNode.getName();
            switch (childName) {
                case OPTION_ELEMENT:
                    readSettings(childNode);
                    break;
                case EDITOR_FONT:
                    readFontSettings(childNode, myFontPreferences);
                    break;
                case CONSOLE_FONT:
                    readFontSettings(childNode, myConsoleFontPreferences);
                    break;
                case COLORS_ELEMENT:
                    readColors(childNode);
                    break;
                case ATTRIBUTES_ELEMENT:
                    readAttributes(childNode);
                    break;
            }
        }

        if (myDeprecatedBackgroundColor != null) {
            TextAttributes textAttributes = myAttributesMap.get(StandardTextAttributesKeys.TEXT);
            if (textAttributes == null) {
                textAttributes = new TextAttributes(StandardColors.BLACK, myDeprecatedBackgroundColor, null, EffectType.BOXED, Font.PLAIN);
                myAttributesMap.put(StandardTextAttributesKeys.TEXT, textAttributes);
            }
            else {
                textAttributes.setBackgroundColor(myDeprecatedBackgroundColor);
            }
        }

        if (myConsoleFontPreferences.getEffectiveFontFamilies().isEmpty()) {
            myFontPreferences.copyTo(myConsoleFontPreferences);
        }

        initFonts();
    }

    protected void readAttributes(Element childNode) {
        for (Element e : childNode.getChildren(OPTION_ELEMENT)) {
            TextAttributesKey name = TextAttributesKey.find(e.getAttributeValue(NAME_ATTR));
            Element value = e.getChild(VALUE_ELEMENT);
            if (value != null) {
                myAttributesMap.put(name, new TextAttributes(value));
            }
            else if (e.getAttributeValue(BASE_ATTRIBUTES_ATTR) != null) {
                myAttributesMap.put(name, new TextAttributes());
            }
        }
    }

    private void readColors(Element childNode) {
        for (Element colorElement : childNode.getChildren(OPTION_ELEMENT)) {
            ColorValue valueColor = readColor(colorElement);
            if (valueColor == null) {
                continue;
            }

            String colorName = colorElement.getAttributeValue(NAME_ATTR);
            if (BACKGROUND_COLOR_NAME.equals(colorName)) {
                // This setting has been deprecated to usages of HighlighterColors.TEXT attributes.
                myDeprecatedBackgroundColor = valueColor;
            }

            EditorColorKey name = EditorColorKey.find(colorName);
            myColorsMap.put(name, valueColor);
        }
    }

    private static @Nullable ColorValue readColor(Element colorElement) {
        String value = getValue(colorElement);
        ColorValue valueColor = null;
        if (value != null && value.trim().length() > 0) {
            try {
                valueColor = RGBColor.fromRGBValue(Integer.parseInt(value, 16));
            }
            catch (NumberFormatException ignored) {
            }
        }
        return valueColor;
    }

    private void readSettings(Element childNode) {
        String name = childNode.getAttributeValue(NAME_ATTR);
        switch (name) {
            case LINE_SPACING: {
                Float value = myValueReader.read(Float.class, childNode);
                if (value != null) {
                    myLineSpacing = value;
                }
                break;
            }
            case EDITOR_FONT_SIZE: {
                Integer value = myValueReader.read(Integer.class, childNode);
                if (value != null) {
                    setEditorFontSize(value);
                }
                break;
            }
            case EDITOR_FONT_NAME: {
                String value = myValueReader.read(String.class, childNode);
                if (value != null) {
                    setEditorFontName(value);
                }
                break;
            }
            case CONSOLE_LINE_SPACING: {
                Float value = myValueReader.read(Float.class, childNode);
                if (value != null) {
                    setConsoleLineSpacing(value);
                }
                break;
            }
            case CONSOLE_FONT_SIZE: {
                Integer value = myValueReader.read(Integer.class, childNode);
                if (value != null) {
                    setConsoleFontSize(value);
                }
                break;
            }
            case CONSOLE_FONT_NAME: {
                String value = myValueReader.read(String.class, childNode);
                if (value != null) {
                    setConsoleFontName(value);
                }
                break;
            }
            case EDITOR_QUICK_JAVADOC_FONT_SIZE: {
                FontSize value = myValueReader.read(FontSize.class, childNode);
                if (value != null) {
                    myQuickDocFontSize = value;
                }
                break;
            }
            case EDITOR_LIGATURES: {
                Boolean value = myValueReader.read(Boolean.class, childNode);
                if (value != null) {
                    myFontPreferences.setUseLigatures(value);
                }
                break;
            }
            case CONSOLE_LIGATURES: {
                Boolean value = myValueReader.read(Boolean.class, childNode);
                if (value != null) {
                    myConsoleFontPreferences.setUseLigatures(value);
                }
                break;
            }
        }
    }

    private static void readFontSettings(Element element, ModifiableFontPreferences preferences) {
        List children = element.getChildren(OPTION_ELEMENT);
        String fontFamily = null;
        int size = -1;
        for (Object child : children) {
            Element e = (Element) child;
            if (EDITOR_FONT_NAME.equals(e.getAttributeValue(NAME_ATTR))) {
                fontFamily = getValue(e);
            }
            else if (EDITOR_FONT_SIZE.equals(e.getAttributeValue(NAME_ATTR))) {
                try {
                    size = Integer.parseInt(getValue(e));
                }
                catch (NumberFormatException ex) {
                    // ignore
                }
            }
        }
        if (fontFamily != null && size > 1) {
            preferences.register(fontFamily, size);
        }
        else if (fontFamily != null) {
            preferences.addFontFamily(fontFamily);
        }
    }

    private static String getValue(Element e) {
        String value = e.getAttributeValue(Platform.current().os().fileNamePrefix());
        return value == null ? e.getAttributeValue(VALUE_ELEMENT) : value;
    }

    public void writeExternal(Element parentNode) throws WriteExternalException {
        parentNode.setAttribute(NAME_ATTR, getName());
        parentNode.setAttribute(VERSION_ATTR, Integer.toString(myVersion));

        if (myParentScheme != null) {
            parentNode.setAttribute(PARENT_SCHEME_ATTR, myParentScheme.getName());
        }

        Element element = new Element(OPTION_ELEMENT);
        element.setAttribute(NAME_ATTR, LINE_SPACING);
        element.setAttribute(VALUE_ELEMENT, String.valueOf(getLineSpacing()));
        parentNode.addContent(element);

        // IJ has used a 'single customizable font' mode for ages. That's why we want to support that format now, when it's possible
        // to specify fonts sequence (see getFontPreferences()), there are big chances that many clients still will use a single font.
        // That's why we want to use old format when zero or one font is selected and 'extended' format otherwise.
        boolean useOldFontFormat = myFontPreferences.getEffectiveFontFamilies().size() <= 1;
        if (useOldFontFormat) {
            element = new Element(OPTION_ELEMENT);
            element.setAttribute(NAME_ATTR, EDITOR_FONT_SIZE);
            element.setAttribute(VALUE_ELEMENT, String.valueOf(getEditorFontSizeInternal()));
            parentNode.addContent(element);
        }
        else {
            writeFontPreferences(EDITOR_FONT, parentNode, myFontPreferences);
        }

        writeLigaturesPreferences(parentNode, myFontPreferences, EDITOR_LIGATURES);

        if (!myFontPreferences.equals(myConsoleFontPreferences)) {
            if (myConsoleFontPreferences.getEffectiveFontFamilies().size() <= 1) {
                element = new Element(OPTION_ELEMENT);
                element.setAttribute(NAME_ATTR, CONSOLE_FONT_NAME);
                element.setAttribute(VALUE_ELEMENT, getConsoleFontName());
                parentNode.addContent(element);

                if (getConsoleFontSizeInternal() != getEditorFontSizeInternal()) {
                    element = new Element(OPTION_ELEMENT);
                    element.setAttribute(NAME_ATTR, CONSOLE_FONT_SIZE);
                    element.setAttribute(VALUE_ELEMENT, Integer.toString(getConsoleFontSizeInternal()));
                    parentNode.addContent(element);
                }
            }
            else {
                writeFontPreferences(CONSOLE_FONT, parentNode, myConsoleFontPreferences);
            }
            writeLigaturesPreferences(parentNode, myConsoleFontPreferences, CONSOLE_LIGATURES);
        }

        if (getConsoleLineSpacing() != getLineSpacing()) {
            element = new Element(OPTION_ELEMENT);
            element.setAttribute(NAME_ATTR, CONSOLE_LINE_SPACING);
            element.setAttribute(VALUE_ELEMENT, Float.toString(getConsoleLineSpacing()));
            parentNode.addContent(element);
        }

        if (DEFAULT_FONT_SIZE != getQuickDocFontSize()) {
            element = new Element(OPTION_ELEMENT);
            element.setAttribute(NAME_ATTR, EDITOR_QUICK_JAVADOC_FONT_SIZE);
            element.setAttribute(VALUE_ELEMENT, getQuickDocFontSize().toString());
            parentNode.addContent(element);
        }

        if (useOldFontFormat) {
            element = new Element(OPTION_ELEMENT);
            element.setAttribute(NAME_ATTR, EDITOR_FONT_NAME);
            element.setAttribute(VALUE_ELEMENT, getEditorFontName());
            parentNode.addContent(element);
        }

        Element colorElements = new Element(COLORS_ELEMENT);
        Element attrElements = new Element(ATTRIBUTES_ELEMENT);

        writeColors(colorElements);
        writeAttributes(attrElements);

        if (colorElements.getChildren().size() > 0) {
            parentNode.addContent(colorElements);
        }
        if (attrElements.getChildren().size() > 0) {
            parentNode.addContent(attrElements);
        }
    }

    private static void writeLigaturesPreferences(Element parentNode, FontPreferences preferences, String optionName) {
        if (preferences.useLigatures()) {
            Element element = new Element(OPTION_ELEMENT);
            element.setAttribute(NAME_ATTR, optionName);
            element.setAttribute(VALUE_ELEMENT, String.valueOf(true));
            parentNode.addContent(element);
        }
    }

    private static void writeFontPreferences(String key, Element parent, FontPreferences preferences) {
        for (String fontFamily : preferences.getRealFontFamilies()) {
            Element element = new Element(key);
            Element e = new Element(OPTION_ELEMENT);
            e.setAttribute(NAME_ATTR, EDITOR_FONT_NAME);
            e.setAttribute(VALUE_ELEMENT, fontFamily);
            element.addContent(e);

            e = new Element(OPTION_ELEMENT);
            e.setAttribute(NAME_ATTR, EDITOR_FONT_SIZE);
            e.setAttribute(VALUE_ELEMENT, String.valueOf(preferences.getSize(fontFamily)));
            element.addContent(e);

            parent.addContent(element);
        }
    }

    private boolean haveToWrite(TextAttributesKey key, TextAttributes value, @Nullable TextAttributes defaultAttribute) {
        if (key.getFallbackAttributeKey() == null) {
            return !value.equals(defaultAttribute);
        }
        if (value.isFallbackEnabled()) {
            return false;
        }
        // the parent has it from a fallback, which may be changed here
        boolean inheritedByParent = myParentScheme instanceof AbstractColorsScheme parentScheme && parentScheme.findDefiningKey(key) != key;
        return inheritedByParent || !value.equals(defaultAttribute);
    }

    private void writeAttributes(Element attrElements) throws WriteExternalException {
        List<TextAttributesKey> list = new ArrayList<>(myAttributesMap.keySet());
        Collections.sort(list);

        for (TextAttributesKey key : list) {
            TextAttributes defaultAttr = myParentScheme != null ? myParentScheme.getAttributes(key) : new TextAttributes();
            TextAttributes value = myAttributesMap.get(key);
            TextAttributesKey fallbackKey = key.getFallbackAttributeKey();
            if (fallbackKey != null
                && value.isFallbackEnabled()
                && myParentScheme instanceof AbstractColorsScheme parentScheme
                && parentScheme.findDefiningKey(key) == key) {
                Element element = new Element(OPTION_ELEMENT);
                element.setAttribute(NAME_ATTR, key.getExternalName());
                element.setAttribute(BASE_ATTRIBUTES_ATTR, fallbackKey.getExternalName());
                attrElements.addContent(element);
                continue;
            }
            if (!haveToWrite(key, value, defaultAttr)) {
                continue;
            }
            Element element = new Element(OPTION_ELEMENT);
            element.setAttribute(NAME_ATTR, key.getExternalName());
            Element valueElement = new Element(VALUE_ELEMENT);
            value.writeExternal(valueElement);
            element.addContent(valueElement);
            attrElements.addContent(element);
        }
    }

    protected ColorValue getOwnColor(EditorColorKey key) {
        return myColorsMap.get(key);
    }

    private void writeColors(Element colorElements) {
        List<EditorColorKey> list = new ArrayList<>(myColorsMap.keySet());
        Collections.sort(list);

        for (EditorColorKey key : list) {
            if (haveToWrite(key)) {
                ColorValue value = myColorsMap.get(key);
                if (value == null) {
                    continue;
                }

                Element element = new Element(OPTION_ELEMENT);
                element.setAttribute(NAME_ATTR, key.getExternalName());

                int color = RGBColor.toRGBValue(value.toRGB());

                element.setAttribute(VALUE_ELEMENT, Integer.toString(color, 16));

                colorElements.addContent(element);
            }
        }
    }

    private boolean haveToWrite(EditorColorKey key) {
        ColorValue value = myColorsMap.get(key);
        if (myParentScheme != null) {
            if (myParentScheme instanceof AbstractColorsScheme) {
                if (Comparing.equal(((AbstractColorsScheme) myParentScheme).getOwnColor(key), value) && ((AbstractColorsScheme) myParentScheme).myColorsMap.containsKey(key)) {
                    return false;
                }
            }
            else {
                if (Comparing.equal((myParentScheme).getColor(key), value)) {
                    return false;
                }
            }
        }
        return true;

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
