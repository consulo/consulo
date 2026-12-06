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
package consulo.lsp.ide.impl.internal.service;

import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.RoamingType;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.headless.ide.impl.HeadlessToolWindowManagerImpl;
import consulo.project.Project;
import consulo.project.ui.impl.internal.wm.ToolWindowManagerBase;
import consulo.project.ui.wm.WindowManager;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import java.util.concurrent.CompletableFuture;

/**
 * Tool windows have nowhere to be shown, so none is filled.
 *
 * @author VISTALL
 */
@Singleton
@ServiceImpl
@State(name = ToolWindowManagerBase.ID, storages = @Storage(value = StoragePathMacros.WORKSPACE_FILE, roamingType = RoamingType.DISABLED))
public class LspToolWindowManagerImpl extends HeadlessToolWindowManagerImpl {
    @Inject
    public LspToolWindowManagerImpl(Project project, Provider<WindowManager> windowManager) {
        super(project, windowManager);
    }

    @Override
    public CompletableFuture<?> registerToolWindowsFromBeans(UIAccess uiAccess) {
        return CompletableFuture.completedFuture(null);
    }

    /**
     * Tool windows are still registered later, as when the roots of the project change, and a build puts its results into
     * the one it has. Nobody sees them, so none gets the content of its factory - which may need another frontend, or start
     * processes.
     */
    @Override
    @RequiredUIAccess
    protected void initContent(boolean visible, Object label, Runnable runnable) {
    }
}
