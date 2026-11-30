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
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * @author VISTALL
 */
@Singleton
@ServiceImpl
public class LspWindowManagerImpl extends HeadlessWindowManagerImpl {
    private final LspBackgroundProgress myBackgroundProgress;

    @Inject
    public LspWindowManagerImpl(LspBackgroundProgress backgroundProgress) {
        myBackgroundProgress = backgroundProgress;
    }

    @Override
    protected HeadlessIdeFrame createFrame(Project project) {
        return new HeadlessIdeFrame(project, new LspStatusBar(project, myBackgroundProgress));
    }
}
