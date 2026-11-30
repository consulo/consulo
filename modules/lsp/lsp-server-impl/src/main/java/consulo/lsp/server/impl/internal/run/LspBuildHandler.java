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
package consulo.lsp.server.impl.internal.run;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.compiler.CompileContext;
import consulo.compiler.CompileStatusNotification;
import consulo.compiler.CompilerManager;
import consulo.compiler.CompilerMessage;
import consulo.compiler.CompilerMessageCategory;
import consulo.language.util.ModuleUtilCore;
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.LspErrorCodes;
import consulo.lsp.server.impl.internal.LspResponseException;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.BuildMessage;
import consulo.lsp.server.impl.internal.protocol.BuildParams;
import consulo.lsp.server.impl.internal.protocol.BuildResult;
import consulo.lsp.server.impl.internal.protocol.Diagnostic;
import consulo.module.Module;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/**
 * Builds the project, or the module of a file, with the compiler of the project, and answers what the compiler said
 * about which place.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspBuildHandler {
    private final Application myApplication;
    private final LspDocumentManager myDocumentManager;

    public LspBuildHandler(Application application, LspDocumentManager documentManager) {
        myApplication = application;
        myDocumentManager = documentManager;
    }

    public CompletableFuture<BuildResult> handle(BuildParams params) {
        String uri = params.uri;
        LspOpenDocument openDocument = uri == null ? null : myDocumentManager.getDocument(uri);
        Project project = openDocument != null ? openDocument.getProject() : firstProject();
        if (project == null) {
            return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, "No project is open"));
        }

        Module module = params.module && openDocument != null
            ? ReadAction.compute(() -> ModuleUtilCore.findModuleForFile(openDocument.getFile(), project))
            : null;

        CompletableFuture<BuildResult> result = new CompletableFuture<>();
        CompileStatusNotification callback =
            (aborted, errors, warnings, compileContext) -> result.complete(toResult(aborted, errors, warnings, compileContext));

        LspActions.run(project, Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
            CompilerManager compilerManager = CompilerManager.getInstance(project);
            if (params.rebuild) {
                compilerManager.rebuild(callback);
            }
            else if (module != null) {
                compilerManager.make(module, callback);
            }
            else {
                compilerManager.make(callback);
            }
            return Boolean.TRUE;
        }))).whenComplete((started, error) -> {
            if (error != null) {
                result.completeExceptionally(error);
            }
        });
        return result;
    }

    private @Nullable Project firstProject() {
        Project[] projects = myApplication.getInstance(ProjectManager.class).getOpenProjects();
        return projects.length == 0 ? null : projects[0];
    }

    private static BuildResult toResult(boolean aborted, int errors, int warnings, CompileContext compileContext) {
        BuildResult result = new BuildResult();
        result.aborted = aborted;
        result.errors = errors;
        result.warnings = warnings;

        for (CompilerMessage problem : compileContext.getProblems()) {
            BuildMessage message = new BuildMessage();
            Path file = problem.getFile();
            message.uri = file == null ? "" : file.toUri().toString();
            message.severity = problem.getCategory() == CompilerMessageCategory.ERROR ? Diagnostic.ERROR : Diagnostic.WARNING;
            message.message = problem.getMessage().get();

            int line = Math.max(0, problem.getLine() - 1);
            int column = Math.max(0, problem.getColumn() - 1);
            message.range.start.line = line;
            message.range.start.character = column;
            message.range.end.line = line;
            message.range.end.character = column;
            result.messages.add(message);
        }
        return result;
    }
}
