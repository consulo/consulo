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
import consulo.execution.executor.DefaultRunExecutor;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.protocol.TextDocumentPositionParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;

import java.util.concurrent.CompletableFuture;

/**
 * Runs what a run marker at a position runs, the way running from the gutter does: the configuration made from the
 * place becomes a temporary one of the project, and its process is followed for the client.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspRunFromContextHandler implements LspMethodHandler<TextDocumentPositionParams> {
    @Override
    public String getMethod() {
        return "consulo/runFromContext";
    }

    @Override
    public Class<TextDocumentPositionParams> getParamsClass() {
        return TextDocumentPositionParams.class;
    }

    @Override
    public CompletableFuture<RunStarted> handle(LspRequestContext context, TextDocumentPositionParams params) {
        LspDocument openDocument = context.findDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The document is not open"));
        }

        LspRuns runs = LspRuns.of(context);
        Project project = openDocument.getProject();
        return LspRunConfigurations.fromContext(openDocument, params.position).thenCompose(settings -> LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, CompletableFuture<RunStarted>>apply(ignored -> {
                    LspLaunchEntries.remember(context, project, settings, params.textDocument.uri, params.position);
                    return ProgramRunnerUtil.startProcess(project, settings, DefaultRunExecutor.getRunExecutorInstance())
                        .whenComplete((processHandler, error) -> project.getUIAccess().give(() -> LspLaunchEntries.forget(project, settings)))
                        .thenApply(processHandler -> runs.follow(settings.getName(), processHandler));
                }))
                .then(CompletableFutureStep.<CompletableFuture<RunStarted>, RunStarted>await(started -> started))
        ));
    }
}
