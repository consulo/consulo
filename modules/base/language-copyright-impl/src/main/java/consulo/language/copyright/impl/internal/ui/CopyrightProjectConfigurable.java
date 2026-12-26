/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.language.copyright.impl.internal.ui;

import consulo.annotation.component.ExtensionImpl;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.language.copyright.localize.LanguageCopyrightLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class CopyrightProjectConfigurable extends SearchableConfigurable.Parent.Abstract
    implements Configurable.NoScroll, ProjectConfigurable {
    private final Project myProject;
    private final CopyrightProfilesPanel myProfilesPanel;

    private @Nullable ProjectSettingsPanel myOptionsPanel;

    @Inject
    public CopyrightProjectConfigurable(Project project) {
        myProject = project;
        myProfilesPanel = new CopyrightProfilesPanel(project);
        myProfilesPanel.setProfilesListener(() -> {
            ProjectSettingsPanel optionsPanel = myOptionsPanel;
            if (optionsPanel != null) {
                optionsPanel.profilesChanged();
            }
        });
    }

    @Override
    public String getId() {
        return "copyright";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LanguageCopyrightLocalize.configurableCopyrightprojectconfigurableDisplayName();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        ProjectSettingsPanel optionsPanel = new ProjectSettingsPanel(myProject, myProfilesPanel);
        myOptionsPanel = optionsPanel;
        return optionsPanel.getComponent();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        ProjectSettingsPanel optionsPanel = myOptionsPanel;
        return optionsPanel != null && optionsPanel.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        ProjectSettingsPanel optionsPanel = myOptionsPanel;
        if (optionsPanel != null) {
            optionsPanel.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        ProjectSettingsPanel optionsPanel = myOptionsPanel;
        if (optionsPanel != null) {
            optionsPanel.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myOptionsPanel = null;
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
    protected Configurable[] buildConfigurables() {
        return new Configurable[]{myProfilesPanel, new CopyrightFormattingConfigurable(myProject)};
    }
}
