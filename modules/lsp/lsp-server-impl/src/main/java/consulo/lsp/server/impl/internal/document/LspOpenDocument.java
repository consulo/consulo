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

import consulo.codeEditor.Editor;
import consulo.lsp.server.LspDocument;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * A document the client has open: from the open notification on the client owns its text.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspOpenDocument implements LspDocument {
    private final String myUri;
    private final VirtualFile myFile;
    private final Project myProject;

    private volatile int myVersion;
    private volatile @Nullable Editor myEditor;

    public LspOpenDocument(String uri, VirtualFile file, Project project, int version) {
        myUri = uri;
        myFile = file;
        myProject = project;
        myVersion = version;
    }

    @Override
    public String getUri() {
        return myUri;
    }

    @Override
    public VirtualFile getFile() {
        return myFile;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    public int getVersion() {
        return myVersion;
    }

    public void setVersion(int version) {
        myVersion = version;
    }

    public @Nullable Editor getEditor() {
        return myEditor;
    }

    public void setEditor(@Nullable Editor editor) {
        myEditor = editor;
    }
}
