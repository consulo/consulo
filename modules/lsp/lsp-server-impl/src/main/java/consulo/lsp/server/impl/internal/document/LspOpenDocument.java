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
import consulo.disposer.Disposable;
import consulo.lsp.server.LspDocument;
import consulo.document.Document;
import consulo.project.Project;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * A document the client has open: from the open notification on the client owns its text, and what the server changes in
 * it on its own is pushed to the client.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspOpenDocument implements LspDocument {
    /**
     * The open document of the client a document of the server stands for: the client saves it, the server does not.
     */
    public static final Key<LspOpenDocument> KEY = Key.create("LspOpenDocument");

    private final String myUri;
    private final VirtualFile myFile;
    private final Project myProject;

    private volatile int myVersion;
    private volatile @Nullable Editor myEditor;

    private final Disposable myDisposable = Disposable.newDisposable("LspOpenDocument");

    private @Nullable String myClientText;

    private boolean myClientSaved;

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

    @Override
    public int getVersion() {
        return myVersion;
    }

    public void setVersion(int version) {
        myVersion = version;
    }

    @Override
    public @Nullable Editor getEditor() {
        return myEditor;
    }

    public void setEditor(@Nullable Editor editor) {
        myEditor = editor;
    }

    /**
     * @return what is disposed when the client closes the document
     */
    public Disposable getDisposable() {
        return myDisposable;
    }

    /**
     * @return the text the client has, as far as the server knows, or null when the server does not follow it
     */
    public @Nullable String getClientText() {
        return myClientText;
    }

    public void setClientText(@Nullable String clientText) {
        myClientText = clientText;
    }

    /**
     * @return whether the document of the server is being marked saved after the client saved its text
     */
    public boolean isClientSaved() {
        return myClientSaved;
    }

    public void setClientSaved(boolean clientSaved) {
        myClientSaved = clientSaved;
    }

    public static @Nullable LspOpenDocument of(Document document) {
        return document.getUserData(KEY);
    }
}
