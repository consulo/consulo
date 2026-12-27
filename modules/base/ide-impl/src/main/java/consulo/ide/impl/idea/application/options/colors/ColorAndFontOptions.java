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

package consulo.ide.impl.idea.application.options.colors;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.localize.ApplicationLocalize;
import consulo.bookmark.BookmarkManager;
import consulo.bookmark.internal.BookmarkManagerInternal;
import consulo.codeEditor.EditorFactory;
import consulo.colorScheme.*;
import consulo.colorScheme.impl.internal.EditorColorsSchemeImpl;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.colorScheme.internal.EditorColorsManagerInternal;
import consulo.colorScheme.setting.AttributesDescriptor;
import consulo.colorScheme.setting.ColorAndFontDescriptors;
import consulo.colorScheme.setting.ColorAndFontDescriptorsProvider;
import consulo.colorScheme.setting.ColorDescriptor;
import consulo.colorScheme.ui.ColorAndFontDescription;
import consulo.colorScheme.ui.EditorSchemeAttributeDescriptor;
import consulo.colorScheme.ui.TextAttributesDescription;
import consulo.component.persist.scheme.ExternalizableScheme;
import consulo.configurable.*;
import consulo.configurable.internal.ConfigurableWeight;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.content.scope.PackageSet;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.ui.console.ConsoleViewUtil;
import consulo.language.editor.impl.internal.packageDependency.DependencyValidationManagerImpl;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.colorScheme.setting.ColorSettingsPage;
import consulo.language.editor.internal.ColorPageWeights;
import consulo.language.editor.internal.ColorSettingsPages;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.scope.ScopeAttributesUtil;
import consulo.language.editor.todo.TodoConfiguration;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.image.Image;
import consulo.ui.style.StyleManager;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Sets;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.status.FileStatus;
import consulo.virtualFileSystem.status.FileStatusFactory;
import consulo.virtualFileSystem.status.FileStatusManager;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

@ExtensionImpl
public class ColorAndFontOptions extends SearchableConfigurable.Parent.Abstract implements Configurable.NoMargin, ApplicationConfigurable {
    public interface ColorAndFontPanelFactoryEx extends ColorAndFontPanelFactory, ConfigurableWeight {
    }

    /**
     * Shows a requested page to edit a color settings.
     * If current data context represents a setting dialog that can open a requested page,
     * it will be opened. Otherwise, the new dialog will be opened.
     * The simplest way to get a data context is
     * <pre>DataManager.getInstance().getDataContext(myComponent)</pre>
     * where is {@code myComponent} is a component of the settings dialog.
     * A specific color can be requested by the {@code search} text.
     *
     * @param context a data context to find {@link Settings} or a parent for dialog
     * @param search  a text to find on the found page
     * @param name    a name of a page to find via {@link #findSubConfigurable(String)}
     * @return {@code true} if a color was shown to edit, {@code false} if a requested page does not exist
     */
    @RequiredUIAccess
    public static boolean selectOrEditColor(DataContext context, @Nullable String search, String name) {
        return selectOrEdit(context, search, options -> options.findSubConfigurable(name));
    }

    /**
     * Shows a requested page to edit a color settings.
     * If current data context represents a setting dialog that can open a requested page,
     * it will be opened. Otherwise, the new dialog will be opened.
     * The simplest way to get a data context is
     * <pre>DataManager.getInstance().getDataContext(myComponent)</pre>
     * where is {@code myComponent} is a component of the settings dialog.
     * A specific color can be requested by the {@code search} text.
     *
     * @param context a data context to find {@link Settings} or a parent for dialog
     * @param search  a text to find on the found page
     * @param type    a type of a page to find via {@link #findSubConfigurable(Class)}
     * @return {@code true} if a color was shown to edit, {@code false} if a requested page does not exist
     */
    @RequiredUIAccess
    public static boolean selectOrEditColor(DataContext context, @Nullable String search, Class<?> type) {
        return selectOrEdit(context, search, options -> options.findSubConfigurable(type));
    }

    @RequiredUIAccess
    private static boolean selectOrEdit(
        DataContext context,
        String search,
        Function<ColorAndFontOptions, SearchableConfigurable> function
    ) {
        return select(context, search, function) || edit(context, search, function);
    }

    private static boolean select(DataContext context, String search, Function<ColorAndFontOptions, SearchableConfigurable> function) {
        Settings settings = context.getData(Settings.KEY);
        if (settings == null) {
            return false;
        }

        ColorAndFontOptions options = settings.findConfigurable(ColorAndFontOptions.class);
        if (options == null) {
            return false;
        }

        SearchableConfigurable page = function.apply(options);
        if (page == null) {
            return false;
        }

        settings.select(page, search);
        return true;
    }

    @RequiredUIAccess
    private static boolean edit(DataContext context, String search, Function<ColorAndFontOptions, SearchableConfigurable> function) {
        ColorAndFontOptions options = new ColorAndFontOptions();
        Configurable[] configurables = options.getConfigurables();
        @RequiredUIAccess Runnable dispose = () -> {
            for (Configurable configurable : configurables) {
                configurable.disposeUIResources();
            }
            options.disposeUIResources();
        };

        SearchableConfigurable page = function.apply(options);
        if (page == null) {
            dispose.run();
            return false;
        }

        Runnable runnable = search == null ? null : page.enableSearch(search);
        Component parent = context.getData(Component.KEY);
        ShowSettingsUtil settingsUtil = ShowSettingsUtil.getInstance();
        CompletableFuture<Void> result = parent != null
            ? settingsUtil.editConfigurable(parent, page, runnable)
            : settingsUtil.editConfigurable(context.getData(Project.KEY), page, runnable);
        result.whenCompleteAsync((ignored, error) -> dispose.run(), UIAccess.current());
        return true;
    }

