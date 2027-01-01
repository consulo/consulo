/*
 * Copyright 2013-2022 consulo.io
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
package consulo.usage.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.hierarchy.StandardHierarchyKinds;
import consulo.language.editor.internal.hierarchy.HierarchyBrowseService;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.PsiElementUsageTarget;
import consulo.usage.UsageContextPanel;
import consulo.usage.UsageContextPanelProvider;
import consulo.usage.UsageTarget;
import consulo.usage.UsageView;
import consulo.usage.localize.UsageLocalize;

@ExtensionImpl
public class UsageContextCallHierarchyPanelProvider implements UsageContextPanelProvider {
    @Override
    @RequiredUIAccess
    public UsageContextPanel create(UsageView usageView) {
        return new UsageContextCallHierarchyPanel(usageView.getProject(), usageView.getPresentation());
    }

    @Override
    @RequiredReadAction
    public boolean isAvailableFor(UsageView usageView) {
        UsageTarget[] targets = usageView.getTargets();
        if (targets.length == 0 || !(targets[0] instanceof PsiElementUsageTarget target)) {
            return false;
        }
        PsiElement element = target.getElement();
        if (element == null || !element.isValid()) {
            return false;
        }

        Project project = element.getProject();
        return HierarchyBrowseService.getInstance(project)
            .isAvailable(StandardHierarchyKinds.CALL, UsageContextCallHierarchyPanel.createContext(project, element));
    }

    @Override
    public LocalizeValue getTabTitle() {
        return UsageLocalize.tabTitleCallHierarchy();
    }
}
