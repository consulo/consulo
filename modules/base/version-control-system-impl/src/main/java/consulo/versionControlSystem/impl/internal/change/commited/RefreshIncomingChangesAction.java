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
package consulo.versionControlSystem.impl.internal.change.commited;

import consulo.annotation.component.ActionImpl;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;

/**
 * @author yole
 */
@ActionImpl(id = "IncomingChanges.Refresh")
public class RefreshIncomingChangesAction extends LegacyDumbAwareAction {
    public RefreshIncomingChangesAction() {
        super(
            ActionLocalize.actionIncomingchangesRefreshText(),
            ActionLocalize.actionIncomingchangesRefreshDescription(),
            PlatformIconGroup.actionsRefresh()
        );
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        doRefresh(project);
    }

    @RequiredUIAccess
    public static void doRefresh(Project project) {
        CommittedChangesCache cache = CommittedChangesCache.getInstance(project);
        cache.hasCachesForAnyRoot(UIAccess.current(), notEmpty -> {
            if (notEmpty) {
                refresh(cache);
                return;
            }

            CacheSettingsDialogDescriptor.showAsync(project).whenComplete((value, error) -> {
                if (error == null) {
                    refresh(cache);
                }
            });
        });
    }

    private static void refresh(CommittedChangesCache cache) {
        cache.refreshAllCachesAsync(true, false);
        cache.refreshIncomingChangesAsync();
    }

    @Override
    public void update(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        e.getPresentation().setEnabled(project != null && !CommittedChangesCache.getInstance(project).isRefreshingIncomingChanges());
    }
}