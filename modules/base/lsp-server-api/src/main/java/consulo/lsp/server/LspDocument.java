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

import consulo.codeEditor.Editor;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * A document the client has open.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public interface LspDocument {
    /**
     * @return the uri the client knows the document by
     */
    String getUri();

    VirtualFile getFile();

    Project getProject();

    /**
     * @return the version of the text the client last sent
     */
    int getVersion();

    /**
     * @return the editor the document is shown in on the server, which analysis and actions of the caret work with
     */
    @Nullable Editor getEditor();
}
