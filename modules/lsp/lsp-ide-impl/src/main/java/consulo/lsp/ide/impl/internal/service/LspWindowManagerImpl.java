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
import consulo.headless.ide.impl.HeadlessIdeFrame;
import consulo.headless.ide.impl.HeadlessWindowManagerImpl;
import consulo.lsp.ide.impl.internal.LspBackgroundProgress;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.project.ui.wm.IdeFrame;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 */
@Singleton
@ServiceImpl
public class LspWindowManagerImpl extends HeadlessWindowManagerImpl {
    private final LspBackgroundProgress myBackgroundProgress;
    private final Provider<ProjectManager> myProjectManager;

    @Inject
    public LspWindowManagerImpl(LspBackgroundProgress backgroundProgress, Provider<ProjectManager> projectManager) {
        myBackgroundProgress = backgroundProgress;
        myProjectManager = projectManager;
    }

    @Override
    protected HeadlessIdeFrame createFrame(Project project) {
        return new HeadlessIdeFrame(project, new LspStatusBar(project, myBackgroundProgress));
    }

    /**
     * A background task of no project - the update of the crates.io index, for one - shows in the window of the client
     * too: the server serves one window, and a task it does not show leaves the client wondering what holds it up.
     */
    @Override
    public @Nullable IdeFrame findFrameFor(@Nullable Project project) {
        IdeFrame frame = super.findFrameFor(project);
        if (frame != null || project != null) {
            return frame;
        }

        for (Project open : myProjectManager.get().getOpenProjects()) {
            IdeFrame openFrame = super.findFrameFor(open);
            if (openFrame != null) {
                return openFrame;
            }
        }
        return null;
    }
}
