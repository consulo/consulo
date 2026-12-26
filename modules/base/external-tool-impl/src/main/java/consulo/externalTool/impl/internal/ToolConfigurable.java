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

package consulo.externalTool.impl.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.externalTool.impl.internal.localize.ExternalToolLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.Component;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class ToolConfigurable implements SearchableConfigurable, Configurable.NoScroll, Configurable.NoMargin, ApplicationConfigurable {
    private @Nullable ToolsPanel myPanel;

    @Override
    public String getId() {
        return "preferences.externalTools";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EXECUTION_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return ExternalToolLocalize.toolsSettingsTitle();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        ToolsPanel panel = new ToolsPanel();
        myPanel = panel;
        return panel.getComponent();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        ToolsPanel panel = myPanel;
        return panel != null && panel.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        ToolsPanel panel = myPanel;
        if (panel != null) {
            panel.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        ToolsPanel panel = myPanel;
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
