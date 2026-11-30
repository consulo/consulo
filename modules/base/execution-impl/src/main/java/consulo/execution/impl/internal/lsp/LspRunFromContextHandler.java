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
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.execution.ProgramRunnerUtil;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.action.ConfigurationFromContext;
import consulo.execution.executor.DefaultRunExecutor;
import consulo.execution.internal.lineMarker.RunPoints;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.protocol.TextDocumentPositionParams;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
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
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Integer>apply(ignored -> {
                    Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
                    if (document == null) {
                        return -1;
                    }
                    PsiDocumentManager.getInstance(project).commitDocument(document);
                    return LspPositions.toOffset(document, params.position);
                }))
                .then(ReadLock.<Integer, Optional<ConfigurationFromContext>>apply(offset -> {
                    PsiFile psiFile = psiFile(openDocument);
                    PsiElement element = offset < 0 || psiFile == null ? null : psiFile.findElementAt(offset);
                    return Optional.ofNullable(element == null ? null : RunPoints.findConfiguration(element));
                }))
                .then(UIAction.<Optional<ConfigurationFromContext>, CompletableFuture<RunStarted>>apply(configuration -> {
                    RunnerAndConfigurationSettings settings = RunPoints.addTemporary(project, configuration.orElseThrow(
                        () -> new LspResponseException(LspErrorCodes.REQUEST_FAILED, "Nothing can be run there")
                    ));
                    return ProgramRunnerUtil.startProcess(project, settings, DefaultRunExecutor.getRunExecutorInstance())
                        .thenApply(processHandler -> runs.follow(settings.getName(), processHandler));
                }))
                .then(CompletableFutureStep.<CompletableFuture<RunStarted>, RunStarted>await(started -> started))
        );
    }

    private static @Nullable PsiFile psiFile(LspDocument openDocument) {
        return PsiManager.getInstance(openDocument.getProject()).findFile(openDocument.getFile());
    }
}
