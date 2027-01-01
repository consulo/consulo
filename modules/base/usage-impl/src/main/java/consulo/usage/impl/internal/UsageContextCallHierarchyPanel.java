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
/*
 * Copyright 2013-2027 consulo.io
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

import consulo.dataContext.DataContext;
import consulo.disposer.Disposer;
import consulo.language.editor.hierarchy.StandardHierarchyKinds;
import consulo.language.editor.internal.hierarchy.HierarchyBrowseService;
import consulo.language.editor.internal.hierarchy.HierarchyBrowser;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageContextPanelBase;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewPresentation;
import consulo.usage.localize.UsageLocalize;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class UsageContextCallHierarchyPanel extends UsageContextPanelBase {
    private @Nullable HierarchyBrowser myBrowser;

    @RequiredUIAccess
    public UsageContextCallHierarchyPanel(Project project, UsageViewPresentation presentation) {
        super(project, presentation);
    }

    @Override
    public void dispose() {
        super.dispose();
        myBrowser = null;
    }

    @Override
    @RequiredUIAccess
    protected void updateLayoutLater(@Nullable List<? extends UsageInfo> infos) {
        PsiElement element = infos == null || infos.isEmpty() ? null : infos.get(0).getElement();
        HierarchyBrowser oldBrowser = myBrowser;
        HierarchyBrowser browser = element == null
            ? null
            : HierarchyBrowseService.getInstance(myProject).createBrowser(StandardHierarchyKinds.CALL, createContext(myProject, element));
        myBrowser = browser;

        if (browser == null) {
            showEmptyText(UsageLocalize.selectTheUsageToPreview());
        }
        else {
            Disposer.register(this, browser);
            showContent(browser.getUIComponent());
        }

        if (oldBrowser != null) {
            Disposer.dispose(oldBrowser);
        }
    }

    static DataContext createContext(Project project, PsiElement element) {
        return DataContext.builder().add(Project.KEY, project).add(PsiElement.KEY, element).build();
    }
}
