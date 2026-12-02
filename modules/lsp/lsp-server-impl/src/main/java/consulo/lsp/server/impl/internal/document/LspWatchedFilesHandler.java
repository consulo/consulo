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

import consulo.lsp.server.impl.internal.protocol.DidChangeWatchedFilesParams;
import consulo.lsp.server.impl.internal.protocol.FileEvent;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.VirtualFile;

import java.net.URI;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Brings the files the client saw change on disk up to date. The client is the one watching the workspace, so what
 * it reports is all that is known about changes made outside of the documents it has open: it goes to the
 * {@link LspFileWatcher watcher}, and only what it reported is refreshed.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspWatchedFilesHandler {
    private static final int CHANGED = 2;

    private final LspFileWatcher myWatcher;

    public LspWatchedFilesHandler(LspFileWatcher watcher) {
        myWatcher = watcher;
    }

    public CompletableFuture<?> handle(DidChangeWatchedFilesParams params) {
        LocalFileSystem fileSystem = LocalFileSystem.getInstance();

        Set<VirtualFile> files = new LinkedHashSet<>();
        for (FileEvent change : params.changes) {
            Path path;
            try {
                path = Path.of(URI.create(change.uri));
            }
            catch (RuntimeException e) {
                continue;
            }

            if (change.type == CHANGED) {
                myWatcher.notifyChanged(path);
            }
            else {
                myWatcher.notifyCreatedOrDeleted(path);
            }

            // a created file is not known yet, the nearest known folder above is what has to be looked at again
            VirtualFile file = null;
            while (path != null && file == null) {
                file = fileSystem.findFileByNioFile(path);
                path = path.getParent();
            }

            if (file != null) {
                files.add(file);
            }
        }

        if (!files.isEmpty()) {
            RefreshQueue.getInstance().refresh(true, true, null, files);
        }
        return CompletableFuture.completedFuture(null);
    }
}
