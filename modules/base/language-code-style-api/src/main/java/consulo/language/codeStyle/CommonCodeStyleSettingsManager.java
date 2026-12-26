/*
 * Copyright 2000-2016 JetBrains s.r.o.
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

import consulo.application.Application;
import consulo.application.util.RecursionManager;
import consulo.language.Language;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.setting.LanguageCodeStyleSettingsProvider;
import consulo.logging.Logger;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.jdom.interner.JDOMInterner;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ref.SimpleReference;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.WriteExternalException;
import org.jspecify.annotations.Nullable;
import org.jdom.Content;
import org.jdom.Element;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manages common code style settings for every language using them.
 *
 * @author Rustam Vishnyakov
 */
class CommonCodeStyleSettingsManager {
    private volatile Map<Language, CommonCodeStyleSettings> myCommonSettingsMap;
    private volatile Map<String, Content> myUnknownSettingsMap;

    
    private final CodeStyleSettings myParentSettings;

    static final String COMMON_SETTINGS_TAG = "codeStyleSettings";
    private static final String LANGUAGE_ATTR = "language";

    private static final Logger LOG = Logger.getInstance(CommonCodeStyleSettingsManager.class);

    private static class DefaultsHolder {
        private final static CommonCodeStyleSettings SETTINGS = new CommonCodeStyleSettings(Language.ANY);

        static {
            SETTINGS.setRootSettings(CodeStyleSettings.getDefaults());
        }
    }

    CommonCodeStyleSettingsManager(CodeStyleSettings parentSettings) {
        myParentSettings = parentSettings;
    }

    @Nullable CommonCodeStyleSettings getCommonSettings(@Nullable Language lang) {
        Map<Language, CommonCodeStyleSettings> commonSettingsMap = getCommonSettingsMap();
        Language baseLang = ObjectUtil.notNull(lang, Language.ANY);
        while (baseLang != null) {
            CommonCodeStyleSettings settings = commonSettingsMap.get(baseLang);
            if (settings != null) {
                return settings;
            }
            baseLang = baseLang.getBaseLanguage();
        }
        return null;
    }

    CommonCodeStyleSettings getDefaults() {
        return DefaultsHolder.SETTINGS;
    }

    
    private Map<Language, CommonCodeStyleSettings> getCommonSettingsMap() {
        Map<Language, CommonCodeStyleSettings> commonSettingsMap = myCommonSettingsMap;
        if (commonSettingsMap == null) {
            synchronized (this) {
                commonSettingsMap = myCommonSettingsMap;
                if (commonSettingsMap == null) {
                    commonSettingsMap = initCommonSettingsMap();
                    initNonReadSettings();
                }
            }
        }
        return commonSettingsMap;
    }

    /**
     * Get common code style settings by language name. {@code getCommonSettings(Language)} is a preferred method but
     * sometimes (for example, in plug-ins which do not depend on a specific language support) language settings can be
     * obtained by name.
     *
     * @param languageId The id of the language whose settings must be returned.
     * @return Common code style settings for the given language or a new instance with default values if not found.
     */
    public CommonCodeStyleSettings getCommonSettings(String languageId) {
        Map<Language, CommonCodeStyleSettings> map = getCommonSettingsMap();
        for (Map.Entry<Language, CommonCodeStyleSettings> entry : map.entrySet()) {
            if (languageId.equals(entry.getKey().getID())) {
                return entry.getValue();
            }
        }
        return new CommonCodeStyleSettings(Language.ANY);
    }

    private void initNonReadSettings() {
        for (CodeStyleDescription description : CodeStyleDescription.getAll()) {
            initDescribedSettings(description);
        }

        Application.get().getExtensionPoint(LanguageCodeStyleSettingsProvider.class).forEach(provider -> {
            Language target = provider.getLanguage();
            if (!myCommonSettingsMap.containsKey(target)) {
                CommonCodeStyleSettings initialSettings = safelyGetDefaults(provider);
                if (initialSettings != null) {
                    init(initialSettings, target);
                }
            }
        });
    }

    /**
     * The values of a described language are held by {@link CodeStyleValues}, the settings only follow them.
     */
    private void initDescribedSettings(CodeStyleDescription description) {
        CommonCodeStyleSettings settings = new CommonCodeStyleSettings(description.getLanguage());
        settings.initIndentOptions();
        init(settings, description.getLanguage());
    }

