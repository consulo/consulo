/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package consulo.diff.impl.internal.action;

import consulo.project.Project;
import consulo.dataContext.DataContext;
import consulo.component.ComponentManager;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.DumbAware;
import consulo.diff.DiffContext;
import consulo.diff.DiffDataKeys;
import consulo.diff.DiffUserDataKeys;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.request.DiffRequest;
import consulo.navigation.Navigatable;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.BaseNavigateToSourceAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.util.ActionUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

public class OpenInEditorAction extends BaseNavigateToSourceAction implements DumbAware {
    public static final Key<OpenInEditorAction> KEY = Key.create("DiffOpenInEditorAction");

    private final @Nullable Runnable myAfterRunnable;

    public OpenInEditorAction(@Nullable Runnable afterRunnable) {
        super(
            ActionLocalize.actionEditsourceText(),
            ActionLocalize.actionEditsourceDescription(),
            PlatformIconGroup.actionsEditsource(),
            true
        );
        ActionUtil.copyFrom(this, IdeActions.ACTION_EDIT_SOURCE);
        myAfterRunnable = afterRunnable;
    }

    @Override
    @RequiredReadAction
    public void updateInReadAction(AnActionEvent e) {
        if (!e.isFromActionToolbar()) {
            e.getPresentation().setEnabledAndVisible(true);
            return;
        }

        DiffRequest request = e.getData(DiffDataKeys.DIFF_REQUEST);
        DiffContext context = e.getData(DiffDataKeys.DIFF_CONTEXT);

        if (DiffImplUtil.isUserDataFlagSet(DiffUserDataKeys.GO_TO_SOURCE_DISABLE, request, context)) {
            e.getPresentation().setEnabledAndVisible(false);
            return;
        }

        Navigatable[] navigatables = e.getData(DiffDataKeys.NAVIGATABLE_ARRAY);
        if (navigatables == null || !ContainerUtil.exists(navigatables, navigatable -> navigatable.calcNavigateOptions().canNavigate())) {
            e.getPresentation().setVisible(true);
            e.getPresentation().setEnabled(false);
            return;
        }

        e.getPresentation().setEnabledAndVisible(true);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Navigatable[] navigatables = e.getData(DiffDataKeys.NAVIGATABLE_ARRAY);
        if (navigatables == null) {
            return;
        }

        openEditor(e.getData(Project.KEY), navigatables);
    }

    @RequiredReadAction
    public void openEditor(@Nullable Project project, Navigatable navigatable) {
        openEditor(project, new Navigatable[]{navigatable});
    }

    @RequiredReadAction
    public void openEditor(@Nullable Project project, Navigatable[] navigatables) {
        boolean success = false;
        for (Navigatable navigatable : navigatables) {
            if (navigatable.calcNavigateOptions().canNavigate()) {
                NavigationRunner.navigate(project, navigatable, true);
                success = true;
            }
        }
        if (success && myAfterRunnable != null) {
            myAfterRunnable.run();
        }
    }

    @Override
    protected @Nullable ComponentManager getProject(DataContext dataContext) {
        return dataContext.getData(Project.KEY);
    }
}
