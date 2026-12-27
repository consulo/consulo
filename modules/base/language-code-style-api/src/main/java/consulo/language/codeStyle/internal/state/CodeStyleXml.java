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
package consulo.language.codeStyle.internal.state;

import consulo.language.codeStyle.CodeStyleSettings;
import consulo.logging.Logger;
import consulo.util.jdom.JDOMUtil;
import org.jdom.Element;
import org.jdom.JDOMException;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The XML of the code style, version {@link CodeStyleSettings#CURR_VERSION}. Files of older versions are read by it. The old
 * settings classes know only XML, so it is written too, for them and never into a file.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStyleXml {
    private static final Logger LOG = Logger.getInstance(CodeStyleXml.class);

    private static final String OPTION = "option";
    private static final String NAME = "name";
    private static final String VALUE = "value";
    private static final String PARENT = "parent";
    private static final String OTHER_INDENT_OPTIONS = "OTHER_INDENT_OPTIONS";
    private static final String ADDITIONAL_INDENT_OPTIONS = "ADDITIONAL_INDENT_OPTIONS";
    private static final String FILE_TYPE = "fileType";
    private static final String LANGUAGE_SETTINGS = "codeStyleSettings";
    private static final String LANGUAGE = "language";
    private static final String INDENT_OPTIONS = "indentOptions";
    private static final String ARRANGEMENT = "arrangement";
    private static final String PER_PROJECT_SETTINGS = "PER_PROJECT_SETTINGS";
    private static final String USE_PER_PROJECT_SETTINGS = "USE_PER_PROJECT_SETTINGS";
    private static final String PREFERRED_PROJECT_CODE_STYLE = "PREFERRED_PROJECT_CODE_STYLE";
    private static final String CURRENT_SCHEME_NAME = "CURRENT_SCHEME_NAME";

    /**
     * Options of a language which are written into the element of the indents.
     */
    private static final Set<String> INDENTS = Set.of(
        "INDENT_SIZE",
        "CONTINUATION_INDENT_SIZE",
        "TAB_SIZE",
        "USE_TAB_CHARACTER",
        "SMART_TABS",
        "LABEL_INDENT_SIZE",
        "LABEL_INDENT_ABSOLUTE",
        "USE_RELATIVE_INDENTS",
        "KEEP_INDENTS_ON_EMPTY_LINES",
        "DECLARATION_PARAMETER_INDENT",
        "GENERIC_TYPE_PARAMETER_INDENT",
        "CALL_PARAMETER_INDENT",
        "CHAINED_CALL_INDENT",
        "ARRAY_ELEMENT_INDENT"
    );

    private CodeStyleXml() {
    }

    // region reading

    /**
     * @param element the element of the component of a project
     */
    public static CodeStyleManagerState readManager(Element element) {
        CodeStyleManagerState state = new CodeStyleManagerState();
        for (Element option : element.getChildren(OPTION)) {
            String value = option.getAttributeValue(VALUE);
            switch (String.valueOf(option.getAttributeValue(NAME))) {
                case PER_PROJECT_SETTINGS -> {
                    Element settings = option.getChild(VALUE);
                    if (settings != null) {
                        state.copySettingsFrom(readScheme(settings));
                    }
                }
                case USE_PER_PROJECT_SETTINGS -> state.usePerProjectSettings = Boolean.parseBoolean(value);
                case PREFERRED_PROJECT_CODE_STYLE -> state.preferredScheme = value;
                default -> {
                }
            }
        }
        return state;
    }

    public static CodeStyleSchemesState readSchemes(Element element) {
        CodeStyleSchemesState state = new CodeStyleSchemesState();
        for (Element option : element.getChildren(OPTION)) {
            if (CURRENT_SCHEME_NAME.equals(option.getAttributeValue(NAME))) {
                state.currentScheme = option.getAttributeValue(VALUE);
            }
        }
        return state;
    }

    /**
     * @param element the root of a scheme file, or the element of the settings of a project
     */
    public static CodeStyleSchemeState readScheme(Element element) {
        CodeStyleSchemeState state = new CodeStyleSchemeState();
        state.name = element.getAttributeValue(NAME);
        state.parent = element.getAttributeValue(PARENT);

        Map<String, String> general = new TreeMap<>();
        for (Element child : element.getChildren()) {
            if (!readChild(state, general, child)) {
                state.addXml(JDOMUtil.writeElement(child));
            }
        }
        state.general = general.isEmpty() ? null : general;
        return state;
    }

    /**
     * @return {@code false} if there is more in it than the state has a place for
     */
    private static boolean readChild(CodeStyleSchemeState state, Map<String, String> general, Element child) {
        switch (child.getName()) {
            case OPTION -> {
                if (readOption(child, general)) {
                    return true;
                }
                Element value = child.getChild(VALUE);
                if (value == null || !OTHER_INDENT_OPTIONS.equals(child.getAttributeValue(NAME))) {
                    return false;
                }
                Map<String, String> texts = readOptions(value.getChildren());
                if (texts == null) {
                    return false;
                }
                state.otherIndents = texts.isEmpty() ? null : texts;
                return true;
            }
            case ADDITIONAL_INDENT_OPTIONS -> {
                String extension = child.getAttributeValue(FILE_TYPE);
                Map<String, String> texts = readOptions(child.getChildren());
                if (extension == null || texts == null) {
                    return false;
                }
                state.setFileTypeIndents(extension, texts);
                return true;
            }
            case LANGUAGE_SETTINGS -> {
                return readLanguage(state, child);
            }
            default -> {
                Map<String, String> texts = readOptions(child.getChildren());
                if (texts == null || !child.getAttributes().isEmpty()) {
                    return false;
                }
                state.setGroup(child.getName(), texts);
                return true;
            }
        }
    }

    private static boolean readLanguage(CodeStyleSchemeState state, Element element) {
        String languageId = element.getAttributeValue(LANGUAGE);
        if (languageId == null) {
            return false;
        }

        Map<String, String> texts = new TreeMap<>();
        String arrangement = null;
        for (Element child : element.getChildren()) {
            switch (child.getName()) {
                case INDENT_OPTIONS -> {
                    Map<String, String> indents = readOptions(child.getChildren());
                    if (indents == null) {
                        return false;
                    }
                    texts.putAll(indents);
                }
                case ARRANGEMENT -> arrangement = JDOMUtil.writeElement(child);
                default -> {
                    if (!readOption(child, texts)) {
                        return false;
                    }
                }
            }
        }

        state.setLanguage(languageId, texts);
        if (arrangement != null) {
            state.setArrangement(languageId, arrangement);
        }
        return true;
    }

    /**
     * @return the options of a group. The text of one with elements of its own is its xml
     */
    public static Map<String, String> readGroup(Element element) {
        Map<String, String> texts = new TreeMap<>();
        for (Element child : element.getChildren()) {
            if (!readOption(child, texts)) {
                String name = OPTION.equals(child.getName()) ? child.getAttributeValue(NAME) : child.getName();
                if (name != null) {
                    texts.put(name, JDOMUtil.writeElement(child));
                }
            }
        }
        return texts;
    }

    private static @Nullable Map<String, String> readOptions(List<Element> elements) {
        Map<String, String> texts = new TreeMap<>();
        for (Element element : elements) {
            if (!readOption(element, texts)) {
                return null;
            }
        }
        return texts;
    }

    private static boolean readOption(Element element, Map<String, String> texts) {
        String name = element.getAttributeValue(NAME);
        String value = element.getAttributeValue(VALUE);
        if (!OPTION.equals(element.getName()) || name == null || value == null || !element.getChildren().isEmpty()) {
            return false;
        }
        texts.put(name, value);
        return true;
    }

    // endregion

    // region writing

    /**
     * @return what the old settings are read from
     */
    public static Element writeScheme(CodeStyleSchemeState state) {
        Element element = new Element("code_scheme");
        element.setAttribute(CodeStyleSettings.VERSION_ATTR, String.valueOf(CodeStyleSettings.CURR_VERSION));

        if (state.general != null) {
            writeOptions(element, state.general);
        }
        if (state.otherIndents != null) {
            Element option = new Element(OPTION);
            option.setAttribute(NAME, OTHER_INDENT_OPTIONS);
            Element value = new Element(VALUE);
            writeOptions(value, state.otherIndents);
            option.addContent(value);
            element.addContent(option);
        }
        if (state.xml != null) {
            for (String text : state.xml) {
                addXml(element, text);
            }
        }
        if (state.groups != null) {
            state.groups.forEach((groupId, texts) -> {
                Element group = new Element(groupId);
                writeOptions(group, texts);
                element.addContent(group);
            });
        }
        if (state.fileTypeIndents != null) {
            state.fileTypeIndents.forEach((extension, texts) -> {
                Element indents = new Element(ADDITIONAL_INDENT_OPTIONS);
                indents.setAttribute(FILE_TYPE, extension);
                writeOptions(indents, texts);
                element.addContent(indents);
            });
        }

        Map<String, Map<String, String>> languages = state.languages == null ? Map.of() : state.languages;
        Map<String, String> arrangements = state.arrangements == null ? Map.of() : state.arrangements;
        Map<String, Map<String, String>> all = new TreeMap<>(languages);
        for (String languageId : arrangements.keySet()) {
            all.putIfAbsent(languageId, Map.of());
        }
        all.forEach((languageId, texts) -> element.addContent(writeLanguage(languageId, texts, arrangements.get(languageId))));
        return element;
    }

    private static Element writeLanguage(String languageId, Map<String, String> texts, @Nullable String arrangement) {
        Element element = new Element(LANGUAGE_SETTINGS);
        element.setAttribute(LANGUAGE, languageId);

        Map<String, String> indents = new TreeMap<>();
        Map<String, String> others = new TreeMap<>();
        texts.forEach((name, text) -> (INDENTS.contains(name) ? indents : others).put(name, text));

        writeOptions(element, others);
        if (!indents.isEmpty()) {
            Element indentsElement = new Element(INDENT_OPTIONS);
            writeOptions(indentsElement, indents);
            element.addContent(indentsElement);
        }
        if (arrangement != null) {
            addXml(element, arrangement);
        }
        return element;
    }

    private static void writeOptions(Element parent, Map<String, String> texts) {
        texts.forEach((name, text) -> {
            Element option = new Element(OPTION);
            option.setAttribute(NAME, name);
            option.setAttribute(VALUE, text);
            parent.addContent(option);
        });
    }

    private static void addXml(Element parent, String text) {
        Element element = parse(text);
        if (element != null) {
            parent.addContent(element);
        }
    }

    public static @Nullable Element parse(String text) {
        try {
            return JDOMUtil.load(new StringReader(text)).detach();
        }
        catch (IOException | JDOMException e) {
            LOG.warn("Code style has a broken xml: " + text, e);
            return null;
        }
    }

    // endregion
}
