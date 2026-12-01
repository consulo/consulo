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

import consulo.application.concurrent.coroutine.ReadLock;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.action.ConfigurationFromContext;
import consulo.execution.internal.lineMarker.RunPoints;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.protocol.Position;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The configuration a run marker at a position runs, the way running from the gutter makes it: it becomes a temporary
 * configuration of the project.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
public final class LspRunConfigurations {
    private LspRunConfigurations() {
    }

    public static CompletableFuture<RunnerAndConfigurationSettings> fromContext(LspDocument openDocument, Position position) {
        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Integer>apply(ignored -> {
                    Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
                    if (document == null) {
                        return -1;
                    }
                    PsiDocumentManager.getInstance(project).commitDocument(document);
                    return LspPositions.toOffset(document, position);
                }))
                .then(ReadLock.<Integer, Optional<ConfigurationFromContext>>apply(offset -> {
                    PsiFile psiFile = PsiManager.getInstance(project).findFile(openDocument.getFile());
                    PsiElement element = offset < 0 || psiFile == null ? null : psiFile.findElementAt(offset);
                    return Optional.ofNullable(element == null ? null : RunPoints.findConfiguration(element));
                }))
                .then(UIAction.<Optional<ConfigurationFromContext>, RunnerAndConfigurationSettings>apply(configuration ->
                    RunPoints.addTemporary(project, configuration.orElseThrow(
                        () -> new LspResponseException(LspErrorCodes.REQUEST_FAILED, "Nothing can be run there")
                    ))
                ))
        );
    }
}
