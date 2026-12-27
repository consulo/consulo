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

import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.EffectType;
import consulo.colorScheme.FontSize;
import consulo.colorScheme.StandardTextAttributesKeys;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.internal.FontPreferences;
import consulo.colorScheme.internal.TextAttributesState;
import consulo.platform.Platform;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Reads the XML of bundled schemes and of the files older versions wrote. What is missing there has a fixed value and is not taken
 * from the parent scheme, so it is set in the state.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
final class ColorSchemeXml {
    private static final int VERSION = 124;

    private static final String SCHEME = "scheme";
    private static final String NAME = "name";
    private static final String VALUE = "value";
    private static final String OPTION = "option";
    /**
     * Was replaced by the background of the {@link StandardTextAttributesKeys#TEXT}.
     */
    private static final String BACKGROUND = "BACKGROUND";

    /**
     * Families in their order with their sizes. A size is missing if the file has none.
     */
    private static final class Fonts {
        private final Map<String, @Nullable Integer> mySizes = new LinkedHashMap<>();
        private @Nullable Float myLineSpacing;
        private boolean myLigatures;

        private String getFamily() {
            return mySizes.isEmpty() ? FontPreferences.DEFAULT_FONT_NAME : mySizes.keySet().iterator().next();
        }

        private @Nullable Integer getSize() {
            return mySizes.get(getFamily());
        }

        private void setFamily(String family, int size) {
            mySizes.clear();
            mySizes.put(family, size);
        }

        private FontState toState() {
            FontState state = new FontState();
            state.families = new ArrayList<>();
            mySizes.forEach((family, size) -> state.families.add(new FontState.Family(family, size)));
            state.lineSpacing = myLineSpacing;
            state.ligatures = myLigatures;
            return state;
        }
    }

    private ColorSchemeXml() {
    }

    /**
     * @return whether the scheme has no parent
     */
    static boolean isRoot(Element root) {
        return Boolean.parseBoolean(findScheme(root).getAttributeValue("default_scheme"));
    }

    private static Element findScheme(Element root) {
        if (root.getName().equals(SCHEME)) {
            return root;
        }
        Element scheme = root.getChild(SCHEME);
        if (scheme == null) {
            throw new IllegalArgumentException("Not a color scheme: " + root.getName());
        }
        return scheme;
    }

    static ColorSchemeState read(Element root) {
        Element scheme = findScheme(root);
        int version = Integer.parseInt(scheme.getAttributeValue("version", "0"));
        if (version > VERSION) {
            throw new IllegalArgumentException("Unsupported color scheme version: " + version);
        }

        ColorSchemeState state = new ColorSchemeState();
        state.name = scheme.getAttributeValue(NAME);
        state.parent = scheme.getAttributeValue("parent_scheme", EditorColorsScheme.DEFAULT_SCHEME_NAME);

        Fonts editor = new Fonts();
        Fonts console = new Fonts();
        FontSize quickDocSize = FontSize.SMALL;
        Map<String, String> colors = new TreeMap<>();
        Map<String, TextAttributesState> attributes = new TreeMap<>();
        for (Element child : scheme.getChildren()) {
            switch (child.getName()) {
                case OPTION -> {
                    String value = getValue(child);
                    if (value == null) {
                        continue;
                    }
                    switch (child.getAttributeValue(NAME, "")) {
                        case "LINE_SPACING" -> editor.myLineSpacing = toFloat(value, editor.myLineSpacing);
                        case "EDITOR_FONT_SIZE" -> editor.mySizes.put(editor.getFamily(), toInt(value, editor.getSize()));
                        case "EDITOR_FONT_NAME" ->
                            editor.setFamily(value, Objects.requireNonNullElse(editor.getSize(), FontPreferences.DEFAULT_FONT_SIZE));
                        case "EDITOR_LIGATURES" -> editor.myLigatures = Boolean.parseBoolean(value);
                        case "CONSOLE_LINE_SPACING" -> console.myLineSpacing = toFloat(value, console.myLineSpacing);
                        case "CONSOLE_FONT_SIZE" -> console.mySizes.put(console.getFamily(), toInt(value, console.getSize()));
                        case "CONSOLE_FONT_NAME" -> console.setFamily(value, getConsoleSize(editor, console));
                        case "CONSOLE_LIGATURES" -> console.myLigatures = Boolean.parseBoolean(value);
                        case "EDITOR_QUICK_DOC_FONT_SIZE" -> quickDocSize = toFontSize(value, quickDocSize);
                        default -> {
                        }
                    }
                }
                case "font" -> readFamily(child, editor);
                case "console-font" -> readFamily(child, console);
                case "colors" -> readColors(child, colors);
                case "attributes" -> readAttributes(child, attributes);
                default -> {
                }
            }
        }

        // the console has the font of the editor if it has none of its own, but not its spacing
        if (console.mySizes.isEmpty()) {
            console.mySizes.putAll(editor.mySizes);
            console.myLigatures = editor.myLigatures;
        }
        if (editor.myLineSpacing == null) {
            editor.myLineSpacing = 1.0f;
        }
        state.editorFont = editor.toState();
        state.consoleFont = console.toState();
        state.quickDocSize = quickDocSize.name();

        String background = colors.remove(BACKGROUND);
        if (background != null) {
            TextAttributesState text = attributes.computeIfAbsent(StandardTextAttributesKeys.TEXT.getExternalName(), key -> {
                TextAttributesState black = new TextAttributesState();
                black.foreground = "000000";
                return black;
            });
            text.background = background;
        }
        state.colors = colors;
        state.attributes = attributes;
        return state;
    }

