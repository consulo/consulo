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
package consulo.language.editor.impl.internal.template.setting;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.language.editor.impl.internal.template.TemplateImpl;
import consulo.language.editor.impl.internal.template.TemplateSettingsImpl;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.template.TemplateSettings;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogService;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class LiveTemplatesConfigurable implements SearchableConfigurable, Configurable.NoScroll, ApplicationConfigurable {
    private final Application myApplication;
    private final TemplateSettingsImpl mySettings;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;
    private final DialogService myDialogService;

    private @Nullable LiveTemplatesPanel myPanel;

    @Inject
    public LiveTemplatesConfigurable(
        Application application,
        TemplateSettings settings,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        DialogService dialogService
    ) {
        myApplication = application;
        mySettings = (TemplateSettingsImpl) settings;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
        myDialogService = dialogService;
    }

    /**
     * Adds a template to the opened page. It is stored when the page is applied.
     */
    @RequiredUIAccess
    public void addTemplate(TemplateImpl template) {
        LiveTemplatesPanel panel = myPanel;
        if (panel != null) {
            panel.addTemplate(template);
        }
    }

    /**
     * Selects a template on the opened page.
     */
    @RequiredUIAccess
    public void editTemplate(String groupName, String key) {
        LiveTemplatesPanel panel = myPanel;
        if (panel != null) {
            panel.editTemplate(groupName, key);
        }
    }

    @Override
    public String getId() {
        return "editing.templates";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return CodeInsightLocalize.templatesSettingsPageTitle();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        LiveTemplatesPanel panel =
            new LiveTemplatesPanel(myApplication, mySettings, myEditorBoxBuilderFactory, myDialogService, uiDisposable);
        myPanel = panel;
        return panel.getComponent();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        LiveTemplatesPanel panel = myPanel;
        return panel != null && panel.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        LiveTemplatesPanel panel = myPanel;
        if (panel != null) {
            panel.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        LiveTemplatesPanel panel = myPanel;
        if (panel != null) {
            panel.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myPanel = null;
    }
}
