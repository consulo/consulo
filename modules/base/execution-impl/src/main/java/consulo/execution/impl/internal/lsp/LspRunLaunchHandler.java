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

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import consulo.annotation.component.ExtensionImpl;
import consulo.execution.ProgramRunnerUtil;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.executor.DefaultRunExecutor;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.protocol.Position;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * Runs a launch the client keeps - as running from a place of a document does, followed for the client the same way, but with
 * what the launch says, changed there, instead of a configuration made from the place again.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class LspRunLaunchHandler implements LspMethodHandler<RunLaunchParams> {
    @Override
    public String getMethod() {
        return "consulo/runLaunch";
    }

    @Override
    public Class<RunLaunchParams> getParamsClass() {
        return RunLaunchParams.class;
    }

    @Override
    public CompletableFuture<RunStarted> handle(LspRequestContext context, RunLaunchParams params) {
        JsonObject launch = params.launch;
        if (launch == null) {
            return failed("No launch to run");
        }
        String name = string(launch, "name");

        CompletableFuture<RunnerAndConfigurationSettings> settings;
        JsonObject place = LspLaunchEntries.findPlace(launch);
        if (place != null) {
            String uri = string(place, "uri");
            LspDocument document = uri == null ? null : context.findDocument(uri);
            if (document == null) {
                return failed("The document of the launch is not open: " + uri);
            }
            settings = LspRunConfigurations.fromContext(document, new Position(integer(place, "line"), integer(place, "character")));
        }
        else {
            Project project = context.findProject(params.uri);
            if (project == null) {
                return failed("No project is open");
            }
            settings = LspActions.run(project, Coroutine.first(UIAction.<Object, RunnerAndConfigurationSettings>apply(ignored -> {
                try {
                    return LspLaunchEntries.fromEntry(project, name == null ? "Launch" : name, launch);
                }
                catch (IOException e) {
                    throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The launch can not be run: " + e.getMessage());
                }
            })));
        }

        LspRuns runs = LspRuns.of(context);
        return settings.thenCompose(configuration -> {
            Project project = configuration.getConfiguration().getProject();
            return LspActions.run(
                project,
                Coroutine.first(UIAction.<Object, CompletableFuture<RunStarted>>apply(ignored ->
                        ProgramRunnerUtil.startProcess(project, configuration, DefaultRunExecutor.getRunExecutorInstance())
                            .whenComplete((processHandler, error) -> project.getUIAccess().give(() -> LspLaunchEntries.forget(project, configuration)))
                            .thenApply(processHandler -> runs.follow(configuration.getName(), processHandler))
                    ))
                    .then(CompletableFutureStep.<CompletableFuture<RunStarted>, RunStarted>await(started -> started))
            );
        });
    }

    private static CompletableFuture<RunStarted> failed(String message) {
        return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, message));
    }

    private static @Nullable String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    private static int integer(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsInt() : 0;
    }
}