    public static final String ID = "reference.settingsdialog.IDE.editor.colors";

    private Map<String, MyColorScheme> mySchemes;
    private MyColorScheme mySelectedScheme;

    private boolean mySomeSchemesDeleted = false;
    private Map<ColorAndFontPanelFactory, InnerSearchableConfigurable> mySubPanelFactories;

    private SchemesPanel myRootSchemesPanel;

    private boolean myInitResetCompleted = false;
    private boolean myInitResetInvoked = false;

    private boolean myRevertChangesCompleted = false;

    private boolean myApplyCompleted = false;
    private boolean myDisposeCompleted = false;
    private final Disposable myDisposable = Disposable.newDisposable();
    private static final Logger LOG = Logger.getInstance(ColorAndFontOptions.class);

    @Override
    @RequiredUIAccess
    public boolean isModified() {
        boolean listModified = isSchemeListModified();
        boolean schemeModified = isSomeSchemeModified();

        if (listModified || schemeModified) {
            myApplyCompleted = false;
        }

        return listModified;
    }

    private boolean isSchemeListModified() {
        if (mySomeSchemesDeleted) {
            return true;
        }

        if (!mySelectedScheme.getName().equals(EditorColorsManager.getInstance().getGlobalScheme().getName())) {
            return true;
        }

        for (MyColorScheme scheme : mySchemes.values()) {
            if (scheme.isNew()) {
                return true;
            }
        }

        return false;
    }

    private boolean isSomeSchemeModified() {
        for (MyColorScheme scheme : mySchemes.values()) {
            if (scheme.isModified()) {
                return true;
            }
        }
        return false;
    }

    public EditorColorsScheme selectScheme(String name) {
        mySelectedScheme = getScheme(name);
        return mySelectedScheme;
    }

    private MyColorScheme getScheme(String name) {
        return mySchemes.get(name);
    }

    public EditorColorsScheme getSelectedScheme() {
        return mySelectedScheme;
    }

    public EditorColorsScheme getOriginalSelectedScheme() {
        return mySelectedScheme == null ? null : mySelectedScheme.getOriginalScheme();
    }

    public EditorSchemeAttributeDescriptor[] getCurrentDescriptions() {
        return mySelectedScheme.getDescriptors();
    }

    public boolean isBundled(String name) {
        return EditorColorsManager.getInstance().getBundledSchemes().containsKey(name);
    }

    /**
     * @return whether the scheme is not as it comes, with the changes which are not applied yet
     */
    public boolean differsFromBundled(String name) {
        MyColorScheme scheme = getScheme(name);
        return scheme.isModified()
            || ((EditorColorsManagerInternal) EditorColorsManager.getInstance()).differsFromBundled(scheme.getOriginalScheme());
    }

    @RequiredUIAccess
    public void restoreBundled(String name) {
        EditorColorsManagerInternal colorsManager = (EditorColorsManagerInternal) EditorColorsManager.getInstance();
        EditorColorsScheme copy = colorsManager.createBundledCopy(name);
        if (copy == null) {
            return;
        }

        if (copy instanceof ExternalizableScheme restored && getScheme(name).getOriginalScheme() instanceof ExternalizableScheme changed) {
            // for the file to be deleted
            restored.getExternalInfo().copy(changed.getExternalInfo());
        }
        addScheme(copy);
        mySomeSchemesDeleted = true;
        selectScheme(name);
        resetSchemesCombo(null);
    }

    
    public String[] getSchemeNames() {
        List<MyColorScheme> schemes = new ArrayList<>(mySchemes.values());
        Collections.sort(
            schemes,
            (o1, o2) -> {
                if (isBundled(o1.getName()) && !isBundled(o2.getName())) {
                    return -1;
                }
                if (!isBundled(o1.getName()) && isBundled(o2.getName())) {
                    return 1;
                }

                return o1.getName().compareToIgnoreCase(o2.getName());
            }
        );

        List<String> names = new ArrayList<>(schemes.size());
        for (MyColorScheme scheme : schemes) {
            names.add(scheme.getName());
        }

        return ArrayUtil.toStringArray(names);
    }

    
    public Collection<EditorColorsScheme> getSchemes() {
        return new ArrayList<>(mySchemes.values());
    }

    @RequiredUIAccess
    public void saveSchemeAs(String name) {
        MyColorScheme scheme = mySelectedScheme;
        if (scheme == null) {
            return;
        }

        EditorColorsScheme clone = scheme.getOriginalScheme().clone();

        scheme.apply(clone);

        clone.setName(name);
        addScheme(clone).setIsNew();
        selectScheme(name);
        resetSchemesCombo(null);
    }

