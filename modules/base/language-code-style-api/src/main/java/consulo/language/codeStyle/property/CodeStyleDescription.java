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

import consulo.application.Application;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.DocCommentSettings;
import consulo.language.codeStyle.internal.property.PropertyDocCommentSettings;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Everything the platform knows about the code style of a language, filled by {@link LanguageCodeStyleProvider#describe}.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStyleDescription {
    /**
     * Defaults of the language where they differ from the ones of the properties.
     */
    public final class Defaults {
        private Defaults() {
        }

        public <T> Defaults set(CodeStyleProperty<T> property, T value) {
            myDefaults.put(property, value);
            return this;
        }
    }

    private static final ExtensionPointCacheKey<LanguageCodeStyleProvider, Map<Language, CodeStyleDescription>> KEY =
        ExtensionPointCacheKey.create("CodeStyleDescription", walker -> {
            Map<Language, CodeStyleDescription> result = new LinkedHashMap<>();
            walker.walk(provider -> {
                CodeStyleDescription description = new CodeStyleDescription(provider.getLanguage());
                provider.describe(description);
                result.put(provider.getLanguage(), description);
            });
            return result;
        });

    private final Language myLanguage;
    private final List<CodeStylePropertyGroup> myGroups = new ArrayList<>();
    private final Map<CodeStyleProperty<?>, Object> myDefaults = new HashMap<>();
    private final Map<CodeStyleProperty<?>, Object> myFixed = new HashMap<>();
    private final Map<CodeStylePageType, CodeStylePage> myPages = new LinkedHashMap<>();
    private String myExternalId;
    private Function<CodeStyleValues, DocCommentSettings> myDocCommentSettings = values -> DocCommentSettings.DEFAULTS;
    private Consumer<PsiFile> mySamplePreparation = file -> {
    };
    private BiFunction<PsiFile, CodeStyleSettings, String> mySampleCompletion = (file, settings) -> file.getText();

    public CodeStyleDescription(Language language) {
        myLanguage = language;
        myExternalId = getDefaultExternalId(language);
        myGroups.add(StandardCodeStyle.GROUP);
    }

    /**
     * @return the name of the language in the keys of {@code .editorconfig} when it does not give another one
     */
    public static String getDefaultExternalId(Language language) {
        return language.getID().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "-");
    }

    /**
     * @return the description of the language or of the nearest language it is based on, {@code null} if there is none
     */
    public static @Nullable CodeStyleDescription forLanguage(Language language) {
        Map<Language, CodeStyleDescription> descriptions = getDescriptions();
        for (Language current = language; current != null; current = current.getBaseLanguage()) {
            CodeStyleDescription description = descriptions.get(current);
            if (description != null) {
                return description;
            }
        }
        return null;
    }

    public static Collection<CodeStyleDescription> getAll() {
        return getDescriptions().values();
    }

    private static Map<Language, CodeStyleDescription> getDescriptions() {
        return Application.get().getExtensionPoint(LanguageCodeStyleProvider.class).getOrBuildCache(KEY);
    }

    /**
     * Adds the own properties of the language. The standard ones are always there.
     */
    public CodeStyleDescription group(CodeStylePropertyGroup group) {
        myGroups.add(group);
        return this;
    }

    public Defaults defaults() {
        return new Defaults();
    }

    /**
     * The language allows no other value, neither the settings nor a file can change it.
     */
    public <T> CodeStyleDescription fixed(CodeStyleProperty<T> property, T value) {
        myFixed.put(property, value);
        return this;
    }

    /**
     * The name of the language in the keys of {@code .editorconfig}, its id in lower case when it is not given.
     */
    public CodeStyleDescription externalId(String externalId) {
        myExternalId = externalId;
        return this;
    }

    /**
     * The options of the documentation comments, the actions of the platform ask them.
     *
     * @param keepEmptyTags one for every kind of tag
     */
    public CodeStyleDescription docComments(
        CodeStyleProperty<Boolean> formattingEnabled,
        CodeStyleProperty<Boolean> leadingAsterisk,
        List<CodeStyleProperty<Boolean>> keepEmptyTags
    ) {
        myDocCommentSettings = values -> new PropertyDocCommentSettings(values, formattingEnabled, leadingAsterisk, keepEmptyTags);
        return this;
    }

    /**
     * Called with the file of a sample before it is formatted, to allow everything the language has in it.
     */
    public CodeStyleDescription prepareSample(Consumer<PsiFile> prepare) {
        mySamplePreparation = prepare;
        return this;
    }

    /**
     * Called with the file of a sample after it was formatted, for the options which are not applied by the formatter itself but by a
     * {@link consulo.language.codeStyle.PostFormatProcessor}: a sample has no document such a processor could change.
     *
     * @param complete gives the text which is shown
     */
    public CodeStyleDescription completeSample(BiFunction<PsiFile, CodeStyleSettings, String> complete) {
        mySampleCompletion = complete;
        return this;
    }

    /**
     * Adds the page of the indents with the given properties, more can be added to the section which is returned.
     *
     * @see StandardIndents
     */
    public CodeStylePage.Section indents(List<CodeStyleProperty<?>> properties) {
        CodeStylePage.Section section = page(StandardCodeStylePages.INDENTS).section(LocalizeValue.empty());
        for (CodeStyleProperty<?> property : properties) {
            if (property == StandardCodeStyle.SMART_TABS) {
                section.child(property);
            }
            else {
                section.add(property);
            }
        }
        return section;
    }

    /**
     * @return the page of the type, added on the first call
     */
    public CodeStylePage page(CodeStylePageType type) {
        return myPages.computeIfAbsent(type, CodeStylePage::new);
    }

    public Language getLanguage() {
        return myLanguage;
    }

    public String getExternalId() {
        return myExternalId;
    }

    public DocCommentSettings getDocCommentSettings(CodeStyleValues values) {
        return myDocCommentSettings.apply(values);
    }

    public Consumer<PsiFile> getSamplePreparation() {
        return mySamplePreparation;
    }

    public BiFunction<PsiFile, CodeStyleSettings, String> getSampleCompletion() {
        return mySampleCompletion;
    }

    public List<CodeStylePropertyGroup> getGroups() {
        return Collections.unmodifiableList(myGroups);
    }

    public Collection<CodeStylePage> getPages() {
        return Collections.unmodifiableCollection(myPages.values());
    }

    public boolean hasPage(CodeStylePageType type) {
        return myPages.containsKey(type);
    }

    /**
     * A property of the language itself goes before a standard one of the same name.
     */
    public @Nullable CodeStyleProperty<?> findByExternalName(String name) {
        for (CodeStylePropertyGroup group : myGroups.reversed()) {
            CodeStyleProperty<?> property = group.findByExternalName(name);
            if (property != null) {
                return property;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    <T> @Nullable T getDefault(CodeStyleProperty<T> property) {
        return (T) myDefaults.get(property);
    }

    @SuppressWarnings("unchecked")
    <T> @Nullable T getFixed(CodeStyleProperty<T> property) {
        return (T) myFixed.get(property);
    }
}
