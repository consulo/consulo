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
package consulo.lsp.server.impl.internal.feature;

import consulo.application.ReadAction;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.lsp.server.impl.internal.protocol.FileContentParams;
import consulo.virtualFileSystem.VirtualFile;

import java.util.concurrent.CompletableFuture;

/**
 * Answers the text of a file which is not on disk as such, the way the editor would show it - a compiled class as
 * the source read back from it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspFileContentHandler {
    public CompletableFuture<String> handle(FileContentParams params) {
        return CompletableFuture.completedFuture(ReadAction.compute(() -> {
            VirtualFile file = LspLocations.findFile(params.uri);
            if (file == null || !file.isValid() || file.isDirectory()) {
                return "";
            }

            Document document = FileDocumentManager.getInstance().getDocument(file);
            return document == null ? "" : document.getText();
        }));
    }
}
