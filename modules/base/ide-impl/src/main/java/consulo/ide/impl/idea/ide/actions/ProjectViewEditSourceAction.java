/*
 * Copyright 2013-2021 consulo.io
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
package consulo.ide.impl.idea.ide.actions;

import org.jspecify.annotations.Nullable;
import consulo.project.Project;
import consulo.dataContext.DataContext;
import consulo.component.ComponentManager;
import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionRef;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigatableWithText;
import consulo.platform.base.localize.ActionLocalize;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.BaseNavigateToSourceAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.Presentation;

import java.util.Arrays;
import java.util.Objects;

@ActionImpl(id = "ProjectViewEditSource", shortcutFrom = @ActionRef(id = IdeActions.ACTION_EDIT_SOURCE))
public class ProjectViewEditSourceAction extends BaseNavigateToSourceAction {
    public ProjectViewEditSourceAction() {
        super(true);
        getTemplatePresentation().setText(ActionLocalize.actionProjectvieweditsourceText());
    }

    @Override
    public void updateInReadAction(AnActionEvent e) {
        if (e.isFromContextMenu()) {
            e.getPresentation().setEnabledAndVisible(false);
            return;
        }
        
        super.updateInReadAction(e);

        Presentation presentation = e.getPresentation();
        if (!presentation.isVisible() || !presentation.isEnabled()) {
            return;
        }

        Navigatable[] navigatables = getNavigatables(e.getDataContext());
        if (navigatables == null) {
            presentation.setEnabledAndVisible(false);
            return;
        }

        boolean find = Arrays.stream(navigatables)
            .map(it -> it instanceof NavigatableWithText navWithText ? navWithText.getNavigateActionText(true) : null)
            .filter(Objects::nonNull)
            .findAny()
            .isPresent();
        e.getPresentation().setEnabledAndVisible(find);
    }

    @Override
    protected @Nullable ComponentManager getProject(DataContext dataContext) {
        return dataContext.getData(Project.KEY);
    }
}
