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

package consulo.ide.impl.idea.application.options.colors;

import consulo.application.localize.ApplicationLocalize;
import consulo.configurable.Configurable;
import consulo.configurable.Settings;
import consulo.configurable.internal.ConfigurableWeight;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.ide.impl.idea.ide.util.scopeChooser.ScopeChooserConfigurable;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.editor.internal.ColorPageWeights;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.Button;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;

class ScopeColorsPageFactory implements ColorAndFontPanelFactory, ConfigurableWeight {
    private static class EditScopesPanel extends PreviewPanel.Empty {
        private final HorizontalLayout myLayout;

        @RequiredUIAccess
        private EditScopesPanel() {
            myLayout = HorizontalLayout.create();
            myLayout.paddingBuilder().allSet(Space.MEDIUM).apply();
            myLayout.add(Button.create(ApplicationLocalize.buttonEditScopes(), event -> editScopes()));
        }

        @RequiredUIAccess
        private void editScopes() {
            DataContext context = DataManager.getInstance().getDataContext(myLayout);
            Settings settings = context.getData(Settings.KEY);
            Configurable configurable = settings == null ? null : settings.findConfigurableById(ScopeChooserConfigurable.PROJECT_SCOPES);
            if (configurable != null) {
                settings.clearSearchAndSelect(configurable);
                return;
            }

            Project project = context.getData(Project.KEY);
            Project[] openProjects = ProjectManager.getInstance().getOpenProjects();
            if (project == null && openProjects.length > 0) {
                project = openProjects[0];
            }
            if (project != null) {
                ShowSettingsUtil.getInstance().editConfigurable(project, new ScopeChooserConfigurable(project));
            }
        }

        @Override
        public Component getComponent() {
            return myLayout;
        }

        @Override
        public boolean isResizable() {
            return false;
        }
    }

    @Override
    @RequiredUIAccess
    public NewColorAndFontPanel createPanel(ColorAndFontOptions options) {
        PreviewPanel panel = ProjectManager.getInstance().getOpenProjects().length == 0 ? new PreviewPanel.Empty() : new EditScopesPanel();
        return new NewColorAndFontPanel(
            new SchemesPanel(options),
            new OptionsPanelImpl(options, ApplicationLocalize.titleScopeBased()),
            panel,
            ApplicationLocalize.titleScopeBased(),
            null
        );
    }

    @Override
    public LocalizeValue getPanelDisplayName() {
        return ApplicationLocalize.titleScopeBased();
    }

    @Override
    public int getConfigurableWeight() {
        return ColorPageWeights.SCOPES;
    }
}