    /**
     * @return the settings of exactly this language, not the ones of a language it is based on
     */
    @Nullable CommonCodeStyleSettings getOwnCommonSettings(Language language) {
        return getCommonSettingsMap().get(language);
    }

    /**
     * Removes and returns the kept settings of a language which was not known when they were read.
     */
    @Nullable Element takeUnknownSettings(String languageId) {
        synchronized (this) {
            getCommonSettingsMap();
            return (Element)myUnknownSettingsMap.remove(languageId);
        }
    }

    Collection<CommonCodeStyleSettings> getAllSettings() {
        return getCommonSettingsMap().values();
    }

    void putUnknownSettings(String languageId, Element element) {
        synchronized (this) {
            getCommonSettingsMap();
            myUnknownSettingsMap.put(languageId, JDOMInterner.internElement(element));
        }
    }

    private void init(CommonCodeStyleSettings initialSettings, Language target) {
        initialSettings.setRootSettings(myParentSettings);
        registerCommonSettings(target, initialSettings);
    }

    private Map<Language, CommonCodeStyleSettings> initCommonSettingsMap() {
        Map<Language, CommonCodeStyleSettings> map = new LinkedHashMap<>();
        myCommonSettingsMap = map;
        myUnknownSettingsMap = new LinkedHashMap<>();
        return map;
    }

    private void registerCommonSettings(Language lang, CommonCodeStyleSettings settings) {
        synchronized (this) {
            if (!myCommonSettingsMap.containsKey(lang)) {
                myCommonSettingsMap.put(lang, settings);
                settings.getRootSettings(); // check not null
            }
        }
    }

    
    /**
     * Adds settings of languages of a plugin loaded at runtime, read from the kept unknown settings if there are any.
     */
    void addPluginLanguageSettings() {
        synchronized (this) {
            if (myCommonSettingsMap == null) {
                return;
            }

            for (CodeStyleDescription description : CodeStyleDescription.getAll()) {
                initDescribedSettings(description);
            }

            Map<Language, CommonCodeStyleSettings> map = new LinkedHashMap<>(myCommonSettingsMap);
            Application.get().getExtensionPoint(LanguageCodeStyleSettingsProvider.class).forEachExtensionSafe(provider -> {
                Language target = provider.getLanguage();
                if (map.containsKey(target)) {
                    return;
                }

                CommonCodeStyleSettings settings = safelyGetDefaults(provider);
                if (settings == null) {
                    return;
                }

                if (myUnknownSettingsMap.get(target.getID()) instanceof Element unknown) {
                    try {
                        settings.readExternal(unknown);
                        myUnknownSettingsMap.remove(target.getID());
                    }
                    catch (InvalidDataException e) {
                        LOG.error(e);
                    }
                }
                settings.setRootSettings(myParentSettings);
                map.put(target, settings);
            });
            myCommonSettingsMap = map;
        }
    }

    /**
     * Settings of languages of a plugin unloaded at runtime are kept as unknown settings, so they are saved and come back
     * with the plugin.
     */
    void removePluginLanguageSettings(ClassLoader classLoader) {
        synchronized (this) {
            if (myCommonSettingsMap == null) {
                return;
            }

            Map<Language, CommonCodeStyleSettings> map = new LinkedHashMap<>(myCommonSettingsMap);
            boolean changed = map.entrySet().removeIf(entry -> {
                Language language = entry.getKey();
                if (language.getClass().getClassLoader() != classLoader) {
                    return false;
                }

                Element element = new Element(COMMON_SETTINGS_TAG);
                try {
                    entry.getValue().writeExternal(element);
                }
                catch (WriteExternalException e) {
                    LOG.error(e);
                }
                element.setAttribute(LANGUAGE_ATTR, language.getID());
                if (!element.getChildren().isEmpty()) {
                    myUnknownSettingsMap.put(language.getID(), JDOMInterner.internElement(element));
                }
                return true;
            });
            if (changed) {
                myCommonSettingsMap = map;
            }
        }
    }

    public CommonCodeStyleSettingsManager clone(CodeStyleSettings parentSettings) {
        synchronized (this) {
            CommonCodeStyleSettingsManager settingsManager = new CommonCodeStyleSettingsManager(parentSettings);
            if (myCommonSettingsMap != null && !myCommonSettingsMap.isEmpty()) {
                settingsManager.initCommonSettingsMap();
                for (Map.Entry<Language, CommonCodeStyleSettings> entry : myCommonSettingsMap.entrySet()) {
                    CommonCodeStyleSettings clonedSettings = entry.getValue().clone(parentSettings);
                    settingsManager.registerCommonSettings(entry.getKey(), clonedSettings);
                }
                // no need to clone, myUnknownSettingsMap contains immutable elements
                settingsManager.myUnknownSettingsMap.putAll(myUnknownSettingsMap);
            }
            return settingsManager;
        }
    }

