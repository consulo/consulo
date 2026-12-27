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
package consulo.language.codeStyle.property;

import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleFileLayer;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.arrangement.ArrangementSettings;
import consulo.language.codeStyle.internal.property.CodeStyleBridge;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The code style of one language in a scheme.
 * <p>
 * Only what is set is held here. The value of a property is looked up from the top: what the language does not allow to change,
 * what is set for the file, what is set in the scheme, the default of the language, the inherited property, the default of the property.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStyleValues {
    /**
     * Where the value of a property comes from.
     */
    public enum Source {
        FIXED,
        FILE,
        SCHEME,
        LANGUAGE_DEFAULT,
        INHERITED,
        DEFAULT
    }

    private final CodeStyleSettings mySettings;
    private final CodeStyleDescription myDescription;

    // replaced as a whole on every change, a formatter may read it from another thread
    private volatile Map<CodeStyleProperty<?>, Object> myValues = Map.of();
    private volatile Map<CodeStyleProperty<?>, Object> myOverrides = Map.of();
    // group -> name -> text of options which are not known or do not fit, written back as they were
    private volatile Map<String, Map<String, String>> myUnknown = Map.of();

    public CodeStyleValues(CodeStyleSettings settings, CodeStyleDescription description) {
        mySettings = settings;
        myDescription = description;
    }

    public CodeStyleValues copy(CodeStyleSettings settings) {
        CodeStyleValues copy = new CodeStyleValues(settings, myDescription);
        copy.myValues = myValues;
        copy.myOverrides = myOverrides;
        copy.myUnknown = myUnknown;
        return copy;
    }

    /**
     * Takes over everything the other values have set.
     */
    public void copyFrom(CodeStyleValues values) {
        myUnknown = values.myUnknown;
        change(values.myValues);

        ArrangementSettings arrangement = values.getArrangement();
        CommonCodeStyleSettings settings = mySettings.findOwnCommonSettings(getLanguage());
        if (arrangement != null && settings != null) {
            settings.setArrangementSettings(arrangement.clone());
        }
    }

    public CodeStyleSettings getSettings() {
        return mySettings;
    }

    public CodeStyleDescription getDescription() {
        return myDescription;
    }

    public Language getLanguage() {
        return myDescription.getLanguage();
    }

    /**
     * @return the value the formatter has to use
     */
    public <T> T get(CodeStyleProperty<T> property) {
        T fixed = myDescription.getFixed(property);
        if (fixed != null) {
            return fixed;
        }
        T disabled = property.getValueIfDisabled(this);
        return disabled != null ? disabled : getEnabled(property);
    }

    /**
     * @return the value without asking whether the property is enabled. This is what a page of the settings shows
     */
    public <T> T getEnabled(CodeStyleProperty<T> property) {
        T own = getOwn(property);
        return own != null ? own : getWhenNotOwn(property);
    }

    /**
     * @return the value of the language itself, {@code null} if it is an inherited one or the default of the property
     */
    public <T> @Nullable T getOwn(CodeStyleProperty<T> property) {
        T fixed = myDescription.getFixed(property);
        if (fixed != null) {
            return fixed;
        }
        T override = getOverride(property);
        if (override != null) {
            return override;
        }
        T forFile = getForFile(property);
        if (forFile != null) {
            return forFile;
        }
        T value = getSet(property);
        return value != null ? value : myDescription.getDefault(property);
    }

    /**
     * @return the value the property has when it is not set
     */
    public <T> T getDefault(CodeStyleProperty<T> property) {
        T value = myDescription.getFixed(property);
        if (value == null) {
            value = myDescription.getDefault(property);
        }
        return value != null ? value : getWhenNotOwn(property);
    }

    @SuppressWarnings("unchecked")
    private <T> @Nullable T getOverride(CodeStyleProperty<T> property) {
        // only override() puts a value, so it has the type of the property
        return (T) myOverrides.get(property);
    }

    private <T> @Nullable T getForFile(CodeStyleProperty<T> property) {
        CodeStyleFileLayer layer = mySettings.getFileLayer();
        return layer == null ? null : layer.get(getLanguage(), property);
    }

    private <T> T getWhenNotOwn(CodeStyleProperty<T> property) {
        CodeStyleProperty<T> inherited = property.getInherited();
        if (inherited == null) {
            return property.getDefaultValue();
        }
        return inherited.getGroup() == GeneralCodeStyle.GROUP ? mySettings.getGeneral(inherited) : getEnabled(inherited);
    }

    @SuppressWarnings("unchecked")
    private <T> @Nullable T getSet(CodeStyleProperty<T> property) {
        // only set() puts a value, so it has the type of the property
        return (T) myValues.get(property);
    }

    public <T> void set(CodeStyleProperty<T> property, T value) {
        Map<CodeStyleProperty<?>, Object> values = new HashMap<>(myValues);
        values.put(property, value);
        change(values);
    }

    /**
     * Uses the value for a moment, also when the file tells another one. It is not a part of the scheme and never saved.
     *
     * @param value {@code null} to use the usual one again
     */
    public <T> void override(CodeStyleProperty<T> property, @Nullable T value) {
        Map<CodeStyleProperty<?>, Object> overrides = new HashMap<>(myOverrides);
        if (value == null) {
            overrides.remove(property);
        }
        else {
            overrides.put(property, value);
        }
        myOverrides = overrides;
        CodeStyleBridge.apply(this);
    }

    public void reset(CodeStyleProperty<?> property) {
        Map<CodeStyleProperty<?>, Object> values = new HashMap<>(myValues);
        values.remove(property);
        change(values);
    }

    private void change(Map<CodeStyleProperty<?>, Object> values) {
        myValues = values;
        CodeStyleBridge.apply(this);
    }

    public boolean isSet(CodeStyleProperty<?> property) {
        return myValues.containsKey(property);
    }

    public <T> boolean isDefault(CodeStyleProperty<T> property) {
        return getEnabled(property).equals(getDefault(property));
    }

    public boolean isEnabled(CodeStyleProperty<?> property) {
        return myDescription.getFixed(property) == null && property.getValueIfDisabled(this) == null;
    }

    public Source getSource(CodeStyleProperty<?> property) {
        if (myDescription.getFixed(property) != null) {
            return Source.FIXED;
        }
        if (getForFile(property) != null) {
            return Source.FILE;
        }
        if (isSet(property)) {
            return Source.SCHEME;
        }
        if (myDescription.getDefault(property) != null) {
            return Source.LANGUAGE_DEFAULT;
        }
        return property.getInherited() != null ? Source.INHERITED : Source.DEFAULT;
    }

    /**
     * Takes the values of the language out of the state of a scheme.
     */
    public void readState(CodeStyleSchemeState state) {
        Map<CodeStyleProperty<?>, Object> values = new HashMap<>();
        Map<String, Map<String, String>> unknown = new TreeMap<>();
        for (CodeStylePropertyGroup group : myDescription.getGroups()) {
            Map<String, String> texts = getTexts(state, group);
            if (texts != null) {
                read(group, texts, values, unknown);
            }
        }
        myUnknown = unknown;
        change(values);
    }

    private static void read(
        CodeStylePropertyGroup group,
        Map<String, String> texts,
        Map<CodeStyleProperty<?>, Object> values,
        Map<String, Map<String, String>> unknown
    ) {
        Map<String, String> rest = new LinkedHashMap<>(texts);
        for (CodeStyleProperty<?> property : group.getProperties()) {
            String oldName = property.getOldName();
            String name = oldName != null && !rest.containsKey(property.getName()) ? oldName : property.getName();
            String text = rest.get(name);
            Object value = text == null ? null : property.fromText(text);
            if (value != null) {
                values.put(property, value);
                rest.remove(name);
            }
        }
        if (!rest.isEmpty()) {
            unknown.put(group.getId(), rest);
        }
    }

    private @Nullable Map<String, String> getTexts(CodeStyleSchemeState state, CodeStylePropertyGroup group) {
        return group == StandardCodeStyle.GROUP ? state.getLanguage(getLanguage().getID()) : state.getGroup(group.getId());
    }

    /**
     * Puts what is set into the state of a scheme. A value which is the default anyway is left out.
     */
    public void writeState(CodeStyleSchemeState state) {
        for (CodeStylePropertyGroup group : myDescription.getGroups()) {
            Map<String, String> texts = new TreeMap<>(myUnknown.getOrDefault(group.getId(), Map.of()));
            for (CodeStyleProperty<?> property : group.getProperties()) {
                write(property, texts);
            }
            if (group == StandardCodeStyle.GROUP) {
                state.setLanguage(getLanguage().getID(), texts);
            }
            else {
                state.setGroup(group.getId(), texts);
            }
        }
    }

    private <T> void write(CodeStyleProperty<T> property, Map<String, String> texts) {
        T value = getSet(property);
        // an inherited value may change later, so the same one set by the user has to stay
        if (value != null && (property.getInherited() != null || !value.equals(getDefault(property)))) {
            texts.put(property.getName(), property.toText(value));
        }
    }

    /**
     * @return whether both have the same values set, a default which is set counts as not set
     */
    public boolean isSame(CodeStyleValues other) {
        CodeStyleSchemeState state = new CodeStyleSchemeState();
        writeState(state);
        CodeStyleSchemeState otherState = new CodeStyleSchemeState();
        other.writeState(otherState);
        return state.equals(otherState) && Objects.equals(getArrangement(), other.getArrangement());
    }

    private @Nullable ArrangementSettings getArrangement() {
        CommonCodeStyleSettings settings = mySettings.findOwnCommonSettings(getLanguage());
        return settings == null ? null : settings.getArrangementSettings();
    }
}
