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
package consulo.execution.debug.impl.internal.setting;

import consulo.application.util.registry.Registry;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.internal.ConfigurableUIMigrationUtil;
import consulo.disposer.Disposable;
import consulo.execution.debug.localize.XDebuggerLocalize;
import consulo.execution.debug.setting.DebuggerSettingsCategory;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.IntBox;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.Indenter;
import consulo.ui.util.LabeledBuilder;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Own options of the views, and the page of a language below them when only one language has such a page. Pages of more languages
 * are child pages.
 */
class DataViewsConfigurable implements SearchableConfigurable.Parent {
    private static class UI {
        private final CheckBox mySortValues = CheckBox.create(XDebuggerLocalize.settingSortAlphabeticallyLabel());
        private final CheckBox myAutoExpressions = CheckBox.create(XDebuggerLocalize.settingEnableAutoExpressionsLabel());
        private final CheckBox myShowValuesInline = CheckBox.create(XDebuggerLocalize.settingsShowValuesInline());
        private final CheckBox myShowTooltip = CheckBox.create(XDebuggerLocalize.settingsShowValueTooltip());
        private final CheckBox myShowTooltipOnSelection = CheckBox.create(XDebuggerLocalize.settingsShowTooltipOnSelection());
        private final IntBox myTooltipDelay = IntBox.create().withRange(0, Integer.MAX_VALUE);
        private final VerticalLayout myLayout = VerticalLayout.create();

        @RequiredUIAccess
        private UI() {
            Label tooltipHint = Label.create(XDebuggerLocalize.settingsTooltipLabel(Registry.stringValue("ide.forcedShowTooltip")));
            tooltipHint.setForegroundColor(ComponentColors.DISABLED_TEXT);

            VerticalLayout editorOptions = VerticalLayout.create();
            editorOptions.add(myShowValuesInline);
            editorOptions.add(myShowTooltip);
            editorOptions.add(Indenter.indent(tooltipHint));
            editorOptions.add(LabeledBuilder.sided(XDebuggerLocalize.settingValueTooltipDelayLabel(), myTooltipDelay));
            editorOptions.add(myShowTooltipOnSelection);

            myLayout.add(mySortValues);
            myLayout.add(myAutoExpressions);
            myLayout.add(LabeledLayout.create(XDebuggerLocalize.debuggerDataviewsEditorGroup(), editorOptions));
        }

        private int getTooltipDelay() {
            return Objects.requireNonNullElse(myTooltipDelay.getValue(), XDebuggerDataViewSettings.DEFAULT_VALUE_TOOLTIP_DELAY);
        }

        private boolean isModified(XDebuggerDataViewSettings settings) {
            return mySortValues.getValueOrError() != settings.isSortValues()
                || myAutoExpressions.getValueOrError() != settings.isAutoExpressions()
                || myShowValuesInline.getValueOrError() != settings.isShowValuesInline()
                || myShowTooltip.getValueOrError() != settings.isValueTooltipAutoShow()
                || myShowTooltipOnSelection.getValueOrError() != settings.isValueTooltipAutoShowOnSelection()
                || getTooltipDelay() != settings.getValueLookupDelay();
        }

        @RequiredUIAccess
        private void reset(XDebuggerDataViewSettings settings) {
            mySortValues.setValue(settings.isSortValues());
            myAutoExpressions.setValue(settings.isAutoExpressions());
            myShowValuesInline.setValue(settings.isShowValuesInline());
            myShowTooltip.setValue(settings.isValueTooltipAutoShow());
            myShowTooltipOnSelection.setValue(settings.isValueTooltipAutoShowOnSelection());
            myTooltipDelay.setValue(settings.getValueLookupDelay());
        }

        private void apply(XDebuggerDataViewSettings settings) {
            settings.setSortValues(mySortValues.getValueOrError());
            settings.setAutoExpressions(myAutoExpressions.getValueOrError());
            settings.setShowValuesInline(myShowValuesInline.getValueOrError());
            settings.setValueTooltipAutoShow(myShowTooltip.getValueOrError());
            settings.setValueTooltipAutoShowOnSelection(myShowTooltipOnSelection.getValueOrError());
            settings.setValueLookupDelay(getTooltipDelay());
        }
    }

    private @Nullable List<Configurable> myLanguagePages;
    private @Nullable UI myUI;
    /**
     * The page of the only language, when this frontend can show it.
     */
    private @Nullable Configurable myMergedPage;

    @Override
    public String getId() {
        return "debugger.dataViews";
    }

    @Override
    public LocalizeValue getDisplayName() {
        return XDebuggerLocalize.debuggerDataviewsDisplayName();
    }

    @Override
    public boolean hasOwnContent() {
        return true;
    }

    @Override
    public boolean isVisible() {
        return true;
    }

    @Override
    public @Nullable String getHelpTopic() {
        Configurable page = getOnlyLanguagePage();
        return page == null ? null : page.getHelpTopic();
    }

    private List<Configurable> getLanguagePages() {
        List<Configurable> pages = myLanguagePages;
        if (pages == null) {
            Collection<Configurable> configurables = XDebuggerConfigurableProvider.getConfigurables(DebuggerSettingsCategory.DATA_VIEWS);
            pages = List.copyOf(configurables);
            myLanguagePages = pages;
        }
        return pages;
    }

    private @Nullable Configurable getOnlyLanguagePage() {
        List<Configurable> pages = getLanguagePages();
        return pages.size() == 1 ? pages.getFirst() : null;
    }

    @Override
    public Configurable[] getConfigurables() {
        return getOnlyLanguagePage() != null
            ? DebuggerConfigurable.EMPTY_CONFIGURABLES
            : getLanguagePages().toArray(DebuggerConfigurable.EMPTY_CONFIGURABLES);
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        UI ui = myUI;
        if (ui != null) {
            return ui.myLayout;
        }

        ui = new UI();
        myUI = ui;

        Configurable page = getOnlyLanguagePage();
        if (page != null) {
            Component pageComponent = ConfigurableUIMigrationUtil.createSupportedUIComponent(page, parentDisposable);
            if (pageComponent != null) {
                myMergedPage = page;
                ui.myLayout.add(LabeledLayout.create(page.getDisplayName(), pageComponent));
            }
        }
        return ui.myLayout;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        Configurable page = myMergedPage;
        return ui != null && ui.isModified(getSettings()) || page != null && page.isModified();
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.reset(getSettings());
        }

        Configurable page = myMergedPage;
        if (page != null) {
            page.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui != null) {
            ui.apply(getSettings());
            XDebuggerConfigurableProvider.generalApplied(DebuggerSettingsCategory.DATA_VIEWS);
        }

        Configurable page = myMergedPage;
        if (page != null && page.isModified()) {
            page.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        Configurable page = myMergedPage;
        if (page != null) {
            page.disposeUIResources();
        }

        myUI = null;
        myMergedPage = null;
        myLanguagePages = null;
    }

    private static XDebuggerDataViewSettings getSettings() {
        return XDebuggerSettingManagerImpl.getInstanceImpl().getDataViewSettings();
    }
}
