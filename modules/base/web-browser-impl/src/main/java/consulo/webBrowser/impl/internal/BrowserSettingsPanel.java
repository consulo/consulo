// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.webBrowser.impl.internal;

import consulo.application.Application;
import consulo.configurable.internal.ShowConfigurableService;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.*;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.LabeledBuilder;
import consulo.util.io.PathUtil;
import consulo.util.lang.StringUtil;
import consulo.util.xml.serializer.SkipDefaultValuesSerializationFilters;
import consulo.util.xml.serializer.XmlSerializer;
import consulo.webBrowser.*;
import consulo.webBrowser.localize.WebBrowserLocalize;
import jakarta.inject.Provider;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class BrowserSettingsPanel {
    private static final FileChooserDescriptor APP_FILE_CHOOSER_DESCRIPTOR =
        FileChooserDescriptorFactory.createSingleFileOrExecutableAppDescriptor();

    private final Provider<WebSearchOptions> myWebSearchOptionsProvider;
    private final Disposable myUIDisposable;

    /**
     * Rows are edited in place, so they are copies: the browsers of the manager change on apply only.
     */
    private final MutableFlatDataModel<ConfigurableWebBrowser> myBrowsersModel = FlatDataModel.of(List.of());

    private final Table<ConfigurableWebBrowser> myBrowsersTable;

    private final FileChooserTextBoxBuilder.Controller myAlternativeBrowserPathBox;
    private final ComboBox<DefaultBrowserPolicy> myDefaultBrowserPolicyComboBox;
    private final CheckBox myShowBrowserPopupCheckBox;
    private final ComboBox<WebSearchEngine> myWebSearchEngineComboBox;
    private final ComboBox<ReloadMode> myServerReloadModeComboBox;

    private final DockLayout myRootLayout;

    private @Nullable String myCustomPathValue;

    @RequiredUIAccess
    BrowserSettingsPanel(Provider<WebSearchOptions> webSearchOptionsProvider, Disposable uiDisposable) {
        myWebSearchOptionsProvider = webSearchOptionsProvider;
        myUIDisposable = uiDisposable;

        myShowBrowserPopupCheckBox = CheckBox.create(WebBrowserLocalize.settingsBrowsersShowPopupCheckbox());

        myAlternativeBrowserPathBox = createPathBox();

        List<DefaultBrowserPolicy> defaultBrowserPolicies = new ArrayList<>();
        if (BrowserLauncherAppless.canUseSystemDefaultBrowserPolicy()) {
            defaultBrowserPolicies.add(DefaultBrowserPolicy.SYSTEM);
        }
        defaultBrowserPolicies.add(DefaultBrowserPolicy.FIRST);
        defaultBrowserPolicies.add(DefaultBrowserPolicy.ALTERNATIVE);

        myDefaultBrowserPolicyComboBox = ComboBox.create(defaultBrowserPolicies);
        myDefaultBrowserPolicyComboBox.setTextRenderer(policy -> switch (policy) {
            case SYSTEM -> WebBrowserLocalize.settingsBrowsersDefaultPolicySystem();
            case FIRST -> WebBrowserLocalize.settingsBrowsersDefaultPolicyFirst();
            case ALTERNATIVE -> WebBrowserLocalize.settingsBrowsersDefaultPolicyAlternative();
        });
        myDefaultBrowserPolicyComboBox.selectFirst();
        myDefaultBrowserPolicyComboBox.addValueListener(event -> {
            DefaultBrowserPolicy value = event.getValue();
            if (value == null) {
                return;
            }

            if (myAlternativeBrowserPathBox.getComponent().isEnabled()) {
                myCustomPathValue = myAlternativeBrowserPathBox.getValue();
            }

            myAlternativeBrowserPathBox.getComponent().setEnabled(value == DefaultBrowserPolicy.ALTERNATIVE);
            updateCustomPathTextFieldValue(value);
        });

        myWebSearchEngineComboBox = ComboBox.<WebSearchEngine>builder()
            .fillByEnum(WebSearchEngine.class, WebSearchEngine::getPresentableName)
            .build();

        myServerReloadModeComboBox = ComboBox.<ReloadMode>builder()
            .fillByEnumLocalized(ReloadMode.class, ReloadMode::getTitle)
            .build();

        DockLayout defaultBrowserLayout = DockLayout.create();
        defaultBrowserLayout.left(
            LabeledBuilder.simple(WebBrowserLocalize.settingsBrowsersDefaultBrowserLabel(), myDefaultBrowserPolicyComboBox)
        );
        defaultBrowserLayout.center(myAlternativeBrowserPathBox.getComponent());

        VerticalLayout bottomLayout = VerticalLayout.create();
        bottomLayout.add(defaultBrowserLayout);
        bottomLayout.add(LabeledBuilder.sided(WebBrowserLocalize.settingsBrowsersSearchEngineLabel(), myWebSearchEngineComboBox));
        bottomLayout.add(myShowBrowserPopupCheckBox);
        bottomLayout.add(LabeledLayout.create(
            WebBrowserLocalize.settingsBrowsersReloadBehavior(),
            LabeledBuilder.sided(WebBrowserLocalize.settingValueReloadModeServer(), myServerReloadModeComboBox)
        ));

        myBrowsersTable = createBrowsersTable();
        myBrowsersModel.addListener(event -> updateFirstListedPath());

        myRootLayout = DockLayout.create();
        myRootLayout.center(
            ToolbarDecoratorBuilderFactory.getInstance()
                .create(myBrowsersTable)
                .addOrReplaceAction(new AddBrowserAction())
                .addOrReplaceAction(new RemoveBrowserAction())
                .addOrReplaceAction(new EditBrowserAction())
                .addExtraAction(new CopyBrowserAction())
                .build()
        );
        myRootLayout.bottom(bottomLayout);
    }

    @RequiredUIAccess
    private FileChooserTextBoxBuilder.Controller createPathBox() {
        return FileChooserTextBoxBuilder.create(null)
            .fileChooserDescriptor(APP_FILE_CHOOSER_DESCRIPTOR)
            .dialogTitle(WebBrowserLocalize.titleSelectPathToBrowser())
            .uiDisposable(myUIDisposable)
            .build();
    }

    @RequiredUIAccess
    private Table<ConfigurableWebBrowser> createBrowsersTable() {
        Table<ConfigurableWebBrowser> table = Table.create(myBrowsersModel);
        table.setAllowMultipleSelect(true);
        table.setSpeedSearchConverter(ConfigurableWebBrowser::getName);

        table.addColumn(LocalizeValue.empty(), ConfigurableWebBrowser::isActive)
            .setWidth(32)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()))
            ))
            .setEditor(new ActiveEditor());

        table.addColumn(WebBrowserLocalize.settingsBrowsersColumnName(), ConfigurableWebBrowser::getName)
            .setEditor(new NameEditor());

        table.addColumn(WebBrowserLocalize.settingsBrowsersColumnFamily(), ConfigurableWebBrowser::getFamily)
            .setRenderer((presentation, item) -> renderFamily(presentation, item.getValue()))
            .setEditor(new FamilyEditor());

        table.addColumn(WebBrowserLocalize.settingsBrowsersColumnPath(), BrowserSettingsPanel::getPresentablePath)
            .setEditor(new PathEditor());
        return table;
    }

    private static void renderFamily(TextItemPresentation presentation, @Nullable BrowserFamily family) {
        if (family != null) {
            presentation.withIcon(family.getIcon());
            presentation.append(family.getName());
        }
    }

    private static String getPresentablePath(ConfigurableWebBrowser browser) {
        return StringUtil.notNullize(PathUtil.toSystemDependentName(browser.getPath()));
    }

    @RequiredUIAccess
    private void updateCustomPathTextFieldValue(DefaultBrowserPolicy policy) {
        switch (policy) {
            case ALTERNATIVE -> myAlternativeBrowserPathBox.setValue(StringUtil.notNullize(myCustomPathValue));
            case FIRST -> setCustomPathToFirstListed();
            case SYSTEM -> myAlternativeBrowserPathBox.setValue("");
        }
    }

    @RequiredUIAccess
    private void updateFirstListedPath() {
        if (getDefaultBrowser() == DefaultBrowserPolicy.FIRST) {
            setCustomPathToFirstListed();
        }
    }

    @RequiredUIAccess
    private void setCustomPathToFirstListed() {
        for (ConfigurableWebBrowser browser : myBrowsersModel) {
            String path = browser.getPath();
            if (browser.isActive() && path != null) {
                myAlternativeBrowserPathBox.setValue(path);
                return;
            }
        }

        myAlternativeBrowserPathBox.setValue("");
    }

    Component getComponent() {
        return myRootLayout;
    }

    @RequiredUIAccess
    boolean isModified() {
        WebBrowserManagerImpl browserManager = WebBrowserManagerImpl.getInstance();

        DefaultBrowserPolicy defaultBrowserPolicy = getDefaultBrowser();
        if (getDefaultBrowserPolicy(browserManager) != defaultBrowserPolicy
            || browserManager.isShowBrowserHover() != myShowBrowserPopupCheckBox.getValueOrError()
            || browserManager.getWebServerReloadMode() != myServerReloadModeComboBox.getValue()) {
            return true;
        }

        if (defaultBrowserPolicy == DefaultBrowserPolicy.ALTERNATIVE
            && !StringUtil.notNullize(browserManager.getAlternativeBrowserPath()).equals(myAlternativeBrowserPathBox.getValue())) {
            return true;
        }

        return myWebSearchOptionsProvider.get().getEngine() != myWebSearchEngineComboBox.getValue()
            || !getBrowsers().equals(browserManager.getList());
    }

    @RequiredUIAccess
    void apply() {
        WebBrowserManagerImpl browserManager = WebBrowserManagerImpl.getInstance();

        browserManager.setUseDefaultBrowser(getDefaultBrowser() == DefaultBrowserPolicy.SYSTEM);

        if (myAlternativeBrowserPathBox.getComponent().isEnabled()) {
            browserManager.setBrowserPath(myAlternativeBrowserPathBox.getValue());
        }

        browserManager.setShowBrowserHover(myShowBrowserPopupCheckBox.getValueOrError());
        browserManager.setDefaultBrowserPolicy(getDefaultBrowser());
        browserManager.setWebServerReloadMode(myServerReloadModeComboBox.getValueOrError());
        browserManager.setList(applyBrowsers(browserManager.getList()));

        myWebSearchOptionsProvider.get().setEngine(myWebSearchEngineComboBox.getValueOrError());
    }

    /**
     * A browser which was there before keeps its instance, since it may be held outside of the manager.
     */
    @RequiredUIAccess
    private List<ConfigurableWebBrowser> applyBrowsers(List<ConfigurableWebBrowser> oldBrowsers) {
        Map<UUID, ConfigurableWebBrowser> oldById = new HashMap<>();
        for (ConfigurableWebBrowser browser : oldBrowsers) {
            oldById.put(browser.getId(), browser);
        }

        List<ConfigurableWebBrowser> result = new ArrayList<>();
        for (ConfigurableWebBrowser row : myBrowsersModel) {
            ConfigurableWebBrowser old = oldById.get(row.getId());
            if (old == null) {
                result.add(copyOf(row, row.getId()));
                continue;
            }

            old.setName(row.getName());
            old.setFamily(row.getFamily());
            old.setPath(row.getPath());
            old.setActive(row.isActive());
            old.setSpecificSettings(cloneSettings(row));
            result.add(old);
        }
        return result;
    }

    private List<ConfigurableWebBrowser> getBrowsers() {
        List<ConfigurableWebBrowser> browsers = new ArrayList<>(myBrowsersModel.getSize());
        for (ConfigurableWebBrowser browser : myBrowsersModel) {
            browsers.add(browser);
        }
        return browsers;
    }

    private DefaultBrowserPolicy getDefaultBrowser() {
        return myDefaultBrowserPolicyComboBox.getValueOrError();
    }

    @RequiredUIAccess
    void reset() {
        WebBrowserManagerImpl browserManager = WebBrowserManagerImpl.getInstance();
        DefaultBrowserPolicy effectiveDefaultBrowserPolicy = getDefaultBrowserPolicy(browserManager);
        myDefaultBrowserPolicyComboBox.setValue(effectiveDefaultBrowserPolicy);
        myServerReloadModeComboBox.setValue(browserManager.getWebServerReloadMode());

        myShowBrowserPopupCheckBox.setValue(browserManager.isShowBrowserHover());

        List<ConfigurableWebBrowser> rows = new ArrayList<>();
        for (ConfigurableWebBrowser browser : browserManager.getList()) {
            rows.add(copyOf(browser, browser.getId()));
        }
        myBrowsersModel.replaceAll(rows);

        myCustomPathValue = browserManager.getAlternativeBrowserPath();
        myAlternativeBrowserPathBox.getComponent().setEnabled(effectiveDefaultBrowserPolicy == DefaultBrowserPolicy.ALTERNATIVE);
        updateCustomPathTextFieldValue(effectiveDefaultBrowserPolicy);

        myWebSearchEngineComboBox.setValue(myWebSearchOptionsProvider.get().getEngine());
    }

    private static DefaultBrowserPolicy getDefaultBrowserPolicy(WebBrowserManager manager) {
        DefaultBrowserPolicy policy = manager.getDefaultBrowserPolicy();
        if (policy != DefaultBrowserPolicy.SYSTEM || BrowserLauncherAppless.canUseSystemDefaultBrowserPolicy()) {
            return policy;
        }
        // if system default browser policy cannot be used
        return DefaultBrowserPolicy.ALTERNATIVE;
    }

    @RequiredUIAccess
    void selectBrowser(WebBrowser browser) {
        for (ConfigurableWebBrowser row : myBrowsersModel) {
            if (row.getId().equals(browser.getId())) {
                myBrowsersTable.deselectAll();
                myBrowsersTable.select(row);
                myBrowsersTable.scrollTo(row);
                return;
            }
        }
    }

    private static ConfigurableWebBrowser copyOf(ConfigurableWebBrowser browser, UUID id) {
        return new ConfigurableWebBrowser(
            id,
            browser.getFamily(),
            browser.getName(),
            browser.getPath(),
            browser.isActive(),
            cloneSettings(browser)
        );
    }

    private static @Nullable BrowserSpecificSettings cloneSettings(ConfigurableWebBrowser browser) {
        BrowserSpecificSettings settings = browser.getSpecificSettings();
        if (settings == null) {
            return null;
        }

        BrowserSpecificSettings newSettings = browser.getFamily().createBrowserSpecificSettings();
        if (newSettings == null) {
            return null;
        }

        Element element = new Element("settings");
        XmlSerializer.serializeInto(settings, element, new SkipDefaultValuesSerializationFilters());
        XmlSerializer.deserializeInto(newSettings, element);
        return newSettings;
    }

    private static boolean isPredefined(ConfigurableWebBrowser browser) {
        return WebBrowserManagerImpl.getInstance().isPredefinedBrowser(browser);
    }

    @RequiredUIAccess
    private void addBrowser(ConfigurableWebBrowser browser) {
        myBrowsersModel.add(browser);
        myBrowsersTable.deselectAll();
        myBrowsersTable.select(browser);
        myBrowsersTable.scrollTo(browser);
    }

    private class ActiveEditor implements TableItemEditor<ConfigurableWebBrowser, Boolean> {
        @RequiredUIAccess
        @Override
        public ValueComponent<Boolean> createComponent(ConfigurableWebBrowser browser) {
            return CheckBox.create(LocalizeValue.empty(), browser.isActive());
        }

        @RequiredUIAccess
        @Override
        public void commit(ConfigurableWebBrowser browser, @Nullable Boolean value) {
            browser.setActive(Boolean.TRUE.equals(value));
            updateFirstListedPath();
        }
    }

    private static class NameEditor implements TableItemEditor<ConfigurableWebBrowser, String> {
        @RequiredUIAccess
        @Override
        public ValueComponent<String> createComponent(ConfigurableWebBrowser browser) {
            return TextBox.create(browser.getName());
        }

        @RequiredUIAccess
        @Override
        public void commit(ConfigurableWebBrowser browser, @Nullable String value) {
            browser.setName(StringUtil.notNullize(value));
        }
    }

    private class FamilyEditor implements TableItemEditor<ConfigurableWebBrowser, BrowserFamily> {
        @RequiredUIAccess
        @Override
        public ValueComponent<BrowserFamily> createComponent(ConfigurableWebBrowser browser) {
            ComboBox<BrowserFamily> comboBox = ComboBox.create(BrowserFamily.values());
            comboBox.setRenderer((presentation, item) -> renderFamily(presentation, item.getValue()));
            comboBox.setValue(browser.getFamily(), false);
            return comboBox;
        }

        @RequiredUIAccess
        @Override
        public void commit(ConfigurableWebBrowser browser, @Nullable BrowserFamily value) {
            if (value == null || value == browser.getFamily()) {
                return;
            }

            browser.setFamily(value);
            browser.setSpecificSettings(value.createBrowserSpecificSettings());
        }

        @Override
        public boolean isEditable(ConfigurableWebBrowser browser) {
            return !isPredefined(browser);
        }
    }

    private class PathEditor implements TableItemEditor<ConfigurableWebBrowser, String> {
        @RequiredUIAccess
        @Override
        public ValueComponent<String> createComponent(ConfigurableWebBrowser browser) {
            FileChooserTextBoxBuilder.Controller controller = createPathBox();
            controller.setValue(getPresentablePath(browser), false);
            // the chooser takes the focus, which may end the edit before the path is chosen
            controller.addPathChosenListener(path -> {
                commit(browser, path.toString());
                myBrowsersModel.update(browser);
            });
            return controller.getComponent();
        }

        @RequiredUIAccess
        @Override
        public void commit(ConfigurableWebBrowser browser, @Nullable String value) {
            browser.setPath(value);
            updateFirstListedPath();
        }
    }

    private class AddBrowserAction extends AddAction<ConfigurableWebBrowser> {
        @RequiredUIAccess
        @Override
        protected void doAdd(AnActionEvent e) {
            addBrowser(new ConfigurableWebBrowser());
        }
    }

    private class RemoveBrowserAction extends RemoveAction<ConfigurableWebBrowser> {
        @RequiredUIAccess
        @Override
        public void updateAtUI(AnActionEvent e) {
            super.updateAtUI(e);
            if (getSelectedValues(e).stream().anyMatch(BrowserSettingsPanel::isPredefined)) {
                e.getPresentation().setEnabled(false);
            }
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            for (ConfigurableWebBrowser browser : List.copyOf(getSelectedValues(e))) {
                if (!isPredefined(browser)) {
                    myBrowsersModel.remove(browser);
                }
            }
        }
    }

    private class EditBrowserAction extends EditAction<ConfigurableWebBrowser> {
        @RequiredUIAccess
        @Override
        public void updateAtUI(AnActionEvent e) {
            super.updateAtUI(e);
            ConfigurableWebBrowser browser = getSelectedValue(e);
            if (browser == null || browser.getSpecificSettings() == null) {
                e.getPresentation().setEnabled(false);
            }
        }

        @RequiredUIAccess
        @Override
        protected void doEdit(ConfigurableWebBrowser browser, AnActionEvent e) {
            BrowserSpecificSettings settings = cloneSettings(browser);
            if (settings == null) {
                return;
            }

            Application.get()
                .getInstance(ShowConfigurableService.class)
                .editConfigurable(myBrowsersTable, settings.createConfigurable())
                .whenComplete((value, error) -> {
                    if (error == null) {
                        browser.setSpecificSettings(settings);
                    }
                });
        }
    }

    private class CopyBrowserAction extends LegacyDumbAwareAction {
        private CopyBrowserAction() {
            super(CommonLocalize.buttonCopy(), LocalizeValue.empty(), PlatformIconGroup.actionsCopy());
        }

        @RequiredUIAccess
        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!myBrowsersTable.getSelectedItems().isEmpty());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            for (ConfigurableWebBrowser browser : List.copyOf(myBrowsersTable.getSelectedItems())) {
                addBrowser(copyOf(browser, UUID.randomUUID()));
            }
        }
    }
}
