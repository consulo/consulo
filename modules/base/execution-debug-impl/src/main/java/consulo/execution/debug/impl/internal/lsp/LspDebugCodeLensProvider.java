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
package consulo.execution.debug.impl.internal.lsp;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.document.Document;
import consulo.execution.debug.DefaultDebugExecutor;
import consulo.execution.internal.lineMarker.RunPoint;
import consulo.execution.internal.lineMarker.RunPoints;
import consulo.execution.runner.RunnerRegistry;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.LspCodeLensProvider;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.protocol.CodeLens;

import java.util.List;
import java.util.function.Consumer;

/**
 * A lens which debugs what a run marker runs, where the configuration can be debugged.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
@ExtensionImpl
public class LspDebugCodeLensProvider implements LspCodeLensProvider {
    private static final String DEBUG = "consulo.debug";

    @RequiredReadAction
    @Override
    public void collect(LspDocument openDocument, PsiFile file, Document document, Consumer<CodeLens> consumer) {
        RunnerRegistry registry = RunnerRegistry.getInstance();
        for (RunPoint runPoint : RunPoints.collect(file)) {
            PsiElement element = runPoint.element();
            int start = element.getTextRange().getStartOffset();
            if (start > document.getTextLength()) {
                continue;
            }
            if (registry.getRunner(DefaultDebugExecutor.EXECUTOR_ID, runPoint.configuration().getConfiguration()) == null) {
                continue;
            }

            CodeLens lens = new CodeLens();
            lens.range.start = LspPositions.toPosition(document, document.getLineStartOffset(runPoint.line()));
            lens.range.end = LspPositions.toPosition(document, document.getLineEndOffset(runPoint.line()));
            lens.command.title = "Debug";
            lens.command.command = DEBUG;
            lens.command.arguments = List.of(
                openDocument.getUri(),
                LspPositions.toPosition(document, start),
                runPoint.configuration().getConfigurationSettings().getName()
            );
            consumer.accept(lens);
        }
    }
}
