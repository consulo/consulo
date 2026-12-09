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
package consulo.externalSystem.impl.internal.mcp;

import consulo.annotation.component.ExtensionImpl;
import consulo.externalSystem.autoimport.ExternalSystemProjectId;
import consulo.externalSystem.autoimport.ExternalSystemRefreshStatus;
import consulo.externalSystem.impl.internal.autoimport.AutoImportProjectTracker;
import consulo.mcp.tool.McpToolCallResult;
import consulo.mcpServer.McpToolCallContext;
import consulo.mcpServer.McpToolGroup;
import consulo.mcpServer.McpToolRegistrar;
import consulo.mcpServer.McpToolset;
import consulo.project.Project;
import consulo.project.internal.ProjectConfigurationTracker;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * @author VISTALL
 * @since 2026-12-08
 */
@ExtensionImpl
public class ProjectReloadToolset implements McpToolset {
    private static final long TIMEOUT_MINUTES = 10;

    @Override
    public McpToolGroup getGroup() {
        return McpToolGroup.BUILD_AND_RUN;
    }

    @Override
    public void registerTools(McpToolRegistrar registrar) {
        registrar.tool("reload_project")
            .description("Imports the build of the project (Maven, Gradle and others) into the IDE again, and waits until it is imported and "
                + "indexed. Use it after a build file such as pom.xml changed: until then new dependencies and modules are unresolved.")
            .idempotent()
            .requiresProject()
            .handler(ProjectReloadToolset::reloadProject);
    }

    private static CompletableFuture<McpToolCallResult> reloadProject(McpToolCallContext context) {
        Project project = context.getProject();
        return AutoImportProjectTracker.getInstance(project).reloadAllProjects()
            .thenCompose(statuses -> project.getInstance(ProjectConfigurationTracker.class).whenConfigured().thenApply(ignored -> describe(statuses)))
            .orTimeout(TIMEOUT_MINUTES, TimeUnit.MINUTES);
    }

    private static McpToolCallResult describe(Map<ExternalSystemProjectId, ExternalSystemRefreshStatus> statuses) {
        if (statuses.isEmpty()) {
            return McpToolCallResult.error("No build is linked to the project.");
        }

        StringBuilder builder = new StringBuilder();
        boolean failed = false;
        for (Map.Entry<ExternalSystemProjectId, ExternalSystemRefreshStatus> entry : statuses.entrySet()) {
            ExternalSystemProjectId projectId = entry.getKey();
            failed |= entry.getValue() != ExternalSystemRefreshStatus.SUCCESS;
            builder.append(projectId.getSystemId().getId()).append(' ').append(projectId.getExternalProjectPath())
                .append(": ").append(entry.getValue()).append('\n');
        }
        return failed ? McpToolCallResult.error(builder.toString()) : McpToolCallResult.text(builder.toString());
    }
}
