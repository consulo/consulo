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
package consulo.lsp.server.impl.internal.document;

import consulo.annotation.component.ExtensionImpl;
import consulo.document.Document;
import consulo.document.FileDocumentSynchronizationVetoer;
import consulo.virtualFileSystem.VirtualFile;

/**
 * The client writes and reads the files of the documents it has open. Saving all the documents, as a build does first,
 * leaves them to the client, whose editor would otherwise find its file changed on disk under its own unsaved text; the
 * server takes them as saved once the client saved them. A change of such a file on disk is not loaded either: the client
 * loads it into its editor and sends it as its own change.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
@ExtensionImpl
public class LspClientDocumentSavingVetoer extends FileDocumentSynchronizationVetoer {
    @Override
    public boolean maySaveDocument(Document document, boolean isSaveExplicit) {
        LspOpenDocument openDocument = LspOpenDocument.of(document);
        return openDocument == null || openDocument.isClientSaved();
    }

    @Override
    public boolean mayReloadFileContent(VirtualFile file, Document document) {
        return LspOpenDocument.of(document) == null;
    }
}
