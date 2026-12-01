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

import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.TaskInfo;
import consulo.headless.ide.impl.HeadlessStatusBar;
import consulo.lsp.ide.impl.internal.LspBackgroundProgress;
import consulo.project.Project;
import consulo.util.lang.Pair;

import java.util.List;

/**
 * A status bar nobody sees, which hands the background tasks announced to it on, so the client can be told of them.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspStatusBar extends HeadlessStatusBar {
    private final LspBackgroundProgress myBackgroundProgress;

    public LspStatusBar(Project project, LspBackgroundProgress backgroundProgress) {
        super(project);
        myBackgroundProgress = backgroundProgress;
    }

    @Override
    public void addProgress(ProgressIndicator indicator, TaskInfo info) {
        myBackgroundProgress.add(indicator, info);
    }

    @Override
    public List<Pair<TaskInfo, ProgressIndicator>> getBackgroundProcesses() {
        return myBackgroundProgress.getTasks();
    }
}
