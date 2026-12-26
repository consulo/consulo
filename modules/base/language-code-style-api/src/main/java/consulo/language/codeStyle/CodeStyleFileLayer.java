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
package consulo.language.codeStyle;

import consulo.component.util.ModificationTracker;
import consulo.language.Language;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.StandardCodeStyle;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What a {@link CodeStyleSettingsModifier} changes for one file. It lies above the values of the scheme and below the ones a language does
 * not allow to change, and holds only what the modifier has set.
 *
 * @author VISTALL
 * @see CodeStyleSettings#getFileLayer()
 * @since 2026-12-27
 */
public final class CodeStyleFileLayer {
    private final CodeStyleSettingsModifier myModifier;
    private final Map<CodeStyleProperty<?>, Object> myCommonValues = new HashMap<>();
    // by the language which has the settings
    private final Map<Language, Map<CodeStyleProperty<?>, Object>> myLanguageValues = new HashMap<>();
    private final List<Consumer<CodeStyleSettings>> myChanges = new ArrayList<>();
    private final List<ModificationTracker> myDependencies = new ArrayList<>();

    public CodeStyleFileLayer(CodeStyleSettingsModifier modifier) {
        myModifier = modifier;
    }

    /**
     * @return the modifier which has filled the layer
     */
    public CodeStyleSettingsModifier getModifier() {
        return myModifier;
    }

    /**
     * Sets a value for every language of the file. A value set for a language itself goes before it.
     */
    public <T> void set(CodeStyleProperty<T> property, T value) {
        myCommonValues.put(property, value);
    }

    public <T> void set(Language language, CodeStyleProperty<T> property, T value) {
        myLanguageValues.computeIfAbsent(getOwner(language), key -> new HashMap<>()).put(property, value);
    }

    /**
     * @param language {@code null} to set the value for every language
     * @return {@code false} if the text is not a value of the property, nothing is changed then
     */
    public <T> boolean setFromText(@Nullable Language language, CodeStyleProperty<T> property, String text) {
        T value = property.fromText(text);
        if (value == null) {
            return false;
        }
        if (language == null) {
            set(property, value);
        }
        else {
            set(language, property, value);
        }
        return true;
    }

    /**
     * For a code style which is made as a whole, for example of the config of another formatter: the change may do anything with the
     * settings, also with the ones of a language which is not described by properties. It is called with a copy made for the file, after
     * the values of the layer are applied. The indents are taken as they are then, nothing is found out from the text of the file.
     */
    public void changeSettings(Consumer<CodeStyleSettings> change) {
        myChanges.add(change);
    }

    void applyChanges(CodeStyleSettings settings) {
        for (Consumer<CodeStyleSettings> change : myChanges) {
            change.accept(settings);
        }
    }

    /**
     * @param language {@code null} for the value of a file which has no settings of its own
     * @return the value, {@code null} if the layer does not change it
     */
    @SuppressWarnings("unchecked")
    public <T> @Nullable T get(@Nullable Language language, CodeStyleProperty<T> property) {
        // only set() puts a value, so it has the type of the property
        if (language != null) {
            Map<CodeStyleProperty<?>, Object> values = myLanguageValues.get(getOwner(language));
            T value = values == null ? null : (T) values.get(property);
            if (value != null) {
                return value;
            }
        }
        return (T) myCommonValues.get(property);
    }

    /**
     * @return whether the layer tells how to indent, there is nothing to find out from the text of the file then
     */
    public boolean hasIndents(@Nullable Language language) {
        return !myChanges.isEmpty()
            || get(language, StandardCodeStyle.INDENT_SIZE) != null
            || get(language, StandardCodeStyle.USE_TAB_CHARACTER) != null;
    }

    /**
     * @return the languages which have a value of their own
     */
    public Set<Language> getLanguages() {
        return Collections.unmodifiableSet(myLanguageValues.keySet());
    }

    public boolean isEmpty() {
        return myCommonValues.isEmpty() && myLanguageValues.isEmpty() && myChanges.isEmpty();
    }

    /**
     * The layer is made anew when the dependency changes, also when nothing was set.
     */
    public void addDependency(ModificationTracker dependency) {
        myDependencies.add(dependency);
    }

    public List<ModificationTracker> getDependencies() {
        return Collections.unmodifiableList(myDependencies);
    }

    /**
     * A dialect has the settings of the language it is based on.
     */
    private static Language getOwner(Language language) {
        CodeStyleDescription description = CodeStyleDescription.forLanguage(language);
        return description == null ? language : description.getLanguage();
    }
}
