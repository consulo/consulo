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
package consulo.lsp.server;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.document.Document;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.protocol.CodeLens;

import java.util.function.Consumer;

/**
 * Adds lenses to an open document, over what the editor shows above its lines.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface LspCodeLensProvider {
    /**
     * @param file     the committed file of the document
     * @param document the text of the file, which positions of the lenses are in
     */
    @RequiredReadAction
    void collect(LspDocument openDocument, PsiFile file, Document document, Consumer<CodeLens> consumer);
}
