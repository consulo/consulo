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

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.document.Document;
import consulo.execution.internal.lineMarker.RunPoint;
import consulo.execution.internal.lineMarker.RunPoints;
import consulo.execution.lineMarker.RunLineMarkerContributor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.LspCodeLensProvider;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.protocol.CodeLens;
import consulo.util.lang.StringUtil;

import java.util.List;
import java.util.function.Consumer;

/**
 * A lens for each run marker of the file, running what the marker runs.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspRunCodeLensProvider implements LspCodeLensProvider {
    private static final String RUN = "consulo.run";

    @RequiredReadAction
    @Override
    public void collect(LspDocument openDocument, PsiFile file, Document document, Consumer<CodeLens> consumer) {
        for (RunPoint runPoint : RunPoints.collect(file)) {
            PsiElement element = runPoint.element();
            int start = element.getTextRange().getStartOffset();
            if (start > document.getTextLength()) {
                continue;
            }

            CodeLens lens = new CodeLens();
            lens.range.start = LspPositions.toPosition(document, document.getLineStartOffset(runPoint.line()));
            lens.range.end = LspPositions.toPosition(document, document.getLineEndOffset(runPoint.line()));
            lens.command.title = "\u25B6 " + runPoint.configuration().getConfigurationSettings().getName();
            lens.command.command = RUN;
            // the name lets the client run the launch it keeps under that name, changed there, rather than make it again
            lens.command.arguments = List.of(
                openDocument.getUri(),
                LspPositions.toPosition(document, start),
                runPoint.configuration().getConfigurationSettings().getName()
            );
            RunLineMarkerContributor.Info info = runPoint.info();
            String tooltip = info.tooltipProvider == null ? null : info.tooltipProvider.apply(element);
            lens.command.tooltip = tooltip == null ? null : StringUtil.stripHtml(tooltip, false).trim();
            consumer.accept(lens);
        }
    }
}
