/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.virtualFileSystem.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.component.ComponentManager;
import consulo.component.messagebus.MessageBusConnection;
import consulo.component.util.Iconable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.platform.PlatformNioFileSystem;
import consulo.proxy.EventDispatcher;
import consulo.ui.UIAccess;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Lists;
import consulo.util.io.FileUtil;
import consulo.virtualFileSystem.CachingVirtualFileSystem;
import consulo.virtualFileSystem.LocalFileProvider;
import consulo.virtualFileSystem.RefreshableFileSystem;
import consulo.virtualFileSystem.StandardFileSystems;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFilePresentation;
import consulo.virtualFileSystem.VirtualFileSystem;
import consulo.virtualFileSystem.archive.ArchivePath;
import consulo.virtualFileSystem.event.*;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class BaseVirtualFileManager extends VirtualFileManagerEx {
    private static final Logger LOG = Logger.getInstance(BaseVirtualFileManager.class);

    private final EventDispatcher<VirtualFileListener> myVirtualFileListenerMulticaster = EventDispatcher.create(VirtualFileListener.class);
    private final List<VirtualFileManagerListener> myVirtualFileManagerListeners = Lists.newLockFreeCopyOnWriteList();

    private final Map<String, VirtualFileSystem> myVirtualFileSystems = new ConcurrentHashMap<>();
    private final Object myPlatformArchiveLock = new Object();
    private final List<VirtualFileSystem> myRefreshableFileSystems = Lists.newLockFreeCopyOnWriteList();
    private final List<AsyncFileListener> myAsyncFileListeners = Lists.newLockFreeCopyOnWriteList();
    
    protected final Application myApplication;
    private int myRefreshCount = 0;

    @Inject
    public BaseVirtualFileManager(Application application) {
        myApplication = application;

        application.getExtensionPoint(VirtualFileSystem.class).forEach(this::registerFileSystem);

        if (LOG.isDebugEnabled()) {
            addVirtualFileListener(new LoggingListener());
        }

        MessageBusConnection connect = application.getMessageBus().connect();
        connect.subscribe(BulkFileListener.class, new BulkVirtualFileListenerAdapter(myVirtualFileListenerMulticaster.getMulticaster()));

        addVirtualFileListener(application.getMessageBus().syncPublisher(VirtualFileListener.class));
    }

    private void registerFileSystem(VirtualFileSystem fileSystem) {
        if (myVirtualFileSystems.containsKey(fileSystem.getProtocol())) {
            throw new IllegalArgumentException("Duplicate file system with protocol: " + fileSystem.getProtocol());
        }

        if (!(fileSystem instanceof CachingVirtualFileSystem)) {
            fileSystem.addVirtualFileListener(myVirtualFileListenerMulticaster.getMulticaster());
        }

        if (fileSystem instanceof RefreshableFileSystem) {
            myRefreshableFileSystems.add(fileSystem);
        }
        myVirtualFileSystems.put(fileSystem.getProtocol(), fileSystem);
    }

    @Override
    public long getStructureModificationCount() {
        return 0;
    }

    @Override
    public @Nullable VirtualFileSystem getFileSystem(String protocol) {
        VirtualFileSystem fileSystem = myVirtualFileSystems.get(protocol);
        if (fileSystem != null) {
            return fileSystem;
        }
        String archiveProtocol = PlatformArchives.getArchiveProtocolOfPlatform(protocol);
        if (archiveProtocol != null && myVirtualFileSystems.get(archiveProtocol) instanceof BaseArchiveFileSystem archiveFileSystem) {
            // the archives of other platforms - known once asked for
            synchronized (myPlatformArchiveLock) {
                fileSystem = myVirtualFileSystems.get(protocol);
                if (fileSystem == null) {
                    fileSystem = archiveFileSystem.createPlatformFileSystem();
                    if (fileSystem != null) {
                        registerFileSystem(fileSystem);
                    }
                }
            }
        }
        return fileSystem;
    }

    @Override
    public long syncRefresh() {
        return doRefresh(false, null);
    }

    @Override
    public long asyncRefresh(@Nullable Runnable postAction) {
        return doRefresh(true, postAction);
    }

    protected long doRefresh(boolean asynchronous, @Nullable Runnable postAction) {
        if (!asynchronous) {
            //noinspection RequiredXAction
            UIAccess.assertIsUIThread();
        }

        for (VirtualFileSystem fileSystem : myRefreshableFileSystems) {
            if (!(fileSystem instanceof CachingVirtualFileSystem)) {
                fileSystem.refresh(asynchronous);
            }
        }

        return 0;
    }

    @Override
    public void refreshWithoutFileWatcher(boolean asynchronous) {
        if (!asynchronous) {
            //noinspection RequiredXAction
            UIAccess.assertIsUIThread();
        }

        for (VirtualFileSystem fileSystem : myRefreshableFileSystems) {
            if (fileSystem instanceof CachingVirtualFileSystem) {
                ((CachingVirtualFileSystem) fileSystem).refreshWithoutFileWatcher(asynchronous);
            }
            else {
                fileSystem.refresh(asynchronous);
            }
        }
    }

    @Override
    public @Nullable VirtualFile findFileByUrl(String url) {
        VirtualFileSystem fileSystem = getFileSystemForUrl(url);
        if (fileSystem == null) {
            return null;
        }
        return fileSystem.findFileByPath(extractPath(url));
    }

    @Override
    public @Nullable VirtualFile refreshAndFindFileByUrl(String url) {
        VirtualFileSystem fileSystem = getFileSystemForUrl(url);
        if (fileSystem == null) {
            return null;
        }
        return fileSystem.refreshAndFindFileByPath(extractPath(url));
    }

    private @Nullable VirtualFileSystem getFileSystemForUrl(String url) {
        String protocol = extractProtocol(url);
        if (protocol == null) {
            return null;
        }
        return getFileSystem(protocol);
    }

    @Override
    public void addVirtualFileListener(VirtualFileListener listener) {
        myVirtualFileListenerMulticaster.addListener(listener);
    }

    @Override
    public void addVirtualFileListener(VirtualFileListener listener, Disposable parentDisposable) {
        myVirtualFileListenerMulticaster.addListener(listener, parentDisposable);
    }

    @Override
    public void removeVirtualFileListener(VirtualFileListener listener) {
        myVirtualFileListenerMulticaster.removeListener(listener);
    }

    @Override
    public void addVirtualFileManagerListener(VirtualFileManagerListener listener) {
        myVirtualFileManagerListeners.add(listener);
    }

    @Override
    public void addVirtualFileManagerListener(VirtualFileManagerListener listener, Disposable parentDisposable) {
        addVirtualFileManagerListener(listener);
        Disposer.register(parentDisposable, () -> removeVirtualFileManagerListener(listener));
    }

    @Override
    public void removeVirtualFileManagerListener(VirtualFileManagerListener listener) {
        myVirtualFileManagerListeners.remove(listener);
    }

    @Override
    public void addAsyncFileListener(AsyncFileListener listener, Disposable parentDisposable) {
        myAsyncFileListeners.add(listener);
        Disposer.register(parentDisposable, () -> myAsyncFileListeners.remove(listener));
    }

    public List<AsyncFileListener> getAsyncFileListeners() {
        return Collections.unmodifiableList(myAsyncFileListeners);
    }

    @Override
    public void notifyPropertyChanged(
        final VirtualFile virtualFile,
        final String property,
        final @Nullable Object oldValue,
        final @Nullable Object newValue
    ) {
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                if (virtualFile.isValid() && !myApplication.isDisposed()) {
                    myApplication.runWriteAction(() -> {
                        List<VFilePropertyChangeEvent> events = Collections.singletonList(
                            new VFilePropertyChangeEvent(this, virtualFile, property, oldValue, newValue, false)
                        );
                        BulkFileListener listener = myApplication.getMessageBus().syncPublisher(BulkFileListener.class);
                        listener.before(events);
                        listener.after(events);
                    });
                }
            }
        };
        myApplication.invokeLater(runnable, myApplication.getNoneModalityState());
    }

    @Override
    public void fireBeforeRefreshStart(boolean asynchronous) {
        if (myRefreshCount++ == 0) {
            for (VirtualFileManagerListener listener : myVirtualFileManagerListeners) {
                try {
                    listener.beforeRefreshStart(asynchronous);
                }
                catch (Exception e) {
                    LOG.error(e);
                }
            }
        }
    }

    @Override
    public void fireAfterRefreshFinish(boolean asynchronous) {
        if (--myRefreshCount == 0) {
            for (VirtualFileManagerListener listener : myVirtualFileManagerListeners) {
                try {
                    listener.afterRefreshFinish(asynchronous);
                }
                catch (Exception e) {
                    LOG.error(e);
                }
            }
        }
    }

    @Override
    public long getModificationCount() {
        return 0;
    }

    @Override
    public List<LocalFileProvider> getLocalFileProviders() {
        return ContainerUtil.findAll(myVirtualFileSystems.values(), LocalFileProvider.class);
    }

    private static class LoggingListener implements VirtualFileListener {
        @Override
        public void propertyChanged(VirtualFilePropertyEvent event) {
            LOG.debug("propertyChanged: file = " +
                event.getFile() +
                ", propertyName = " +
                event.getPropertyName() +
                ", oldValue = " +
                event.getOldValue() +
                ", newValue = " +
                event.getNewValue() +
                ", requestor = " +
                event.getRequestor());
        }

        @Override
        public void contentsChanged(VirtualFileEvent event) {
            LOG.debug("contentsChanged: file = " + event.getFile() + ", requestor = " + event.getRequestor());
        }

        @Override
        public void fileCreated(VirtualFileEvent event) {
            LOG.debug("fileCreated: file = " + event.getFile() + ", requestor = " + event.getRequestor());
        }

        @Override
        public void fileDeleted(VirtualFileEvent event) {
            LOG.debug("fileDeleted: file = " + event.getFile() + ", parent = " + event.getParent() + ", requestor = " + event.getRequestor());
        }

        @Override
        public void fileMoved(VirtualFileMoveEvent event) {
            LOG.debug("fileMoved: file = " + event.getFile() + ", oldParent = " + event.getOldParent() + ", newParent = " + event.getNewParent() + ", requestor = " + event
                .getRequestor());
        }

        @Override
        public void fileCopied(VirtualFileCopyEvent event) {
            LOG.debug("fileCopied: file = " + event.getFile() + "originalFile = " + event.getOriginalFile() + ", requestor = " + event.getRequestor());
        }

        @Override
        public void beforeContentsChange(VirtualFileEvent event) {
            LOG.debug("beforeContentsChange: file = " + event.getFile() + ", requestor = " + event.getRequestor());
        }

        @Override
        public void beforePropertyChange(VirtualFilePropertyEvent event) {
            LOG.debug("beforePropertyChange: file = " +
                event.getFile() +
                ", propertyName = " +
                event.getPropertyName() +
                ", oldValue = " +
                event.getOldValue() +
                ", newValue = " +
                event.getNewValue() +
                ", requestor = " +
                event.getRequestor());
        }

        @Override
        public void beforeFileDeletion(VirtualFileEvent event) {
            LOG.debug("beforeFileDeletion: file = " + event.getFile() + ", requestor = " + event.getRequestor());
            LOG.assertTrue(event.getFile().isValid());
        }

        @Override
        public void beforeFileMovement(VirtualFileMoveEvent event) {
            LOG.debug("beforeFileMovement: file = " + event.getFile() + ", oldParent = " + event.getOldParent() + ", newParent = " + event.getNewParent() + ", requestor = " + event
                .getRequestor());
        }
    }

    @Override
    public int storeName(String name) {
        throw new AbstractMethodError();
    }

    
    @Override
    public CharSequence getVFileName(int nameId) {
        throw new AbstractMethodError();
    }

    @Override
    public @Nullable VirtualFile findFileByNioPath(Path path) {
        return findByNioPath(path, false);
    }

    @Override
    public @Nullable String getUrl(Path path) {
        if (path instanceof ArchivePath archivePath) {
            return archivePath.getVirtualFileUrl();
        }
        if (path.getFileSystem() instanceof PlatformNioFileSystem) {
            return getFileSystem(StandardFileSystems.PLATFORM_PROTOCOL) instanceof PlatformPathVirtualFileSystem platformFileSystem
                ? constructUrl(StandardFileSystems.PLATFORM_PROTOCOL, platformFileSystem.toVfsPath(path))
                : null;
        }
        if (!FileSystems.getDefault().equals(path.getFileSystem())) {
            return null;
        }
        return constructUrl(StandardFileSystems.FILE_PROTOCOL, FileUtil.toSystemIndependentName(path.toAbsolutePath().toString()));
    }

    @Override
    public @Nullable VirtualFile refreshAndFindFileByNioPath(Path path) {
        return findByNioPath(path, true);
    }

    private @Nullable VirtualFile findByNioPath(Path nioPath, boolean refresh) {
        if (nioPath instanceof ArchivePath archivePath) {
            String url = archivePath.getVirtualFileUrl();
            return refresh ? refreshAndFindFileByUrl(url) : findFileByUrl(url);
        }
        if (nioPath.getFileSystem() instanceof PlatformNioFileSystem) {
            return getFileSystem(StandardFileSystems.PLATFORM_PROTOCOL) instanceof PlatformPathVirtualFileSystem platformFileSystem
                ? platformFileSystem.findFileByNioPath(nioPath, refresh)
                : null;
        }
        if (!FileSystems.getDefault().equals(nioPath.getFileSystem())) {
            return null;
        }
        VirtualFileSystem fileSystem = getFileSystem(StandardFileSystems.FILE_PROTOCOL);
        if (fileSystem == null) {
            return null;
        }
        String path = nioPath.toString();
        return refresh ? fileSystem.refreshAndFindFileByPath(path) : fileSystem.findFileByPath(path);
    }

    @Override
    public Image getBaseFileIcon(VirtualFile file) {
        return VirtualFilePresentation.getIcon(file);
    }

    @Override
    public @Nullable Image getFileIcon(VirtualFile file, @Nullable ComponentManager project, @Iconable.IconFlags int flags) {
        return null;
    }

    @RequiredReadAction
    
    @Override
    public Image getFileIconNoDefer(VirtualFile file, @Nullable ComponentManager project, @Iconable.IconFlags int flags) {
        return Image.empty(Image.DEFAULT_ICON_SIZE);
    }
}
