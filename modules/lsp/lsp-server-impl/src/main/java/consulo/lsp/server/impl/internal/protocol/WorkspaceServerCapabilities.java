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
package consulo.lsp.server.impl.internal.protocol;

import org.jspecify.annotations.Nullable;

/**
 * The workspace part of {@link ServerCapabilities}.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public final class WorkspaceServerCapabilities {
    public static final class WorkspaceFolders {
        // the folders come with initialize
        public boolean supported = true;
        // workspace/didChangeWorkspaceFolders is not served
        public boolean changeNotifications = false;
    }

    public WorkspaceFolders workspaceFolders = new WorkspaceFolders();
    // the will/did create, rename, delete of files are not served - left out
    public @Nullable Object fileOperations;
}
