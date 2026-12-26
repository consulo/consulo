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
package consulo.ide.impl.idea.application.options.colors;

import consulo.application.ApplicationPropertiesComponent;
import consulo.colorScheme.ui.ColorAndFontDescription;
import consulo.colorScheme.ui.ColorAndFontDescriptionPanel;
import consulo.colorScheme.ui.ColorDescriptionPanel;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.Settings;
import consulo.dataContext.DataManager;
import consulo.localize.LocalizeValue;
import consulo.proxy.EventDispatcher;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;

public class OptionsPanelImpl implements OptionsPanel {
    public static final String SELECTED_COLOR_OPTION_PROPERTY = "selected.color.option.type";

    private final ColorOptionsTree myOptionsTree;
    private final ColorDescriptionPanel myOptionsPanel;
    private final ColorAndFontOptions myOptions;
    private final EventDispatcher<ColorAndFontSettingsListener> myDispatcher = EventDispatcher.create(ColorAndFontSettingsListener.class);
    private final DockLayout myLayout;

    @RequiredUIAccess
    public OptionsPanelImpl(ColorAndFontOptions options, LocalizeValue categoryName) {
        this(options, categoryName, new ColorAndFontDescriptionPanel());
    }

    @RequiredUIAccess
    public OptionsPanelImpl(ColorAndFontOptions options, LocalizeValue categoryName, ColorDescriptionPanel optionsPanel) {
        myOptions = options;
        myOptionsPanel = optionsPanel;

        optionsPanel.addListener(new ColorDescriptionPanel.Listener() {
            @Override
            public void onSettingsChanged() {
                myDispatcher.getMulticaster().settingsChanged();
            }

            @Override
            @RequiredUIAccess
            public void onHyperLinkClicked(String pageName, String attributeName) {
                showInheritedOption(pageName, attributeName);
            }
        });

        myOptionsTree = new ColorOptionsTree(categoryName, this::showSelectedOption);

        DockLayout detailsLayout = DockLayout.create(Space.NONE);
        detailsLayout.paddingBuilder().allSet(Space.MEDIUM).apply();
        detailsLayout.top(optionsPanel.getUIComponent());

        myLayout = DockLayout.create(Space.NONE);
        myLayout.center(myOptionsTree.getComponent());
        myLayout.right(detailsLayout);
    }

    @RequiredUIAccess
    private void showInheritedOption(String pageName, String attributeName) {
        Settings settings = DataManager.getInstance().getDataContext(myOptionsTree.getTree()).getData(Settings.KEY);
        SearchableConfigurable page = myOptions.findSubConfigurable(pageName);
        if (page == null || settings == null) {
            return;
        }

        Runnable runnable = page.enableSearch(attributeName);
        UIAccess uiAccess = UIAccess.current();
        settings.clearSearchAndSelect(page).whenCompleteAsync((value, error) -> {
            if (error == null && runnable != null) {
                runnable.run();
            }
        }, uiAccess);
    }

    @Override
    public void addListener(ColorAndFontSettingsListener listener) {
        myDispatcher.addListener(listener);
    }

    @RequiredUIAccess
    private void showSelectedOption() {
        ColorAndFontDescription description = myOptionsTree.getSelectedDescriptor();
        if (description != null) {
            ApplicationPropertiesComponent.getInstance().setValue(SELECTED_COLOR_OPTION_PROPERTY, description.getType());
            myOptionsPanel.reset(description);
            myDispatcher.getMulticaster().selectedOptionChanged(description);
        }
        else {
            myOptionsPanel.resetDefault();
        }
    }

    @Override
    public Component getComponent() {
        return myLayout;
    }

    @Override
    @RequiredUIAccess
    public void updateOptionsList() {
        myOptionsTree.fillOptions(myOptions);

        if (!myOptionsTree.hasSelection()) {
            String preselectedType = ApplicationPropertiesComponent.getInstance().getValue(SELECTED_COLOR_OPTION_PROPERTY);
            if (preselectedType != null) {
                myOptionsTree.selectOptionByType(preselectedType);
            }

            if (myOptionsTree.hasSelection()) {
                return;
            }
        }
        showSelectedOption();
    }

    @Override
    public Runnable showOption(String attributeDisplayName) {
        return () -> myOptionsTree.selectOptionByName(attributeDisplayName);
    }

    @Override
    @RequiredUIAccess
    public void applyChangesToScheme() {
        ColorAndFontDescription descriptor = myOptionsTree.getSelectedDescriptor();
        if (descriptor != null) {
            myOptionsPanel.apply(descriptor, myOptions.getSelectedScheme());
        }
    }

    @Override
    @RequiredUIAccess
    public void discardChanges() {
        ColorAndFontDescription descriptor = myOptionsTree.getSelectedDescriptor();
        if (descriptor != null) {
            myOptionsPanel.reset(descriptor);
        }
    }

    @Override
    @RequiredUIAccess
    public void selectOption(String attributeType) {
        myOptionsTree.selectOptionByType(attributeType);
    }

    @Override
    public void disposeUIResources() {
        myOptionsTree.dispose();
    }
}