    private MyColorScheme addScheme(EditorColorsScheme scheme) {
        MyColorScheme editedScheme =
            new MyColorScheme(scheme, EditorColorsManager.getInstance(), Application.get().getInstance(FontPreferencesManager.class));
        initScheme(editedScheme);
        mySchemes.put(scheme.getName(), editedScheme);
        return editedScheme;
    }

    @RequiredUIAccess
    public void renameScheme(String name, String newName) {
        selectScheme(name);
        saveSchemeAs(newName);
        removeScheme(name);
    }

    @RequiredUIAccess
    public void addImportedScheme(EditorColorsScheme imported) {
        addScheme(imported);
        selectScheme(imported.getName());
        resetSchemesCombo(null);
    }

    @RequiredUIAccess
    public void removeScheme(String name) {
        if (mySelectedScheme.getName().equals(name)) {
            selectScheme(
                StyleManager.get().getCurrentStyle().isDark() ? EditorColorsScheme.DARCULA_SCHEME_NAME : EditorColorsScheme.DEFAULT_SCHEME_NAME
            );
        }

        boolean deletedNewlyCreated = false;

        MyColorScheme toDelete = mySchemes.get(name);

        if (toDelete != null) {
            deletedNewlyCreated = toDelete.isNew();
        }

        mySchemes.remove(name);
        resetSchemesCombo(null);
        mySomeSchemesDeleted = mySomeSchemesDeleted || !deletedNewlyCreated;
    }

    @Override
    @RequiredUIAccess
    public void apply() throws ConfigurationException {
        if (myApplyCompleted) {
            return;
        }
        try {
            EditorColorsManager myColorsManager = EditorColorsManager.getInstance();

            List<EditorColorsScheme> schemes = new ArrayList<>();
            for (MyColorScheme scheme : mySchemes.values()) {
                scheme.apply();
                schemes.add(scheme.getOriginalScheme());
            }
            myColorsManager.setSchemes(schemes);

            EditorColorsScheme originalScheme = mySelectedScheme.getOriginalScheme();
            myColorsManager.setGlobalScheme(originalScheme);
            applyChangesToEditors();

            reset();
        }
        finally {
            myApplyCompleted = true;
        }
    }

    private static void applyChangesToEditors() {
        EditorFactory.getInstance().refreshAllEditors();

        TodoConfiguration.getInstance().colorSettingsChanged();
        Project[] openProjects = ProjectManager.getInstance().getOpenProjects();
        for (Project openProject : openProjects) {
            FileStatusManager.getInstance(openProject).fileStatusesChanged();
            DaemonCodeAnalyzer.getInstance(openProject).restart();
            ((BookmarkManagerInternal) BookmarkManager.getInstance(openProject)).colorsChanged();
        }
    }

    private boolean myIsReset = false;

