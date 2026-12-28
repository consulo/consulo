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
package consulo.language.inject.advanced.impl.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.language.inject.advanced.Configuration;
import consulo.language.inject.advanced.InjectionEditorService;
import consulo.language.inject.advanced.InjectorUtils;
import consulo.language.inject.advanced.LanguageInjectionSupport;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * @author Gregory.Shrago
 */
@ExtensionImpl
public class InjectionsConfigurable implements SearchableConfigurable.Parent, Configurable.NoScroll, ProjectConfigurable {
    private final Project myProject;
    private final InjectionEditorService myEditorService;

    private @Nullable InjectionsPanel myPanel;
    private Configurable @Nullable [] myConfigurables;

    @Inject
    public InjectionsConfigurable(Project project, InjectionEditorService editorService) {
        myProject = project;
        myEditorService = editorService;
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        InjectionsModel model = new InjectionsModel(Configuration.getProjectInstance(myProject));
        InjectionsPanel panel = new InjectionsPanel(myProject, myEditorService, model, uiDisposable);
        myPanel = panel;
        return panel.getComponent();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        return myPanel != null && myPanel.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        if (myPanel != null) {
            myPanel.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        if (myPanel != null) {
            myPanel.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myPanel = null;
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
    public Configurable[] getConfigurables() {
        Configurable[] configurables = myConfigurables;
        if (configurables == null) {
            Configuration configuration = Configuration.getProjectInstance(myProject);
            List<Configurable> list = new ArrayList<>();
            for (LanguageInjectionSupport support : InjectorUtils.getActiveInjectionSupports()) {
                list.addAll(Arrays.asList(support.createSettings(myProject, configuration)));
            }
            list.sort(Comparator.comparing(configurable -> configurable.getDisplayName().get()));
            configurables = list.toArray(new Configurable[0]);
            myConfigurables = configurables;
        }
        return configurables;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LanguageInjectAdvancedLocalize.configurableInjections();
    }

    @Override
    public String getId() {
        return "IntelliLang.Configuration";
    }

    @Override
    public String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }
}
