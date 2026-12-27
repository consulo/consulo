/*
 * Copyright 2000-2015 JetBrains s.r.o.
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

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.colorScheme.*;
import consulo.colorScheme.event.EditorColorsListener;
import consulo.colorScheme.internal.EditorColorsManagerInternal;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.component.internal.JsonSchemeProcessor;
import consulo.component.persist.*;
import consulo.component.persist.scheme.SchemeManager;
import consulo.component.persist.scheme.SchemeManagerFactory;
import consulo.container.plugin.PluginId;
import consulo.container.plugin.PluginManager;
import consulo.logging.Logger;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.awt.ComponentTreeEventDispatcher;
import consulo.ui.style.Style;
import consulo.ui.style.StyleManager;
import consulo.util.lang.StringUtil;
import consulo.util.xml.serializer.annotation.OptionTag;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.net.URL;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Singleton
@State(name = "EditorColorsManagerImpl",
    // make roamingType per platform, due user can use light laf on one platform, and dark on other
    storages = @Storage(value = "colors.scheme.xml", roamingType = RoamingType.PER_OS), additionalExportFile = EditorColorsManagerImpl.FILE_SPEC)
@ServiceImpl
public class EditorColorsManagerImpl implements EditorColorsManagerInternal, PersistentStateComponent<EditorColorsManagerImpl.State> {
    private static final Logger LOG = Logger.getInstance(EditorColorsManagerImpl.class);

    private static final String SCHEME_NODE_NAME = "scheme";
    private static final String DEFAULT_NAME = "Default";
    static final String FILE_SPEC = StoragePathMacros.ROOT_CONFIG + "/colors";

    private final ComponentTreeEventDispatcher<EditorColorsListener> myTreeDispatcher =
        ComponentTreeEventDispatcher.create(EditorColorsListener.class);

    private final SchemeManager<EditorColorsScheme, EditorColorsSchemeImpl> mySchemeManager;
    private final FontPreferencesManager myFontPreferencesManager;
    private State myState = new State();
    // they stay as they are, the scheme manager has an editable copy of each one with the same name
    private final Map<String, EditorColorsScheme> myDefaultColorsSchemes = new LinkedHashMap<>();

    @Inject
    public EditorColorsManagerImpl(Application application, SchemeManagerFactory schemeManagerFactory, FontPreferencesManager fontPreferencesManager) {
        myFontPreferencesManager = fontPreferencesManager;
        mySchemeManager =
            schemeManagerFactory.createSchemeManager(FILE_SPEC, new JsonSchemeProcessor<EditorColorsScheme, EditorColorsSchemeImpl, ColorSchemeState>() {
                @Override
                public Class<ColorSchemeState> getStateClass() {
                    return ColorSchemeState.class;
                }

                @Override
                public List<String> getOldExtensions() {
                    return List.of(".icls", ".xml");
                }

                @Override
                public ColorSchemeState readXmlState(Element element) {
                    return ColorSchemeXml.read(element);
                }

                @Override
                public EditorColorsSchemeImpl readState(ColorSchemeState state) {
                    return EditorColorsSchemeImpl.read(state, EditorColorsManagerImpl.this, myFontPreferencesManager);
                }

                @Override
                public void initScheme(EditorColorsSchemeImpl scheme) {
                    // a file of an older version has more in it than what is different from the parent, that alone is not a change
                    scheme.markRead();
                }

                @Override
                public State getState(EditorColorsSchemeImpl scheme) {
                    return scheme.isUnchangedSinceRead() ? State.UNCHANGED : State.POSSIBLY_CHANGED;
                }

                @Override
                public @Nullable ColorSchemeState writeState(EditorColorsSchemeImpl scheme) {
                    scheme.forgetReadState();
                    return myDefaultColorsSchemes.containsKey(scheme.getName()) && !differsFromBundled(scheme) ? null : scheme.writeState();
                }

                @Override
                public void onSchemeDeleted(EditorColorsSchemeImpl scheme) {
                    EditorColorsScheme copy = createBundledCopy(scheme.getName());
                    if (copy != null) {
                        mySchemeManager.addNewScheme(copy, true);
                    }
                }

                @Override
                public void onCurrentSchemeChanged(EditorColorsSchemeImpl newCurrentScheme) {
                    fireChanges(mySchemeManager.getCurrentScheme());
                }


                @Override
                public String getName(EditorColorsScheme immutableElement) {
                    return immutableElement.getName();
                }
            }, RoamingType.DEFAULT);

        // Load default schemes from providers
        application.getExtensionPoint(BundledColorSchemeProvider.class).forEachExtensionSafe(provider -> {
            for (String colorSchemeFile : provider.getColorSchemeFiles()) {
                URL resource = provider.getClass().getResource(colorSchemeFile);
                if (resource == null) {
                    throw new IllegalArgumentException("Can't find resource: " + colorSchemeFile);
                }

                mySchemeManager.loadBundledScheme(resource, element -> {
                    DefaultColorsScheme defaultColorsScheme =
                        DefaultColorsScheme.read(element, myDefaultColorsSchemes, EditorColorsManagerImpl.this, myFontPreferencesManager);

                    myDefaultColorsSchemes.put(defaultColorsScheme.getName(), defaultColorsScheme);
                    return defaultColorsScheme.createEditableCopy();
                });
            }
        });

        application.getExtensionPoint(EditorColorSchemeExtender.class).forEachExtensionSafe(it -> {
            EditorColorsScheme editorColorsScheme = myDefaultColorsSchemes.get(it.getColorSchemeId());
            Class<? extends EditorColorSchemeExtender> providerClass = it.getClass();
            PluginId pluginId = PluginManager.getPlugin(providerClass).getPluginId();

            if (editorColorsScheme == null) {
                LOG.warn("Cannot find scheme: " + it.getColorSchemeId() + " from plugin: " + pluginId);
                return;
            }

            AbstractColorsScheme scheme = (AbstractColorsScheme) editorColorsScheme;

            var builder = new EditorColorSchemeExtender.Builder() {
                boolean finished;

                @Override
                public void add(EditorColorKey key, ColorValue colorValue) {
                    if (finished) {
                        throw new IllegalArgumentException("Can't add new keys. Builder closed");
                    }

                    if (!scheme.setColorValueIfNew(key, colorValue)) {
                        LOG.error("Failed to override color by key " + key + ". Plugin: " + pluginId + ", Class: " + providerClass);
                    }
                }

                @Override
                public void add(TextAttributesKey key, AttributesFlyweight attributes) {
                    if (finished) {
                        throw new IllegalArgumentException("Can't add new keys. Builder closed");
                    }

                    TextAttributes textAttributes = TextAttributes.fromFlyweight(attributes);
                    if (!scheme.setTextAttributesIfNew(key, textAttributes)) {
                        LOG.error("Failed to override text attributes by key " + key + ". Plugin: " + pluginId + ", Class: " + providerClass);
                    }
                }

                @Override
                public void add(TextAttributesKey key, TextAttributesKey baseAttributes, AttributesFlyweight attributes) {
                    if (finished) {
                        throw new IllegalArgumentException("Can't add new keys. Builder closed");
                    }

                    TextAttributes textAttributes = TextAttributes.fromFlyweight(attributes);

                    TextAttributes baseTextAttributes = scheme.getAttributes(baseAttributes);

                    if (!scheme.setTextAttributesIfNew(key, TextAttributes.merge(baseTextAttributes, textAttributes))) {
                        LOG.error("Failed to override text attributes by key " + key + ". Plugin: " + pluginId + ", Class: " + providerClass);
                    }
                }
            };

            it.extend(builder);

            builder.finished = true;
        });

        // the bundled schemes are complete, what is saved is compared with them
        mySchemeManager.loadSchemes();

        setGlobalSchemeInner(getDefaultSchemeFromStyle());
    }

    static class State {
        public boolean USE_ONLY_MONOSPACED_FONTS = true;

        @OptionTag(tag = "global_color_scheme", nameAttribute = "", valueAttribute = "name")
        public String colorScheme;
    }

    public TextAttributes getDefaultAttributes(TextAttributesKey key) {
        // It is reasonable to fetch attributes from Default color scheme. Otherwise if we launch IDE and then
        // try switch from custom colors scheme (e.g. with dark background) to default one. Editor will show
        // incorrect highlighting with "traces" of color scheme which was active during IDE startup.
        return getDefaultSchemeFromStyle().getAttributes(key);
    }

    @Override
    public void addColorsScheme(EditorColorsScheme scheme) {
        if (!StringUtil.isEmpty(scheme.getName())) {
            mySchemeManager.addNewScheme(scheme, true);
        }
    }

    @Override
    public void setSchemes(Collection<? extends EditorColorsScheme> schemes) {
        Map<String, EditorColorsScheme> allSchemes = new LinkedHashMap<>();
        for (EditorColorsScheme scheme : schemes) {
            allSchemes.put(scheme.getName(), scheme);
        }
        for (String name : myDefaultColorsSchemes.keySet()) {
            allSchemes.computeIfAbsent(name, this::createBundledCopy);
        }
        mySchemeManager.setSchemes(allSchemes.values());
    }

    @Override

    public Map<String, EditorColorsScheme> getBundledSchemes() {
        return myDefaultColorsSchemes;
    }

    @Override
    public @Nullable EditorColorsScheme createBundledCopy(String name) {
        return myDefaultColorsSchemes.get(name) instanceof DefaultColorsScheme scheme ? scheme.createEditableCopy() : null;
    }

    @Override
    public boolean differsFromBundled(EditorColorsScheme scheme) {
        return !(myDefaultColorsSchemes.get(scheme.getName()) instanceof DefaultColorsScheme bundledScheme)
            || !(scheme instanceof EditorColorsSchemeImpl editableScheme)
            || editableScheme.differsFrom(bundledScheme);
    }


    @Override
    public EditorColorsScheme[] getAllSchemes() {
        List<EditorColorsScheme> schemes = mySchemeManager.getAllSchemes();
        EditorColorsScheme[] result = schemes.toArray(new EditorColorsScheme[schemes.size()]);
        Arrays.sort(result, (s1, s2) -> {
            if (isDefaultScheme(s1) && !isDefaultScheme(s2)) {
                return -1;
            }
            if (!isDefaultScheme(s1) && isDefaultScheme(s2)) {
                return 1;
            }
            if (s1.getName().equals(DEFAULT_NAME)) {
                return -1;
            }
            if (s2.getName().equals(DEFAULT_NAME)) {
                return 1;
            }
            return s1.getName().compareToIgnoreCase(s2.getName());
        });
        return result;
    }

    @Override
    public void setGlobalScheme(@Nullable EditorColorsScheme scheme) {
        setGlobalScheme(scheme, true);
    }

    @Override
    public void setGlobalSchemeNoRefreshUI(EditorColorsScheme scheme) {
        setGlobalScheme(scheme, false);
    }

    private void setGlobalScheme(@Nullable EditorColorsScheme scheme, boolean refreshUI) {
        setGlobalSchemeInner(scheme);

        if (refreshUI) {
            StyleManager.get().forceRepaintAll();
        }

        fireChanges(scheme);
    }

    private void setGlobalSchemeInner(@Nullable EditorColorsScheme scheme) {
        mySchemeManager.setCurrentSchemeName(scheme == null ? getDefaultSchemeFromStyle().getName() : scheme.getName());
    }


    private EditorColorsScheme getDefaultSchemeFromStyle() {
        Style style = StyleManager.get().getCurrentStyle();
        return getScheme(style.isDark() ? EditorColorsScheme.DARCULA_SCHEME_NAME : EditorColorsScheme.DEFAULT_SCHEME_NAME);
    }

    @Override
    public EditorColorsScheme getGlobalScheme() {
        EditorColorsScheme scheme = mySchemeManager.getCurrentScheme();
        if (scheme != null) {
            return scheme;
        }

        return getDefaultSchemeFromStyle();
    }

    @Override
    public EditorColorsScheme getScheme(String schemeName) {
        return mySchemeManager.findSchemeByName(schemeName);
    }

    private void fireChanges(EditorColorsScheme scheme) {
        // we need to push events to components that use editor font, e.g. HTML editor panes
        Application.get().getMessageBus().syncPublisher(EditorColorsListener.class).globalSchemeChange(scheme);

        myTreeDispatcher.getMulticaster().globalSchemeChange(scheme);
    }

    @Override
    public void setUseOnlyMonospacedFonts(boolean value) {
        myState.USE_ONLY_MONOSPACED_FONTS = value;
    }

    @Override
    public boolean isUseOnlyMonospacedFonts() {
        return myState.USE_ONLY_MONOSPACED_FONTS;
    }

    @Override
    public @Nullable State getState() {
        if (mySchemeManager.getCurrentScheme() != null) {
            String name = mySchemeManager.getCurrentScheme().getName();
            myState.colorScheme = EditorColorsScheme.DEFAULT_SCHEME_NAME.equals(name) ? null : name;
        }
        return myState;
    }

    @Override
    public void loadState(State state) {
        myState = state;
        setGlobalSchemeInner(myState.colorScheme == null ? getDefaultSchemeFromStyle() : mySchemeManager.findSchemeByName(myState.colorScheme));
    }

    @Override
    public boolean isDefaultScheme(EditorColorsScheme scheme) {
        return myDefaultColorsSchemes.containsKey(scheme.getName());
    }

    @TestOnly
    public SchemeManager<EditorColorsScheme, EditorColorsSchemeImpl> getSchemeManager() {
        return mySchemeManager;
    }
}