    @RequiredUIAccess
    private void resetSchemesCombo(Object source) {
        myIsReset = true;
        try {
            myRootSchemesPanel.resetSchemesCombo(source);
            if (mySubPanelFactories != null) {
                for (NewColorAndFontPanel subPartialConfigurable : getPanels()) {
                    subPartialConfigurable.reset(source);
                }
            }
        }
        finally {
            myIsReset = false;
        }
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component createUIComponent(Disposable parentDisposable) {
        if (myRootSchemesPanel == null) {
            ensureSchemesPanel();
        }
        return myRootSchemesPanel.getComponent();
    }

    @Override
    public boolean hasOwnContent() {
        return true;
    }

    
    @Override
    public synchronized Configurable[] buildConfigurables() {
        myDisposeCompleted = false;
        initAll();

        List<ColorAndFontPanelFactory> panelFactories = createPanelFactories();

        List<Configurable> result = new ArrayList<>();
        mySubPanelFactories = new LinkedHashMap<>(panelFactories.size());
        for (ColorAndFontPanelFactory panelFactory : panelFactories) {
            mySubPanelFactories.put(panelFactory, new InnerSearchableConfigurable(panelFactory));
        }

        result.addAll(new ArrayList<SearchableConfigurable>(mySubPanelFactories.values()));
        return result.toArray(new Configurable[result.size()]);
    }

    
    private Set<NewColorAndFontPanel> getPanels() {
        Set<NewColorAndFontPanel> result = new HashSet<>();
        for (InnerSearchableConfigurable configurable : mySubPanelFactories.values()) {
            NewColorAndFontPanel panel = configurable.getSubPanelIfInitialized();
            if (panel != null) {
                result.add(panel);
            }
        }
        return result;
    }

    protected List<ColorAndFontPanelFactory> createPanelFactories() {
        List<ColorAndFontPanelFactory> result = new ArrayList<>();
        result.add(new FontConfigurableFactory());

        Application application = Application.get();

        List<ColorAndFontPanelFactory> extensions = new ArrayList<>();
        extensions.add(new ConsoleFontConfigurableFactory());
        application.getExtensionPoint(ColorSettingsPage.class).forEach(page -> extensions.add(new ColorAndFontPanelFactoryEx() {
            @Override
            public int getConfigurableWeight() {
                if (page instanceof ConfigurableWeight) {
                    return ((ConfigurableWeight) page).getConfigurableWeight();
                }
                return 0;
            }

            
            @Override
            @RequiredUIAccess
            public NewColorAndFontPanel createPanel(ColorAndFontOptions options) {
                SimpleEditorPreview preview = new SimpleEditorPreview(options, page);
                return NewColorAndFontPanel.create(preview, page.getDisplayName(), options, page);
            }

            
            @Override
            public LocalizeValue getPanelDisplayName() {
                return page.getDisplayName();
            }

            @Override
            public ColorSettingsPage getSettingsPage() {
                return page;
            }
        }));

        application.getExtensionPoint(ColorAndFontPanelFactory.class).forEach(extensions::add);

        result.addAll(extensions);
        result.add(new FileStatusColorsPageFactory());
        result.add(new ScopeColorsPageFactory());

        ContainerUtil.weightSort(extensions, colorAndFontPanelFactory -> {
            if (colorAndFontPanelFactory instanceof ConfigurableWeight configurableWeight) {
                return configurableWeight.getConfigurableWeight();
            }
            return 0;
        });
        return result;
    }

    private static class FontConfigurableFactory implements ColorAndFontPanelFactory, ConfigurableWeight {
        
        @Override
        @RequiredUIAccess
        public NewColorAndFontPanel createPanel(ColorAndFontOptions options) {
            FontEditorPreview previewPanel = new FontEditorPreview(options, true);
            return new NewColorAndFontPanel(
                new SchemesPanel(options),
                new FontOptions(options),
                previewPanel,
                ApplicationLocalize.titleFont(),
                null
            ) {
                @Override
                public boolean containsFontOptions() {
                    return true;
                }
            };
        }

        
        @Override
        public LocalizeValue getPanelDisplayName() {
            return ApplicationLocalize.titleFont();
        }

        @Override
        public int getConfigurableWeight() {
            return ColorPageWeights.FONT;
        }
    }

    private static class ConsoleFontConfigurableFactory implements ColorAndFontPanelFactory, ConfigurableWeight {
        
        @Override
        @RequiredUIAccess
        public NewColorAndFontPanel createPanel(ColorAndFontOptions options) {
            FontEditorPreview previewPanel = new FontEditorPreview(options, false) {
                @Override
                protected EditorColorsScheme updateOptionsScheme(EditorColorsScheme selectedScheme) {
                    return ConsoleViewUtil.updateConsoleColorScheme(selectedScheme);
                }
            };
            return new NewColorAndFontPanel(
                new SchemesPanel(options),
                new ConsoleFontOptions(options),
                previewPanel,
                ApplicationLocalize.titleConsoleFont(),
                null
            ) {
                @Override
                public boolean containsFontOptions() {
                    return true;
                }
            };
        }

        
        @Override
        public LocalizeValue getPanelDisplayName() {
            return ApplicationLocalize.titleConsoleFont();
        }

        @Override
        public int getConfigurableWeight() {
            return ColorPageWeights.CONSOLE_FONT;
        }
    }

    private void initAll() {
        EditorColorsManager colorsManager = EditorColorsManager.getInstance();
        EditorColorsScheme[] allSchemes = colorsManager.getAllSchemes();

        mySchemes = new HashMap<>();
        for (EditorColorsScheme allScheme : allSchemes) {
            addScheme(allScheme);
        }

        mySelectedScheme = mySchemes.get(EditorColorsManager.getInstance().getGlobalScheme().getName());
        assert mySelectedScheme != null : EditorColorsManager.getInstance().getGlobalScheme().getName() + "; myschemes=" + mySchemes;
    }

    private static void initScheme(MyColorScheme scheme) {
        List<EditorSchemeAttributeDescriptor> descriptions = new ArrayList<>();
        initPluggedDescriptions(descriptions, scheme);
        initFileStatusDescriptors(descriptions, scheme);
        initScopesDescriptors(descriptions, scheme);

        scheme.setDescriptors(descriptions.toArray(new EditorSchemeAttributeDescriptor[descriptions.size()]));
    }

    private static void initPluggedDescriptions(
        List<EditorSchemeAttributeDescriptor> descriptions,
        MyColorScheme scheme
    ) {
        Application application = Application.get();

        application.getExtensionPoint(ColorSettingsPage.class)
            .forEach(page -> initDescriptions(page, descriptions, scheme));

        application.getExtensionPoint(ColorAndFontDescriptorsProvider.class)
            .forEach(provider -> initDescriptions(provider, descriptions, scheme));
    }

    private static void initDescriptions(
        ColorAndFontDescriptors provider,
        List<EditorSchemeAttributeDescriptor> descriptions,
        MyColorScheme scheme
    ) {
        LocalizeValue group = provider.getDisplayName();

        for (AttributesDescriptor descriptor : provider.getAttributeDescriptors()) {
            addSchemedDescription(descriptions, descriptor.getDisplayName(), group, descriptor.getKey(), scheme, null, null);
        }

        ColorDescriptor[] colorDescriptors = provider.getColorDescriptors();
        for (ColorDescriptor descriptor : colorDescriptors) {
            EditorColorKey back = descriptor.getKind() == ColorDescriptor.Kind.BACKGROUND ? descriptor.getKey() : null;
            EditorColorKey fore = descriptor.getKind() == ColorDescriptor.Kind.FOREGROUND ? descriptor.getKey() : null;
            addEditorSettingDescription(descriptions, descriptor.getDisplayName(), group, back, fore, scheme);
        }
    }

    private static void initFileStatusDescriptors(List<EditorSchemeAttributeDescriptor> descriptions, MyColorScheme scheme) {

        FileStatus[] statuses = FileStatusFactory.getInstance().getAllFileStatuses();

        for (FileStatus fileStatus : statuses) {
            addEditorSettingDescription(
                descriptions,
                fileStatus.getText(),
                ApplicationLocalize.titleFileStatus(),
                null,
                fileStatus.getColorKey(),
                scheme
            );

        }
    }

    private static void initScopesDescriptors(List<EditorSchemeAttributeDescriptor> descriptions, MyColorScheme scheme) {
        Set<Pair<NamedScope, NamedScopesHolder>> namedScopes = Sets.newHashSet(new HashingStrategy<Pair<NamedScope, NamedScopesHolder>>() {
            @Override
            public int hashCode(Pair<NamedScope, NamedScopesHolder> object) {
                return object.getFirst().getName().hashCode();
            }

            @Override
            public boolean equals(Pair<NamedScope, NamedScopesHolder> o1, Pair<NamedScope, NamedScopesHolder> o2) {
                return o1.getFirst().getName().equals(o2.getFirst().getName());
            }
        });
        Project[] projects = ProjectManager.getInstance().getOpenProjects();
        for (Project project : projects) {
            DependencyValidationManagerImpl validationManager =
                (DependencyValidationManagerImpl) DependencyValidationManager.getInstance(project);
            List<Pair<NamedScope, NamedScopesHolder>> cachedScopes = validationManager.getScopeBasedHighlightingCachedScopes();
            namedScopes.addAll(cachedScopes);
        }

        List<Pair<NamedScope, NamedScopesHolder>> list = new ArrayList<>(namedScopes);

        Collections.sort(list, (o1, o2) -> o1.getFirst().getName().compareToIgnoreCase(o2.getFirst().getName()));
        for (Pair<NamedScope, NamedScopesHolder> pair : list) {
            NamedScope namedScope = pair.getFirst();
            LocalizeValue name = namedScope.getPresentableName();
            TextAttributesKey textAttributesKey = ScopeAttributesUtil.getScopeTextAttributeKey(namedScope);
            if (scheme.getAttributes(textAttributesKey) == null) {
                scheme.setAttributes(textAttributesKey, new TextAttributes());
            }
            NamedScopesHolder holder = pair.getSecond();

            PackageSet value = namedScope.getValue();
            String toolTip = holder.getDisplayName() + (value == null ? "" : ": " + value.getText());
            addSchemedDescription(
                descriptions,
                name,
                ApplicationLocalize.titleScopeBased(),
                textAttributesKey,
                scheme,
                holder.getIcon(),
                toolTip
            );
        }
    }

    private static @Nullable String calcType(@Nullable EditorColorKey backgroundKey, @Nullable EditorColorKey foregroundKey) {
        if (foregroundKey != null) {
            return foregroundKey.getExternalName();
        }
        else if (backgroundKey != null) {
            return backgroundKey.getExternalName();
        }
        return null;
    }

    private static void addEditorSettingDescription(
        List<EditorSchemeAttributeDescriptor> list,
        LocalizeValue name,
        LocalizeValue group,
        @Nullable EditorColorKey backgroundKey,
        @Nullable EditorColorKey foregroundKey,
        EditorColorsScheme scheme
    ) {
        list.add(new EditorSettingColorDescription(
            name,
            group,
            backgroundKey,
            foregroundKey,
            calcType(backgroundKey, foregroundKey),
            scheme
        ));
    }

    private static void addSchemedDescription(
        List<EditorSchemeAttributeDescriptor> list,
        LocalizeValue name,
        LocalizeValue group,
        TextAttributesKey key,
        MyColorScheme scheme,
        Image icon,
        String toolTip
    ) {
        list.add(new SchemeTextAttributesDescription(name, group, key, scheme, icon, toolTip));
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    
    @Override
    public LocalizeValue getDisplayName() {
        return ApplicationLocalize.titleColorsAndFonts();
    }

    @RequiredUIAccess
    private void revertChanges() {
        if (isSchemeListModified() || isSomeSchemeModified()) {
            myRevertChangesCompleted = false;
        }

        if (!myRevertChangesCompleted) {
            ensureSchemesPanel();

            try {
                resetImpl();
            }
            finally {
                myRevertChangesCompleted = true;
            }
        }
    }

    @RequiredUIAccess
    private void resetImpl() {
        mySomeSchemesDeleted = false;
        initAll();
        resetSchemesCombo(null);
    }

    @Override
    @RequiredUIAccess
    public synchronized void reset() {
        if (!myInitResetInvoked) {
            try {
                super.reset();
                if (!myInitResetCompleted) {
                    ensureSchemesPanel();

                    try {
                        resetImpl();
                    }
                    finally {
                        myInitResetCompleted = true;
                    }
                }
            }
            finally {
                myInitResetInvoked = true;
            }

        }
        else {
            revertChanges();
        }
    }

    @RequiredUIAccess
    public synchronized void resetFromChild() {
        if (!myInitResetCompleted) {
            ensureSchemesPanel();

            try {
                resetImpl();
            }
            finally {
                myInitResetCompleted = true;
            }
        }
    }

    @RequiredUIAccess
    private void ensureSchemesPanel() {
        if (myRootSchemesPanel == null) {
            myRootSchemesPanel = new SchemesPanel(this);

            myRootSchemesPanel.addListener(new ColorAndFontSettingsListener.Abstract() {
                @Override
                @RequiredUIAccess
                public void schemeChanged(Object source) {
                    if (!myIsReset) {
                        resetSchemesCombo(source);
                    }
                }
            });
        }
    }

    @Override
    @RequiredUIAccess
    public void disposeUIResources() {
        try {
            if (!myDisposeCompleted) {
                try {
                    super.disposeUIResources();
                    Disposer.dispose(myDisposable);
                }
                finally {
                    myDisposeCompleted = true;
                }
            }
        }
        finally {
            mySubPanelFactories = null;

            myInitResetCompleted = false;
            myInitResetInvoked = false;
            myRevertChangesCompleted = false;

            myApplyCompleted = false;
            myRootSchemesPanel = null;
        }
    }

    private static class SchemeTextAttributesDescription extends TextAttributesDescription {
        
        private final TextAttributes myAttributesToApply;
        
        private final TextAttributesKey key;
        private TextAttributes myFallbackAttributes;
        private Pair<ColorAndFontDescriptors, AttributesDescriptor> myBaseAttributeDescriptor;
        private boolean myIsInheritedInitial = false;

        private SchemeTextAttributesDescription(
            LocalizeValue name,
            LocalizeValue group,
            TextAttributesKey key,
            MyColorScheme scheme,
            Image icon,
            String toolTip
        ) {
            super(name, group, getInitialAttributes(scheme, key).clone(), key, scheme, icon, toolTip);
            this.key = key;
            myAttributesToApply = getInitialAttributes(scheme, key);
            TextAttributesKey fallbackKey = key.getFallbackAttributeKey();
            if (fallbackKey != null) {
                myFallbackAttributes = scheme.getAttributes(fallbackKey);
                myBaseAttributeDescriptor = ColorSettingsPages.getInstance().getAttributeDescriptor(fallbackKey);
                if (myBaseAttributeDescriptor == null) {
                    myBaseAttributeDescriptor =
                        new Pair<>(null, new AttributesDescriptor(LocalizeValue.of(fallbackKey.getExternalName()), fallbackKey));
                }
            }
            myIsInheritedInitial = isInherited(scheme);
            setInherited(myIsInheritedInitial);
            initCheckedStatus();
        }

        
        private static TextAttributes getInitialAttributes(MyColorScheme scheme, TextAttributesKey key) {
            TextAttributes attributes = scheme.getAttributes(key);
            return attributes != null ? attributes : new TextAttributes();
        }

        private boolean isInherited(MyColorScheme scheme) {
            TextAttributes attributes = scheme.getAttributes(key);
            TextAttributesKey fallbackKey = key.getFallbackAttributeKey();
            if (fallbackKey != null && !scheme.containsKey(key)) {
                TextAttributes fallbackAttributes = scheme.getAttributes(fallbackKey);
                if (attributes != null && attributes == fallbackAttributes) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void apply(EditorColorsScheme scheme) {
            if (scheme == null) {
                scheme = getScheme();
            }
            scheme.setAttributes(key, isInherited() ? new TextAttributes() : getTextAttributes());
        }

        @Override
        public boolean isModified() {
            return !Comparing.equal(myAttributesToApply, getTextAttributes()) || myIsInheritedInitial != isInherited();
        }

        @Override
        public boolean isErrorStripeEnabled() {
            return true;
        }

        @Override
        public @Nullable TextAttributes getBaseAttributes() {
            return myFallbackAttributes;
        }

        @Override
        public @Nullable Pair<ColorAndFontDescriptors, AttributesDescriptor> getBaseAttributeDescriptor() {
            return myBaseAttributeDescriptor;
        }

        @Override
        public void setInherited(boolean isInherited) {
            super.setInherited(isInherited);
        }
    }

    private static class GetSetColor {
        private final EditorColorKey myKey;
        private final EditorColorsScheme myScheme;
        private boolean isModified = false;
        private ColorValue myColor;

        private GetSetColor(EditorColorKey key, EditorColorsScheme scheme) {
            myKey = key;
            myScheme = scheme;
            myColor = myScheme.getColor(myKey);
        }

        public ColorValue getColor() {
            return myColor;
        }

        public void setColor(ColorValue col) {
            if (getColor() == null || !getColor().equals(col)) {
                isModified = true;
                myColor = col;
            }
        }

        public void apply(EditorColorsScheme scheme) {
            if (scheme == null) {
                scheme = myScheme;
            }
            scheme.setColor(myKey, myColor);
        }

        public boolean isModified() {
            return isModified;
        }
    }

    private static class EditorSettingColorDescription extends ColorAndFontDescription {
        private GetSetColor myGetSetForeground;
        private GetSetColor myGetSetBackground;

        private EditorSettingColorDescription(
            LocalizeValue name,
            LocalizeValue group,
            EditorColorKey backgroundKey,
            EditorColorKey foregroundKey,
            String type,
            EditorColorsScheme scheme
        ) {
            super(name, group, type, scheme, null, null);
            if (backgroundKey != null) {
                myGetSetBackground = new GetSetColor(backgroundKey, scheme);
            }
            if (foregroundKey != null) {
                myGetSetForeground = new GetSetColor(foregroundKey, scheme);
            }
            initCheckedStatus();
        }

        @Override
        public int getFontType() {
            return 0;
        }

        @Override
        public void setFontType(int type) {
        }

        @Override
        public ColorValue getExternalEffectColor() {
            return null;
        }

        @Override
        public void setExternalEffectColor(ColorValue color) {
        }

        @Override
        public void setExternalEffectType(EffectType type) {
        }

        
        @Override
        public EffectType getExternalEffectType() {
            return EffectType.LINE_UNDERSCORE;
        }

        @Override
        public ColorValue getExternalForeground() {
            if (myGetSetForeground == null) {
                return null;
            }
            return myGetSetForeground.getColor();
        }

        @Override
        public void setExternalForeground(ColorValue col) {
            if (myGetSetForeground == null) {
                return;
            }
            myGetSetForeground.setColor(col);
        }

        @Override
        public ColorValue getExternalBackground() {
            if (myGetSetBackground == null) {
                return null;
            }
            return myGetSetBackground.getColor();
        }

        @Override
        public void setExternalBackground(ColorValue col) {
            if (myGetSetBackground == null) {
                return;
            }
            myGetSetBackground.setColor(col);
        }

        @Override
        public ColorValue getExternalErrorStripe() {
            return null;
        }

        @Override
        public void setExternalErrorStripe(ColorValue col) {
        }

        @Override
        public boolean isFontEnabled() {
            return false;
        }

        @Override
        public boolean isForegroundEnabled() {
            return myGetSetForeground != null;
        }

        @Override
        public boolean isBackgroundEnabled() {
            return myGetSetBackground != null;
        }

        @Override
        public boolean isEffectsColorEnabled() {
            return false;
        }

        @Override
        public boolean isModified() {
            return myGetSetBackground != null && myGetSetBackground.isModified() || myGetSetForeground != null && myGetSetForeground.isModified();
        }

        @Override
        public void apply(EditorColorsScheme scheme) {
            if (myGetSetBackground != null) {
                myGetSetBackground.apply(scheme);
            }
            if (myGetSetForeground != null) {
                myGetSetForeground.apply(scheme);
            }
        }
    }

    @Override
    
    public String getHelpTopic() {
        return ID;
    }

    private static class MyColorScheme extends EditorColorsSchemeImpl {

        private EditorSchemeAttributeDescriptor[] myDescriptors;
        private String myName;
        private boolean myIsNew = false;

        private MyColorScheme(EditorColorsScheme parentScheme, EditorColorsManager manager, FontPreferencesManager fontPreferencesManager) {
            super(parentScheme, manager, fontPreferencesManager);

            parentScheme.getFontPreferences().copyTo(getFontPreferences());
            setLineSpacing(parentScheme.getLineSpacing());

            parentScheme.getConsoleFontPreferences().copyTo(getConsoleFontPreferences());
            setConsoleLineSpacing(parentScheme.getConsoleLineSpacing());

            setQuickDocFontSize(parentScheme.getQuickDocFontSize());
            myName = parentScheme.getName();
            if (parentScheme instanceof ExternalizableScheme) {
                getExternalInfo().copy(((ExternalizableScheme) parentScheme).getExternalInfo());
            }
            initFonts();
        }

        
        @Override
        public String getName() {
            return myName;
        }

        @Override
        public void setName(String name) {
            myName = name;
        }

        public void setDescriptors(EditorSchemeAttributeDescriptor[] descriptors) {
            myDescriptors = descriptors;
        }

        public EditorSchemeAttributeDescriptor[] getDescriptors() {
            return myDescriptors;
        }

        public boolean isModified() {
            if (isFontModified() || isConsoleFontModified()) {
                return true;
            }

            for (EditorSchemeAttributeDescriptor descriptor : myDescriptors) {
                if (descriptor.isModified()) {
                    return true;
                }
            }

            return false;
        }

        @SuppressWarnings("SimplifiableIfStatement")
        private boolean isFontModified() {
            if (!getFontPreferences().equals(myParentScheme.getFontPreferences())) {
                return true;
            }
            if (getLineSpacing() != myParentScheme.getLineSpacing()) {
                return true;
            }
            return getQuickDocFontSize() != myParentScheme.getQuickDocFontSize();
        }

        @SuppressWarnings("SimplifiableIfStatement")
        private boolean isConsoleFontModified() {
            if (!getConsoleFontPreferences().equals(myParentScheme.getConsoleFontPreferences())) {
                return true;
            }
            return getConsoleLineSpacing() != myParentScheme.getConsoleLineSpacing();
        }

        public void apply() {
            apply(myParentScheme);
        }

        public void apply(EditorColorsScheme scheme) {
            scheme.setFontPreferences(getFontPreferences());
            scheme.setLineSpacing(myLineSpacing);
            scheme.setQuickDocFontSize(getQuickDocFontSize());
            scheme.setConsoleFontPreferences(getConsoleFontPreferences());
            scheme.setConsoleLineSpacing(getConsoleLineSpacing());

            for (EditorSchemeAttributeDescriptor descriptor : myDescriptors) {
                // the rest stays as it is, also for the case that it follows something which is changed
                if (descriptor.isModified()) {
                    descriptor.apply(scheme);
                }
            }
        }

        @Override
        public EditorColorsScheme clone() {
            return null;
        }

        public EditorColorsScheme getOriginalScheme() {
            return myParentScheme;
        }

        public void setIsNew() {
            myIsNew = true;
        }

        public boolean isNew() {
            return myIsNew;
        }

        
        @Override
        public String toString() {
            return "temporary scheme for " + myName;
        }
    }

    
    @Override
    public String getId() {
        return ID;
    }

    public @Nullable SearchableConfigurable findSubConfigurable(Class pageClass) {
        if (mySubPanelFactories == null) {
            buildConfigurables();
        }
        for (Map.Entry<ColorAndFontPanelFactory, InnerSearchableConfigurable> entry : mySubPanelFactories.entrySet()) {
            if (pageClass.isInstance(entry.getKey().getSettingsPage())) {
                return entry.getValue();
            }
        }
        return null;
    }

    public @Nullable SearchableConfigurable findSubConfigurable(String pageName) {
        if (mySubPanelFactories == null) {
            buildConfigurables();
        }
        for (InnerSearchableConfigurable configurable : mySubPanelFactories.values()) {
            if (configurable.getDisplayName().get().equals(pageName)) {
                return configurable;
            }
        }
        return null;
    }

    public @Nullable NewColorAndFontPanel findPage(String pageName) {
        InnerSearchableConfigurable child = (InnerSearchableConfigurable) findSubConfigurable(pageName);
        return child == null ? null : child.createPanel();
    }

    private class InnerSearchableConfigurable implements SearchableConfigurable, OptionsContainingConfigurable, NoScroll, ConfigurableWeight, NoMargin {
        private NewColorAndFontPanel mySubPanel;
        private boolean mySubInitInvoked = false;
        
        private final ColorAndFontPanelFactory myFactory;

        private InnerSearchableConfigurable(ColorAndFontPanelFactory factory) {
            myFactory = factory;
        }

        
        @Override
        public LocalizeValue getDisplayName() {
            return myFactory.getPanelDisplayName();
        }

        public NewColorAndFontPanel getSubPanelIfInitialized() {
            return mySubPanel;
        }

        @RequiredUIAccess
        private NewColorAndFontPanel createPanel() {
            if (mySubPanel == null) {
                mySubPanel = myFactory.createPanel(ColorAndFontOptions.this);
                mySubPanel.reset(this);
                mySubPanel.addSchemesListener(new ColorAndFontSettingsListener.Abstract() {
                    @Override
                    @RequiredUIAccess
                    public void schemeChanged(Object source) {
                        if (!myIsReset) {
                            resetSchemesCombo(source);
                        }
                    }
                });

                mySubPanel.addDescriptionListener(new ColorAndFontSettingsListener.Abstract() {
                    @Override
                    @RequiredUIAccess
                    public void fontChanged() {
                        for (NewColorAndFontPanel panel : getPanels()) {
                            panel.updatePreview();
                        }
                    }
                });
            }
            return mySubPanel;
        }

        @Override
        public int getConfigurableWeight() {
            if (myFactory instanceof ConfigurableWeight) {
                return ((ConfigurableWeight) myFactory).getConfigurableWeight();
            }
            return 0;
        }

        @Override
        @RequiredUIAccess
        public Component createUIComponent(Disposable parentDisposable) {
            return createPanel().getComponent();
        }

        @Override
        @RequiredUIAccess
        public boolean isModified() {
            createPanel();
            for (MyColorScheme scheme : mySchemes.values()) {
                if (mySubPanel.containsFontOptions()) {
                    if (scheme.isFontModified() || scheme.isConsoleFontModified()) {
                        myRevertChangesCompleted = false;
                        return true;
                    }
                }
                else {
                    for (EditorSchemeAttributeDescriptor descriptor : scheme.getDescriptors()) {
                        if (mySubPanel.contains(descriptor) && descriptor.isModified()) {
                            myRevertChangesCompleted = false;
                            return true;
                        }
                    }
                }
            }

            return false;
        }

        @Override
        @RequiredUIAccess
        public void apply() throws ConfigurationException {
            ColorAndFontOptions.this.apply();
        }

        @Override
        @RequiredUIAccess
        public void reset() {
            if (!mySubInitInvoked) {
                if (!myInitResetCompleted) {
                    resetFromChild();
                }
                mySubInitInvoked = true;
            }
            else {
                revertChanges();
            }
        }

        @Override
        @RequiredUIAccess
        public void disposeUIResources() {
            if (mySubPanel != null) {
                mySubPanel.disposeUIResources();
                mySubPanel = null;
            }
        }

        
        @Override
        public String getId() {
            return ColorAndFontOptions.this.getId() + "." + myFactory.getPanelId();
        }

        @Override
        public Runnable enableSearch(String option) {
            return createPanel().showOption(option);
        }

        
        @Override
        public Set<String> processListOptions() {
            Set<String> result = new HashSet<>();
            for (EditorSchemeAttributeDescriptor descriptor : getCurrentDescriptions()) {
                if (descriptor.getGroup().equals(getDisplayName())) {
                    result.add(descriptor.toString());
                }
            }
            return result;
        }

        
        @Override
        public String toString() {
            return "Color And Fonts for " + getDisplayName();
        }
    }
}
