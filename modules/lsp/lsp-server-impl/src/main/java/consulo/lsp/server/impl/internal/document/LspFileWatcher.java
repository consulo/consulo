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
import consulo.virtualFileSystem.ManagingFS;
import consulo.virtualFileSystem.impl.internal.watcher.FileWatcherNotificationSink;
import consulo.virtualFileSystem.impl.internal.watcher.PluggableFileWatcher;
import org.jspecify.annotations.Nullable;

import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Watches the local files through the client: the client watches the folders of its workspace and reports what changed
 * there, the server has no watcher of its own. The roots outside of those folders - the libraries, the SDKs - nobody
 * watches, they are scanned when refreshed.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@ExtensionImpl
public class LspFileWatcher extends PluggableFileWatcher {
    private final Set<Path> myWorkspaceFolders = new CopyOnWriteArraySet<>();

    private volatile @Nullable FileWatcherNotificationSink mySink;
    private volatile List<Path> myRecursiveRoots = List.of();
    private volatile List<Path> myFlatRoots = List.of();

    /**
     * The client watches the folder from now on.
     */
    public void addWorkspaceFolder(Path folder) {
        // the roots outside the folders are told in the next round of setWatchRoots - the sink takes them only there,
        // and opening the project of the folder starts one
        myWorkspaceFolders.add(folder.toAbsolutePath().normalize());
    }

    /**
     * The content or the attributes of the file at the path changed.
     */
    public void notifyChanged(Path path) {
        FileWatcherNotificationSink sink = mySink;
        if (sink != null) {
            sink.notifyDirtyPath(path);
        }
    }

    /**
     * A file was created or deleted at the path.
     */
    public void notifyCreatedOrDeleted(Path path) {
        FileWatcherNotificationSink sink = mySink;
        if (sink != null) {
            sink.notifyPathCreatedOrDeleted(path);
        }
    }

    @Override
    public boolean isApplicable(FileSystem fileSystem) {
        return fileSystem == FileSystems.getDefault();
    }

    @Override
    public void initialize(ManagingFS managingFS, FileWatcherNotificationSink notificationSink) {
        mySink = notificationSink;
    }

    @Override
    public void dispose() {
        mySink = null;
    }

    @Override
    public boolean isOperational() {
        return mySink != null;
    }

    @Override
    public boolean isSettingRoots() {
        return false;
    }

    @Override
    public void setWatchRoots(List<Path> recursive, List<Path> flat) {
        myRecursiveRoots = recursive;
        myFlatRoots = flat;
        reportManualRoots();
    }

    private void reportManualRoots() {
        FileWatcherNotificationSink sink = mySink;
        if (sink == null) {
            return;
        }

        List<Path> manual = new ArrayList<>();
        for (Path root : myRecursiveRoots) {
            if (!isInWorkspace(root)) {
                manual.add(root);
            }
        }
        for (Path root : myFlatRoots) {
            if (!isInWorkspace(root)) {
                manual.add(root);
            }
        }
        sink.notifyManualWatchRoots(manual);
    }

    private boolean isInWorkspace(Path path) {
        for (Path folder : myWorkspaceFolders) {
            if (path.startsWith(folder)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void startup() {
    }

    @Override
    public void shutdown() {
    }
}
