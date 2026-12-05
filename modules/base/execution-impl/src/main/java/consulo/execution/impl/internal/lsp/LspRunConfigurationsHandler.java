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
package consulo.execution.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.execution.ProgramRunnerUtil;
import consulo.execution.RunManager;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.configuration.ConfigurationType;
import consulo.execution.executor.Executor;
import consulo.execution.executor.ExecutorRegistry;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The run configurations of a project, each with the executors that can start it - run, debug, and what plugins add -
 * so that the client can offer them by name.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class LspRunConfigurationsHandler implements LspMethodHandler<RunConfigurationsParams> {
    @Override
    public String getMethod() {
        return "consulo/runConfigurations";
    }

    @Override
    public Class<RunConfigurationsParams> getParamsClass() {
        return RunConfigurationsParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, RunConfigurationsParams params) {
        Project project = context.findProject(params.uri);
        if (project == null) {
            return CompletableFuture.completedFuture(List.of());
        }
        return LspActions.run(project, Coroutine.first(UIAction.<Object, List<Map<String, Object>>>apply(ignored -> {
            RunManager runManager = RunManager.getInstance(project);
            RunnerAndConfigurationSettings selected = runManager.getSelectedConfiguration();
            Executor[] executors = ExecutorRegistry.getInstance().getRegisteredExecutors();
            List<Map<String, Object>> result = new ArrayList<>();
            for (RunnerAndConfigurationSettings settings : runManager.getAllSettings()) {
                ConfigurationType type = settings.getType();
                Map<String, Object> configuration = new LinkedHashMap<>();
                configuration.put("name", settings.getName());
                configuration.put("type", type == null ? "" : type.getDisplayName().get());
                configuration.put("temporary", settings.isTemporary());
                configuration.put("selected", settings == selected);
                List<String> executorIds = new ArrayList<>();
                for (Executor executor : executors) {
                    if (ProgramRunnerUtil.getRunner(executor.getId(), settings) != null) {
                        executorIds.add(executor.getId());
                    }
                }
                configuration.put("executors", executorIds);
                result.add(configuration);
            }
            return result;
        })));
    }
}