    public void readExternal(Element element) throws InvalidDataException {
        synchronized (this) {
            initCommonSettingsMap();
            for (Element commonSettingsElement : element.getChildren(COMMON_SETTINGS_TAG)) {
                String languageId = commonSettingsElement.getAttributeValue(LANGUAGE_ATTR);
                if (!StringUtil.isEmpty(languageId)) {
                    Language target = Language.findLanguageByID(languageId);
                    boolean isKnownLanguage = target != null;
                    if (isKnownLanguage) {
                        LanguageCodeStyleSettingsProvider provider = LanguageCodeStyleSettingsProvider.forLanguage(target);
                        if (provider != null) {
                            CommonCodeStyleSettings settings = safelyGetDefaults(provider);
                            if (settings != null) {
                                settings.readExternal(commonSettingsElement);
                                init(settings, target);
                            }
                        }
                        else {
                            isKnownLanguage = false;
                        }
                    }
                    if (!isKnownLanguage) {
                        myUnknownSettingsMap.put(languageId, JDOMInterner.internElement(commonSettingsElement));
                    }
                }
            }
            initNonReadSettings();
        }
    }

    private static CommonCodeStyleSettings safelyGetDefaults(LanguageCodeStyleSettingsProvider provider) {
        SimpleReference<CommonCodeStyleSettings> defaultSettingsRef = RecursionManager.doPreventingRecursion(
            provider,
            true,
            () -> SimpleReference.create(provider.getDefaultCommonSettings())
        );
        if (defaultSettingsRef == null) {
            LOG.error(provider.getClass().getCanonicalName() + ".getDefaultCommonSettings() recursively creates root settings.");
            return null;
        }
        else {
            CommonCodeStyleSettings defaultSettings = defaultSettingsRef.get();
            if (defaultSettings instanceof CodeStyleSettings) {
                LOG.error(
                    provider.getClass().getName() + ".getDefaultCommonSettings() creates root CodeStyleSettings " +
                        "instead of CommonCodeStyleSettings"
                );
            }
            return defaultSettings;
        }
    }

    public void writeExternal(Element element) throws WriteExternalException {
        synchronized (this) {
            if (myCommonSettingsMap == null) {
                return;
            }

            Map<String, Language> idToLang = new HashMap<>();
            for (Language language : myCommonSettingsMap.keySet()) {
                idToLang.put(language.getID(), language);
            }

            String[] languages = ArrayUtil.toStringArray(ContainerUtil.union(myUnknownSettingsMap.keySet(), idToLang.keySet()));
            Arrays.sort(languages);
            for (String id : languages) {
                Language language = idToLang.get(id);
                if (language != null) {
                    CommonCodeStyleSettings commonSettings = myCommonSettingsMap.get(language);
                    Element commonSettingsElement = new Element(COMMON_SETTINGS_TAG);
                    commonSettings.writeExternal(commonSettingsElement);
                    commonSettingsElement.setAttribute(LANGUAGE_ATTR, language.getID());
                    if (!commonSettingsElement.getChildren().isEmpty()) {
                        element.addContent(commonSettingsElement);
                    }
                }
                else {
                    Content unknown = myUnknownSettingsMap.get(id);
                    if (unknown != null) {
                        element.addContent(unknown.clone());
                    }
                }
            }
        }
    }

    @Override
    @SuppressWarnings("EqualsHashCode")
    public boolean equals(@Nullable Object obj) {
        if (obj == this) {
            return true;
        }
        if (obj instanceof CommonCodeStyleSettingsManager that) {
            if (getCommonSettingsMap().size() != that.getCommonSettingsMap().size()
                || myUnknownSettingsMap.size() != that.myUnknownSettingsMap.size()) {
                return false;
            }
            for (Language language : myCommonSettingsMap.keySet()) {
                CommonCodeStyleSettings theseSettings = myCommonSettingsMap.get(language);
                CommonCodeStyleSettings otherSettings = that.getCommonSettings(language);
                if (!theseSettings.equals(otherSettings)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }
}