    private static int getConsoleSize(Fonts editor, Fonts console) {
        Integer size = console.getSize();
        if (size == null) {
            size = editor.getSize();
        }
        return size == null ? FontPreferences.DEFAULT_FONT_SIZE : size;
    }

    private static void readFamily(Element element, Fonts fonts) {
        String family = null;
        Integer size = null;
        for (Element option : element.getChildren(OPTION)) {
            String value = getValue(option);
            if (value == null) {
                continue;
            }
            switch (option.getAttributeValue(NAME, "")) {
                case "EDITOR_FONT_NAME" -> family = value;
                case "EDITOR_FONT_SIZE" -> size = toInt(value, size);
                default -> {
                }
            }
        }
        if (family != null) {
            fonts.mySizes.put(family, size == null || size <= 1 ? null : size);
        }
    }

    private static void readColors(Element element, Map<String, String> colors) {
        for (Element option : element.getChildren(OPTION)) {
            // an empty value is not "no color" in this format, it says nothing
            String color = TextAttributesState.toText(TextAttributesState.toColor(getValue(option)));
            if (color != null) {
                colors.put(option.getAttributeValue(NAME), color);
            }
        }
    }

    private static void readAttributes(Element element, Map<String, TextAttributesState> attributes) {
        for (Element option : element.getChildren(OPTION)) {
            Element value = option.getChild(VALUE);
            String base = option.getAttributeValue("baseAttributes");
            if (value != null) {
                TextAttributes textAttributes = new TextAttributes(value);
                TextAttributesState state = TextAttributesState.of(textAttributes);
                if (textAttributes.getEffectType() != EffectType.BOXED) {
                    // the settings offer it when a color is chosen for the effect
                    state.effect = TextAttributesState.toText(textAttributes.getEffectType());
                }
                attributes.put(option.getAttributeValue(NAME), state);
            }
            else if (base != null) {
                attributes.put(option.getAttributeValue(NAME), TextAttributesState.inherit(base));
            }
        }
    }

    /**
     * A value may be given for one operating system only.
     */
    private static @Nullable String getValue(Element option) {
        String value = option.getAttributeValue(Platform.current().os().fileNamePrefix());
        if (value == null || value.isBlank()) {
            value = option.getAttributeValue(VALUE);
        }
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static @Nullable Integer toInt(String value, @Nullable Integer defaultValue) {
        try {
            return Integer.valueOf(value);
        }
        catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static @Nullable Float toFloat(String value, @Nullable Float defaultValue) {
        try {
            return Float.valueOf(value);
        }
        catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * @param value the name or the index of the size
     */
    private static FontSize toFontSize(String value, FontSize defaultValue) {
        for (FontSize size : FontSize.values()) {
            if (size.name().equalsIgnoreCase(value) || value.equals(String.valueOf(size.ordinal()))) {
                return size;
            }
        }
        return defaultValue;
    }
}
