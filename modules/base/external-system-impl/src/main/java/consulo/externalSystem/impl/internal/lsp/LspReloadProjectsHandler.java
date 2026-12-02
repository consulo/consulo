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
package consulo.externalSystem.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.externalSystem.autoimport.ExternalSystemProjectTracker;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import consulo.project.ProjectManager;
import jakarta.inject.Inject;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Reloads the builds linked to the projects, as the reload action does: whatever the build systems tracked is marked
 * changed, so it is imported again even when nothing changed on disk.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@ExtensionImpl
public class LspReloadProjectsHandler implements LspMethodHandler<ReloadProjectsParams> {
    private final ProjectManager myProjectManager;

    @Inject
    public LspReloadProjectsHandler(ProjectManager projectManager) {
        myProjectManager = projectManager;
    }

    @Override
    public String getMethod() {
        return "consulo/projects/reload";
    }

    @Override
    public Class<ReloadProjectsParams> getParamsClass() {
        return ReloadProjectsParams.class;
    }

    @Override
    public CompletableFuture<Integer> handle(LspRequestContext context, ReloadProjectsParams params) {
        List<Project> projects;
        if (params.uri != null) {
            Project project = context.findProject(params.uri);
            projects = project == null ? List.of() : List.of(project);
        }
        else {
            projects = List.of(myProjectManager.getOpenProjects());
        }

        for (Project project : projects) {
            ExternalSystemProjectTracker tracker = ExternalSystemProjectTracker.getInstance(project);
            tracker.markDirtyAllProjects();
            tracker.scheduleProjectRefresh();
        }
        return CompletableFuture.completedFuture(projects.size());
    }
}
