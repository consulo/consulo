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
package consulo.lsp.ide.impl.internal.banner;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.dataContext.DataContext;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.ui.impl.internal.LspUIAccess;
import consulo.project.Project;
import consulo.ui.Label;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEvent;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.virtualFileSystem.VirtualFile;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * {@code consulo/banner/action}: runs an action of a banner of an editor. The banner is built again, so the action is
 * the one the banner has now - when the banner is gone, nothing runs.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class LspBannerActionHandler implements LspMethodHandler<BannerActionParams> {
    private static final Object NO_INPUT = new Object();

    @Override
    public String getMethod() {
        return "consulo/banner/action";
    }

    @Override
    public Class<BannerActionParams> getParamsClass() {
        return BannerActionParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, BannerActionParams params) {
        String providerId = params.provider;
        LspBannerFile target = LspBannerFile.resolve(context, params.uri);
        if (target == null || providerId == null) {
            return CompletableFuture.completedFuture(null);
        }

        Project project = target.project();
        VirtualFile file = target.file();
        int index = params.action;

        // the banner is built again under the read lock, its action runs in the UI
        CoroutineScope scope = CoroutineScope.of(project.coroutineContext());
        scope.putCopyableUserData(UIAccess.KEY, LspUIAccess.INSTANCE);
        return Coroutine
            .first(ReadLock.<Object, List<LspBanner.Action>>apply(ignored -> {
                LspBanner banner = LspBanners.find(project, file, providerId);
                return banner == null ? List.of() : banner.getActions();
            }))
            .then(UIAction.<List<LspBanner.Action>, List<LspBanner.Action>>apply(actions -> {
                if (index >= 0 && index < actions.size()) {
                    perform(actions.get(index), project, file);
                }
                return actions;
            }))
            .runAsync(scope, NO_INPUT)
            .toFuture();
    }

    @RequiredUIAccess
    private static void perform(LspBanner.Action action, Project project, VirtualFile file) {
        if (action.listener() != null) {
            action.listener().onEvent(new ComponentEvent<>(Label.create()));
            return;
        }

        String actionId = action.actionId();
        AnAction anAction = actionId == null ? null : ActionManager.getInstance().getAction(actionId);
        if (anAction == null) {
            return;
        }
        DataContext dataContext = DataContext.builder()
            .add(Project.KEY, project)
            .add(VirtualFile.KEY, file)
            .build();
        anAction.actionPerformed(AnActionEvent.createFromAnAction(anAction, null, ActionPlaces.UNKNOWN, dataContext));
    }
}
