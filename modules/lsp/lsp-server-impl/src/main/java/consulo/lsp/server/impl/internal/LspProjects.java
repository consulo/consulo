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
package consulo.lsp.server.impl.internal;

import consulo.application.Application;
import consulo.lsp.server.impl.internal.document.LspFileWatcher;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.project.internal.ProjectConfigurationTracker;
import consulo.ui.UIAccess;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2026-12-08
 */
public final class LspProjects {
    private LspProjects() {
    }

    /**
     * Opens the project of the folder before a client asks for it.
     */
    public static CompletableFuture<?> open(Application application, UIAccess uiAccess, Path folder) {
        return new LspWorkspaceManager(application, uiAccess, LspFileWatcher.getInstance(application))
            .open(List.of(folder.toUri().toString()));
    }

    /**
     * @return what completes once the projects are in the state an answer has to be found in, as the options tell
     */
    public static CompletableFuture<?> prepare(Application application, LspServerOptions options) {
        CompletableFuture<?> refreshed = options.clientWatch()
            ? CompletableFuture.completedFuture(null)
            : LspFileWatcher.getInstance(application).refreshWorkspace();
        return options.dumbWait() ? refreshed.thenCompose(ignored -> whenConfigured(application)) : refreshed;
    }

    /**
     * An answer found in a project which is not imported yet looks like any other: the client would take "nothing was
     * found" for the truth.
     *
     * @return what completes once every open project is imported and indexed
     */
    private static CompletableFuture<?> whenConfigured(Application application) {
        Project[] projects = application.getInstance(ProjectManager.class).getOpenProjects();
        CompletableFuture<?>[] waits = new CompletableFuture<?>[projects.length];
        for (int i = 0; i < projects.length; i++) {
            // a project closed meanwhile is not waited for
            waits[i] = projects[i].getInstance(ProjectConfigurationTracker.class).whenConfigured().handle((value, error) -> Boolean.TRUE);
        }
        return CompletableFuture.allOf(waits);
    }
}
