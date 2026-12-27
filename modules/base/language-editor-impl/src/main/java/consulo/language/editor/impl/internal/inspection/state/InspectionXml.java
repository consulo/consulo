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
package consulo.language.editor.impl.internal.inspection.state;

import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.internal.TextAttributesState;
import consulo.ui.color.ColorValue;
import consulo.util.jdom.JDOMUtil;
import consulo.util.xml.serializer.JDOMExternalizableStringList;
import consulo.util.xml.serializer.JDOMExternalizerUtil;
import org.jdom.Attribute;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Reads the XML older versions wrote: profiles, severities, and the choice of a project.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class InspectionXml {
    public static final String PROFILE = "profile";

    private static final String TOOL = "inspection_tool";
    private static final String TOOL_NAME = "class";
    private static final String SCOPE = "scope";
    private static final String NAME = "name";
    private static final String ENABLED = "enabled";
    private static final String ENABLED_BY_DEFAULT = "enabled_by_default";
    private static final String LEVEL = "level";
    private static final String OPTIONS = "options";
    private static final Set<String> OWN_ATTRIBUTES = Set.of(TOOL_NAME, NAME, ENABLED, ENABLED_BY_DEFAULT, LEVEL);

    private InspectionXml() {
    }

    /**
     * @param root of a file, or the element of the profile in it
     */
    public static InspectionProfileState readProfile(Element root) {
        Element profile = root;
        if (root.getName().equals("component")) {
            profile = root.getChild(PROFILE);
            if (profile == null) {
                throw new IllegalArgumentException("There is no inspection profile");
            }
        }

        InspectionProfileState state = new InspectionProfileState();
        state.name = readProfileName(profile);
        String description = profile.getChildText("description");
        state.description = description == null || description.isBlank() ? null : description;
        state.locked = Boolean.parseBoolean(profile.getAttributeValue("is_locked"));

        // before it had a version, a profile had other names for the inspections
        if (profile.getAttributeValue("version") != null) {
            Map<String, InspectionToolSettingsState> tools = new TreeMap<>();
            for (Element tool : profile.getChildren(TOOL)) {
                String toolName = tool.getAttributeValue(TOOL_NAME);
                if (toolName != null) {
                    tools.put(toolName, readTool(tool));
                }
            }
            state.tools = tools.isEmpty() ? null : tools;
        }
        return state;
    }

    public static String readProfileName(Element profile) {
        String name = JDOMExternalizerUtil.readField(profile, "myName");
        return name == null ? profile.getAttributeValue("profile_name", "unnamed") : name;
    }

    private static InspectionToolSettingsState readTool(Element element) {
        InspectionToolSettingsState state = new InspectionToolSettingsState();
        readOptions(element, state);
        String enabledByDefault = element.getAttributeValue(ENABLED_BY_DEFAULT);
        if (enabledByDefault != null && Boolean.parseBoolean(enabledByDefault) != state.enabled) {
            state.enabledByDefault = !state.enabled;
        }

        List<InspectionScopeState> scopes = new ArrayList<>();
        for (Element scope : element.getChildren(SCOPE)) {
            InspectionScopeState scopeState = new InspectionScopeState();
            scopeState.name = scope.getAttributeValue(NAME);
            if (scopeState.name != null) {
                readOptions(scope, scopeState);
                scopes.add(scopeState);
            }
        }
        state.scopes = scopes.isEmpty() ? null : scopes;
        return state;
    }

    private static void readOptions(Element element, InspectionToolOptionsState state) {
        state.enabled = Boolean.parseBoolean(element.getAttributeValue(ENABLED));
        state.level = element.getAttributeValue(LEVEL);

        Element options = new Element(OPTIONS);
        for (Attribute attribute : element.getAttributes()) {
            if (!OWN_ATTRIBUTES.contains(attribute.getName())) {
                options.setAttribute(attribute.clone());
            }
        }
        for (Element child : element.getChildren()) {
            if (!child.getName().equals(SCOPE)) {
                options.addContent(child.clone());
            }
        }
        state.xml = writeOptions(options);
    }

    /**
     * @return {@code null} if there is nothing in the element
     */
    static @Nullable String writeOptions(Element options) {
        return options.getAttributes().isEmpty() && options.getChildren().isEmpty() ? null : JDOMUtil.writeElement(options);
    }

    static Element newOptions() {
        return new Element(OPTIONS);
    }

    /**
     * @param state gets the severities
     */
    public static <S extends SeveritiesState> S readSeverities(Element element, S state) {
        List<SeverityState> severities = new ArrayList<>();
        for (Element info : element.getChildren("info")) {
            String name = JDOMExternalizerUtil.readField(info, "myName");
            Integer value = readInteger(JDOMExternalizerUtil.readField(info, "myVal"));
            if (name == null || value == null) {
                continue;
            }

            SeverityState severity = new SeverityState();
            severity.name = name;
            severity.value = value;
            severity.key = readKey(info, name);
            ColorValue color = TextAttributesState.toColor(info.getAttributeValue("color"));
            severity.color = TextAttributesState.toText(color);
            severity.attributes = TextAttributesState.of(new TextAttributes(info));
            severities.add(severity);
        }
        state.severities = severities.isEmpty() ? null : severities;

        JDOMExternalizableStringList order = new JDOMExternalizableStringList();
        order.readExternal(element);
        state.severityOrder = order.isEmpty() ? null : new ArrayList<>(order);
        return state;
    }

    private static @Nullable Integer readInteger(@Nullable String text) {
        try {
            return text == null ? null : Integer.valueOf(text);
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * @return {@code null} if the key has the name of the severity
     */
    private static @Nullable String readKey(Element info, String severityName) {
        String key = JDOMExternalizerUtil.readField(info, "myExternalName");
        return key == null || key.equals(severityName) ? null : key;
    }

    public static ProjectInspectionState readProject(Element settings) {
        ProjectInspectionState state = readSeverities(settings, new ProjectInspectionState());
        String profile = JDOMExternalizerUtil.readField(settings, "PROJECT_PROFILE");
        if (profile != null) {
            state.profile = profile;
        }
        state.useProjectProfile = !"false".equals(JDOMExternalizerUtil.readField(settings, "USE_PROJECT_PROFILE"));
        return state;
    }
}
