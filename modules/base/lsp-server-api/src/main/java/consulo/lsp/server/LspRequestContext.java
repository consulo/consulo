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

import consulo.disposer.Disposable;
import consulo.project.Project;
import consulo.util.dataholder.UserDataHolder;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * The session of one client, as a handler of a request sees it. What a handler keeps for the client between requests
 * goes into the user data of the session, and is released with {@link #getDisposable()}.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public interface LspRequestContext extends UserDataHolder {
    /**
     * @return the open document of the uri, or null when the client has not opened it
     */
    @Nullable LspDocument findDocument(String uri);

    /**
     * @return the open document of the file, or null when the client has not opened it
     */
    @Nullable LspDocument findDocument(VirtualFile file);

    /**
     * @return the project of the document of the uri, otherwise the first project the client works in, or null when it
     * works in none
     */
    @Nullable Project findProject(@Nullable String uri);

    /**
     * Sends a notification to the client.
     */
    void notify(String method, Object params);

    /**
     * @return what is disposed when the client goes away
     */
    Disposable getDisposable();
}
