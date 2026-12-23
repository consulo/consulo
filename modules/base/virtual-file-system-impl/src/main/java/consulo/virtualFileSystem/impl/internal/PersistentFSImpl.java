// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.virtualFileSystem.impl.internal;

import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.util.LowMemoryWatcher;
import consulo.disposer.Disposable;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.util.collection.*;
import consulo.util.collection.primitive.ints.*;
import consulo.util.io.*;
import consulo.util.lang.*;
import consulo.virtualFileSystem.*;
import consulo.virtualFileSystem.encoding.EncodingManager;
import consulo.virtualFileSystem.encoding.EncodingProjectManager;
import consulo.virtualFileSystem.encoding.Utf8BomOptionProvider;
import consulo.virtualFileSystem.event.*;
import consulo.virtualFileSystem.internal.BaseArchiveFileSystem;
import consulo.virtualFileSystem.impl.internal.entry.*;
import consulo.virtualFileSystem.internal.*;
import consulo.virtualFileSystem.impl.internal.util.FileImplUtil;
import consulo.virtualFileSystem.impl.internal.zip.ZipHandler;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Singleton;
import org.jetbrains.annotations.TestOnly;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Queue;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * @author max
 */
@Singleton
@ServiceImpl
public final class PersistentFSImpl extends PersistentFS implements Disposable {
    private static final Logger LOG = Logger.getInstance(PersistentFS.class);

    private final Map<String, VirtualFileSystemEntry> myRoots =
        Maps.newConcurrentHashMap(10, 0.4f, Runtime.getRuntime().availableProcessors(), FileUtil.PATH_HASHING_STRATEGY);

    // FS roots must be in this map too. findFileById() relies on this.
    private final ConcurrentIntObjectMap<VirtualFileSystemEntry> myIdToDirCache = IntMaps.newConcurrentIntObjectSoftValueHashMap();
    private final Object myInputLock = new Object();

    private final AtomicBoolean myShutDown = new AtomicBoolean(false);
    private final AtomicInteger myStructureModificationCount = new AtomicInteger();
    private BulkFileListener myPublisher;
    private BulkFileListenerBackgroundable myPublisherBackgroundable;
    private final VfsData myVfsData = new VfsData();

    public PersistentFSImpl() {
        ShutDownTracker.getInstance().registerShutdownTask(this::performShutdown);
        LowMemoryWatcher.register(this::clearIdCache, this);

        AsyncEventSupport.startListening();

        //Activity activity = StartUpMeasurer.startActivity("connect FSRecords");
        FSRecords.connect();
        //activity.end();
    }

    private BulkFileListener getPublisher() {
        BulkFileListener publisher = myPublisher;
        if (publisher == null) {
            // cannot be in constructor, to ensure that lazy listeners will be not created too early
            publisher = Application.get().getMessageBus().syncPublisher(BulkFileListener.class);
            myPublisher = publisher;
        }
        return publisher;
    }

    private BulkFileListenerBackgroundable getPublisherBackgroundable() {
        BulkFileListenerBackgroundable publisher = myPublisherBackgroundable;
        if (publisher == null) {
            publisher = Application.get().getMessageBus().syncPublisher(BulkFileListenerBackgroundable.class);
            myPublisherBackgroundable = publisher;
        }
        return publisher;
    }

    private void fireBeforeEvents(List<? extends VFileEvent> events) {
        getPublisherBackgroundable().before(events);
        VfsThreadingUtil.runActionOnEdtRegardlessOfCurrentThread(() -> getPublisher().before(events));
    }

    private void fireAfterEvents(List<? extends VFileEvent> events) {
        VfsThreadingUtil.runActionOnEdtRegardlessOfCurrentThread(() -> getPublisher().after(events));
        getPublisherBackgroundable().after(events);
    }

    @Override
    public void dispose() {
        performShutdown();
    }

    private void performShutdown() {
        if (myShutDown.compareAndSet(false, true)) {
            LOG.info("VFS dispose started");
            FSRecords.dispose();
            LOG.info("VFS dispose completed");
        }
    }

    @Override
    public boolean areChildrenLoaded(VirtualFile dir) {
        return areChildrenLoaded(getFileId(dir));
    }

    @Override
    public long getCreationTimestamp() {
        return FSRecords.getCreationTimestamp();
    }

    public VirtualFileSystemEntry getOrCacheDir(int id, VirtualDirectoryImpl newDir) {
        VirtualFileSystemEntry dir = myIdToDirCache.get(id);
        if (dir != null) {
            return dir;
        }
        return myIdToDirCache.cacheOrGet(id, newDir);
    }

    public VirtualFileSystemEntry getCachedDir(int id) {
        return myIdToDirCache.get(id);
    }

    private static NewVirtualFileSystem getDelegate(VirtualFile file) {
        return (NewVirtualFileSystem) file.getFileSystem();
    }

    @Override
    public boolean wereChildrenAccessed(VirtualFile dir) {
        return FSRecords.wereChildrenAccessed(getFileId(dir));
    }

    @Override
    public String[] list(VirtualFile file) {
        NameId[] nameIds = listAll(file);
        return ContainerUtil.map2Array(nameIds, String.class, id -> id.name.toString());
    }

    @Override
    public String[] listPersisted(VirtualFile parent) {
        return listPersisted(FSRecords.list(getFileId(parent)));
    }

    private static String[] listPersisted(int[] childrenIds) {
        String[] names = ArrayUtil.newStringArray(childrenIds.length);
        for (int i = 0; i < childrenIds.length; i++) {
            names[i] = FSRecords.getName(childrenIds[i]);
        }
        return names;
    }

    private static NameId[] persistAllChildren(VirtualFile file, int id, NameId[] current) {
        NewVirtualFileSystem fs = getDelegate(file);

        String[] delegateNames = VirtualFileUtil.filterNames(fs.list(file));
        if (delegateNames.length == 0 && current.length > 0) {
            return current;
        }

        Set<String> toAdd = Sets.newHashSet(List.of(delegateNames), FileUtil.PATH_HASHING_STRATEGY);
        for (NameId nameId : current) {
            toAdd.remove(nameId.name.toString());
        }

        IntList childrenIds = IntLists.newArrayList(current.length + toAdd.size());
        List<NameId> nameIds = new ArrayList<>(current.length + toAdd.size());
        for (NameId nameId : current) {
            childrenIds.add(nameId.id);
            nameIds.add(nameId);
        }
        for (String newName : toAdd) {
            Pair<FileAttributes, String> childData = getChildData(fs, file, newName, null, null);
            if (childData != null) {
                int childId = makeChildRecord(id, newName, childData, fs);
                childrenIds.add(childId);
                nameIds.add(new NameId(childId, FileNameCache.storeName(newName), newName));
            }
        }

        // some clients (e.g. RefreshWorker) expect subsequent list() calls to return equal arrays
        nameIds.sort(Comparator.comparingInt(o -> o.id));
        FSRecords.updateList(id, childrenIds.toArray());
        setChildrenCached(id);

        return nameIds.toArray(NameId.EMPTY_ARRAY);
    }

    private static void setChildrenCached(int id) {
        int flags = FSRecords.getFlags(id);
        FSRecords.setFlags(id, flags | CHILDREN_CACHED_FLAG, true);
    }

    @Override
    public NameId[] listAll(VirtualFile file) {
        int id = getFileId(file);

        NameId[] nameIds = FSRecords.listAll(id);
        if (!areChildrenLoaded(id)) {
            nameIds = persistAllChildren(file, id, nameIds);
        }

        return nameIds;
    }

    private static boolean areChildrenLoaded(int parentId) {
        return BitUtil.isSet(FSRecords.getFlags(parentId), CHILDREN_CACHED_FLAG);
    }

    @Override
    public @Nullable DataInputStream readAttribute(VirtualFile file, FileAttribute att) {
        return FSRecords.readAttributeWithLock(getFileId(file), att);
    }

    @Override
    public DataOutputStream writeAttribute(VirtualFile file, FileAttribute att) {
        return FSRecords.writeAttribute(getFileId(file), att);
    }

    private static @Nullable DataInputStream readContent(VirtualFile file) {
        return FSRecords.readContent(getFileId(file));
    }

    private static DataInputStream readContentById(int contentId) {
        return FSRecords.readContentById(contentId);
    }

    private static DataOutputStream writeContent(VirtualFile file, boolean readOnly) {
        return FSRecords.writeContent(getFileId(file), readOnly);
    }

    private static void writeContent(VirtualFile file, ByteArraySequence content, boolean readOnly) {
        FSRecords.writeContent(getFileId(file), content, readOnly);
    }

    @Override
    public int storeUnlinkedContent(byte[] bytes) {
        return FSRecords.storeUnlinkedContent(bytes);
    }

    @Override
    public int getModificationCount(VirtualFile file) {
        return FSRecords.getModCount(getFileId(file));
    }

    @Override
    public int getModificationCount() {
        return FSRecords.getLocalModCount();
    }

    @Override
    public int getStructureModificationCount() {
        return myStructureModificationCount.get();
    }

    public void incStructuralModificationCount() {
        myStructureModificationCount.incrementAndGet();
    }

    @Override
    public int getFilesystemModificationCount() {
        return FSRecords.getModCount();
    }

    private static boolean writeAttributesToRecord(
        int id,
        int parentId,
        CharSequence name,
        NewVirtualFileSystem fs,
        FileAttributes attributes,
        @Nullable String symlinkTarget
    ) {
        assert id > 0 : id;
        assert parentId >= 0 : parentId; // 0 means there's no parent
        if (name.length() != 0) {
            if (namesEqual(fs, name, FSRecords.getNameSequence(id))) {
                return false; // TODO: Handle root attributes change.
            }
        }
        else if (areChildrenLoaded(id)) {
            return false; // TODO: hack
        }

        FSRecords.writeAttributesToRecord(id, parentId, attributes, name.toString());
        if (attributes.isSymLink()) {
            FSRecords.storeSymlinkTarget(id, symlinkTarget);
        }

        return true;
    }

    @Override
    public int getFileAttributes(int id) {
        assert id > 0;
        //noinspection MagicConstant
        return FSRecords.getFlags(id);
    }

    @Override
    public boolean isDirectory(VirtualFile file) {
        return isDirectory(getFileAttributes(getFileId(file)));
    }

    private static boolean namesEqual(VirtualFileSystem fs, CharSequence n1, CharSequence n2) {
        return Comparing.equal(n1, n2, fs.isCaseSensitive());
    }

    @Override
    public boolean exists(VirtualFile fileOrDirectory) {
        return fileOrDirectory.exists();
    }

    @Override
    public long getTimeStamp(VirtualFile file) {
        return FSRecords.getTimestamp(getFileId(file));
    }

    @Override
    public void setTimeStamp(VirtualFile file, long modStamp) throws IOException {
        int id = getFileId(file);
        FSRecords.setTimestamp(id, modStamp);
        getDelegate(file).setTimeStamp(file, modStamp);
    }

    private static int getFileId(VirtualFile file) {
        return ((VirtualFileWithId) file).getId();
    }

    @Override
    public boolean isSymLink(VirtualFile file) {
        return isSymLink(getFileAttributes(getFileId(file)));
    }

    @Override
    public @Nullable String resolveSymLink(VirtualFile file) {
        return FSRecords.readSymlinkTarget(getFileId(file));
    }

    @Override
    public boolean isWritable(VirtualFile file) {
        return !BitUtil.isSet(getFileAttributes(getFileId(file)), IS_READ_ONLY);
    }

    @Override
    public boolean isHidden(VirtualFile file) {
        return BitUtil.isSet(getFileAttributes(getFileId(file)), IS_HIDDEN);
    }

    @Override
    public void checkSanity() {
        FSRecords.checkSanity();
    }

    @Override
    public void clearFileAccessorCache() {
        ZipHandler.clearFileAccessorCache();
    }

    @Override
    public boolean isFileSystemCaseSensitive(String path) throws FileNotFoundException {
        FileAttributes attributes = FileSystemUtil.getAttributes(path);
        if (attributes == null) {
            throw new FileNotFoundException(path);
        }

        FileAttributes upper = FileSystemUtil.getAttributes(path.toUpperCase(Locale.ENGLISH));
        FileAttributes lower = FileSystemUtil.getAttributes(path.toLowerCase(Locale.ENGLISH));
        return !(attributes.equals(upper) && attributes.equals(lower));
    }

    @Override
    @RequiredWriteAction
    public void setWritable(VirtualFile file, boolean writableFlag) throws IOException {
        getDelegate(file).setWritable(file, writableFlag);
        boolean oldWritable = isWritable(file);
        if (oldWritable != writableFlag) {
            processEvent(new VFilePropertyChangeEvent(this, file, VirtualFile.PROP_WRITABLE, oldWritable, writableFlag, false));
        }
    }

    @Override
    public int getId(VirtualFile parent, String childName, NewVirtualFileSystem fs) {
        int parentId = getFileId(parent);
        int[] children = FSRecords.list(parentId);

        int childId = findExistingId(childName, children, fs);
        if (childId > 0) {
            return childId;
        }

        Pair<FileAttributes, String> childData = getChildData(fs, parent, childName, null, null);
        if (childData != null) {
            String oldChildName = childName;
            childName = fs.getCanonicallyCasedName(new FakeVirtualFile(parent, oldChildName));
            if (StringUtil.isEmptyOrSpaces(childName)) {
                return 0;
            }

            if (!childName.equals(oldChildName)) {
                childId = findExistingId(childName, children, fs);
                if (childId > 0) {
                    return childId;
                }
            }
            childId = makeChildRecord(parentId, childName, childData, fs);
            FSRecords.updateList(parentId, ArrayUtil.append(children, childId));

            return childId;
        }

        return 0;
    }

    private static int findExistingId(String childName, int[] childIds, NewVirtualFileSystem fs) {
        if (childIds.length > 0) {
            // fast path, check that some child has same nameId as given name,
            // this avoid O(N) on retrieving names for processing non-cached children
            int nameId = FSRecords.getNameId(childName);
            for (int childId : childIds) {
                if (nameId == FSRecords.getNameId(childId)) {
                    return childId;
                }
            }
            // for case sensitive system the above check is exhaustive in consistent state of vfs
        }

        for (int childId : childIds) {
            if (namesEqual(fs, childName, FSRecords.getNameSequence(childId))) {
                return childId;
            }
        }
        return 0;
    }

    @Override
    public long getLength(VirtualFile file) {
        long length = getLengthIfUpToDate(file);
        return length == -1 ? reloadLengthFromDelegate(file, getDelegate(file)) : length;
    }

    @Override
    public long getLastRecordedLength(VirtualFile file) {
        int id = getFileId(file);
        return FSRecords.getLength(id);
    }

    @Override
    @RequiredWriteAction
    public VirtualFile copyFile(Object requestor, VirtualFile file, VirtualFile parent, String name) throws IOException {
        getDelegate(file).copyFile(requestor, file, parent, name);
        processEvent(new VFileCopyEvent(requestor, file, parent, name));

        VirtualFile child = parent.findChild(name);
        if (child == null) {
            throw new IOException("Cannot create child");
        }
        return child;
    }

    @Override
    @RequiredWriteAction
    public VirtualFile createChildDirectory(Object requestor, VirtualFile parent, String dir) throws IOException {
        getDelegate(parent).createChildDirectory(requestor, parent, dir);
        processEvent(new VFileCreateEvent(requestor, parent, dir, true, null, null, false, ChildInfo.EMPTY_ARRAY));

        VirtualFile child = parent.findChild(dir);
        if (child == null) {
            throw new IOException("Cannot create child directory '" + dir + "' at " + parent.getPath());
        }
        return child;
    }

    @Override
    @RequiredWriteAction
    public VirtualFile createChildFile(Object requestor, VirtualFile parent, String file) throws IOException {
        getDelegate(parent).createChildFile(requestor, parent, file);
        processEvent(new VFileCreateEvent(requestor, parent, file, false, null, null, false, null));

        VirtualFile child = parent.findChild(file);
        if (child == null) {
            throw new IOException("Cannot create child file '" + file + "' at " + parent.getPath());
        }

        if (child.getCharset().equals(StandardCharsets.UTF_8) && isUtf8BomRequired(child)) {
            child.setBOM(CharsetToolkit.UTF8_BOM);
        }
        return child;
    }

    private static boolean isUtf8BomRequired(VirtualFile file) {
        for (Utf8BomOptionProvider encodingProvider : Utf8BomOptionProvider.EP_NAME.getExtensionList()) {
            if (encodingProvider.shouldAddBOMForNewUtf8File(file)) {
                return true;
            }
        }
        Project project = ProjectLocator.getInstance().guessProjectForFile(file);
        EncodingManager encodingManager = project == null ? EncodingManager.getInstance() : EncodingProjectManager.getInstance(project);
        return encodingManager.shouldAddBOMForNewUtf8File();
    }

    @Override
    @RequiredWriteAction
    public void deleteFile(Object requestor, VirtualFile file) throws IOException {
        NewVirtualFileSystem delegate = getDelegate(file);
        delegate.deleteFile(requestor, file);

        if (!delegate.exists(file)) {
            processEvent(new VFileDeleteEvent(requestor, file, false));
        }
    }

    @Override
    @RequiredWriteAction
    public void renameFile(Object requestor, VirtualFile file, String newName) throws IOException {
        getDelegate(file).renameFile(requestor, file, newName);
        String oldName = file.getName();
        if (!newName.equals(oldName)) {
            processEvent(new VFilePropertyChangeEvent(requestor, file, VirtualFile.PROP_NAME, oldName, newName, false));
        }
    }

    @Override
    public byte[] contentsToByteArray(VirtualFile file) throws IOException {
        return contentsToByteArray(file, true);
    }

    @Override
    public byte[] contentsToByteArray(VirtualFile file, boolean cacheContent) throws IOException {
        InputStream contentStream = null;
        boolean reloadFromDelegate;
        boolean outdated;
        int fileId;
        long length;

        synchronized (myInputLock) {
            fileId = getFileId(file);
            length = getLengthIfUpToDate(file);
            outdated = length == -1;
            reloadFromDelegate = outdated || (contentStream = readContent(file)) == null;
        }

        if (reloadFromDelegate) {
            NewVirtualFileSystem delegate = getDelegate(file);

            byte[] content;
            int modCountBeforeLoad;
            if (outdated) {
                // in this case, file can have out-of-date length. so, update it first (it's needed for correct contentsToByteArray() work)
                // see IDEA-90813 for possible bugs
                FSRecords.setLength(fileId, delegate.getLength(file));
                modCountBeforeLoad = FSRecords.getModCount(fileId);
                content = delegate.contentsToByteArray(file);
            }
            else {
                modCountBeforeLoad = FSRecords.getModCount(fileId);
                content = delegate.contentsToByteArray(file);
            }

            Application application = Application.get();
            // we should cache every local files content
            // because the local history feature is currently depends on this cache,
            // perforce offline mode as well
            boolean cacheable = (!delegate.isReadOnly()
                // do not cache archive content unless asked
                || cacheContent && !application.isInternal() && !application.isUnitTestMode())
                && content.length <= RawFileLoader.getInstance().getFileLengthToCacheThreshold();

            synchronized (myInputLock) {
                // the file is read outside of the lock: a refresh applying a change of the file meanwhile changes its record,
                // and the content read may be the old one - then it neither gets cached nor clears MUST_RELOAD_CONTENT,
                // so the next reader reads the file again
                if (FSRecords.getModCount(fileId) == modCountBeforeLoad) {
                    if (!outdated) {
                        // a bit of optimization
                        FSRecords.setLength(fileId, content.length);
                    }
                    if (cacheable) {
                        writeContent(file, new ByteArraySequence(content), delegate.isReadOnly());
                        setFlag(file, MUST_RELOAD_CONTENT, false);
                    }
                }
            }

            return content;
        }
        byte[] cached;
        try {
            assert length >= 0 : file;
            cached = contentStream.readAllBytes();
        }
        catch (IOException e) {
            FSRecords.handleError(e);
            return ArrayUtil.EMPTY_BYTE_ARRAY;
        }
        if (cached.length == length) {
            return cached;
        }

        // the content was cached before a change of the file which missed the cache: padding or cutting it to the recorded
        // length would hand out content which is not on disk - drop it and read the file again
        LOG.warn("Cached content of " + file.getPath() + " has " + cached.length + " bytes, recorded length is " + length + " - reloading");
        synchronized (myInputLock) {
            setFlag(file, MUST_RELOAD_CONTENT, true);
        }
        return contentsToByteArray(file, cacheContent);
    }

    @Override
    public byte[] contentsToByteArray(int contentId) throws IOException {
        DataInputStream stream = readContentById(contentId);
        return FileImplUtil.loadBytes(stream);
    }

    @Override
    public InputStream getInputStream(VirtualFile file) throws IOException {
        synchronized (myInputLock) {
            InputStream contentStream;
            if (getLengthIfUpToDate(file) == -1 || RawFileLoader.getInstance().isTooLarge(file.getLength())
                || (contentStream = readContent(file)) == null) {
                NewVirtualFileSystem delegate = getDelegate(file);
                long len = reloadLengthFromDelegate(file, delegate);
                InputStream nativeStream = delegate.getInputStream(file);

                if (len > RawFileLoader.getInstance().getFileLengthToCacheThreshold()) {
                    return nativeStream;
                }
                return createReplicator(file, nativeStream, len, delegate.isReadOnly());
            }
            return contentStream;
        }
    }

    private static long reloadLengthFromDelegate(VirtualFile file, NewVirtualFileSystem delegate) {
        long len = delegate.getLength(file);
        FSRecords.setLength(getFileId(file), len);
        return len;
    }

    private InputStream createReplicator(VirtualFile file, InputStream nativeStream, long fileLength, boolean readOnly) {
        if (nativeStream instanceof BufferExposingByteArrayInputStream byteStream) {
            // optimization
            byte[] bytes = byteStream.getInternalBuffer();
            storeContentToStorage(fileLength, file, readOnly, bytes, bytes.length);
            return nativeStream;
        }
        BufferExposingByteArrayOutputStream cache = new BufferExposingByteArrayOutputStream((int) fileLength);
        return new ReplicatorInputStream(nativeStream, cache) {
            @Override
            public void close() throws IOException {
                super.close();
                storeContentToStorage(fileLength, file, readOnly, cache.getInternalBuffer(), cache.size());
            }
        };
    }

    private void storeContentToStorage(long fileLength, VirtualFile file, boolean readOnly, byte[] bytes, int bytesLength) {
        synchronized (myInputLock) {
            if (bytesLength == fileLength) {
                writeContent(file, new ByteArraySequence(bytes, 0, bytesLength), readOnly);
                setFlag(file, MUST_RELOAD_CONTENT, false);
            }
            else {
                setFlag(file, MUST_RELOAD_CONTENT, true);
            }
        }
    }

    // returns last recorded length or -1 if must reload from delegate
    private static long getLengthIfUpToDate(VirtualFile file) {
        int fileId = getFileId(file);
        return BitUtil.isSet(FSRecords.getFlags(fileId), MUST_RELOAD_CONTENT) ? -1 : FSRecords.getLength(fileId);
    }

    @Override
    public OutputStream getOutputStream(VirtualFile file, Object requestor, long modStamp, long timeStamp) {
        return new ByteArrayOutputStream() {
            private boolean closed; // protection against user calling .close() twice

            @Override
            @RequiredWriteAction
            public void close() throws IOException {
                if (closed) {
                    return;
                }
                super.close();

                Application.get().assertWriteAccessAllowed();

                NewVirtualFileSystem delegate = getDelegate(file);
                if (delegate instanceof UnavailabilityAwareFileSystem unavailabilityAware) {
                    // nothing is written while the environment of the file is not connected - neither the cached content nor
                    // the stamp may claim a write which did not happen, or the next refresh would reload the old content
                    unavailabilityAware.getAttributesOrThrowIfUnavailable(file);
                }

                VFileContentChangeEvent event = new VFileContentChangeEvent(requestor, file, file.getModificationStamp(), modStamp, false);
                List<VFileContentChangeEvent> events = Collections.singletonList(event);
                fireBeforeEvents(events);

                // FSRecords.ContentOutputStream already buffered, no need to wrap in BufferedStream
                try (OutputStream persistenceStream = writeContent(file, delegate.isReadOnly())) {
                    persistenceStream.write(buf, 0, count);
                }
                finally {
                    try (OutputStream ioFileStream = delegate.getOutputStream(file, requestor, modStamp, timeStamp)) {
                        ioFileStream.write(buf, 0, count);
                    }
                    finally {
                        closed = true;

                        FileAttributes attributes = delegate.getAttributes(file);
                        executeTouch(
                            file,
                            false,
                            event.getModificationStamp(),
                            attributes != null ? attributes.length : DEFAULT_LENGTH,
                            // due to fs rounding timestamp of written file can be significantly different from current time
                            attributes != null ? attributes.lastModified : DEFAULT_TIMESTAMP
                        );
                        fireAfterEvents(events);
                    }
                }
            }
        };
    }

    @Override
    public int acquireContent(VirtualFile file) {
        return FSRecords.acquireFileContent(getFileId(file));
    }

    @Override
    public void releaseContent(int contentId) {
        FSRecords.releaseContent(contentId);
    }

    @Override
    public int getCurrentContentId(VirtualFile file) {
        return FSRecords.getContentId(getFileId(file));
    }

    @Override
    @RequiredWriteAction
    public void moveFile(Object requestor, VirtualFile file, VirtualFile newParent) throws IOException {
        getDelegate(file).moveFile(requestor, file, newParent);
        processEvent(new VFileMoveEvent(requestor, file, newParent));
    }

    @RequiredWriteAction
    private void processEvent(VFileEvent event) {
        Application.get().assertWriteAccessAllowed();
        // optimisation: skip all groupings
        if (event.isValid()) {
            List<VFileEvent> events = Collections.singletonList(event);
            fireBeforeEvents(events);

            applyEvent(event);

            fireAfterEvents(events);
        }
    }

    // Tries to find a group of non-conflicting events in range [startIndex..inEvents.size()).
    // Two events are conflicting if the originating file of one event is an ancestor (non-strict) of the file from the other.
    // E.g. "change(a/b/c/x.txt)" and "delete(a/b/c)" are conflicting
    // because "a/b/c/x.txt" is under the "a/b/c" directory from the other event.
    //
    // returns index after the last grouped event.
    private static int groupByPath(
        List<? extends VFileEvent> events,
        int startIndex,
        MostlySingularMultiMap<String, VFileEvent> filesInvolved,
        Set<? super String> middleDirsInvolved,
        Set<? super String> deletedPaths,
        Set<? super String> createdPaths,
        Set<? super VFileEvent> eventsToRemove
    ) {
        // store all paths from all events (including all parents)
        // check the each new event's path against this set and if it's there, this event is conflicting

        int i;
        for (i = startIndex; i < events.size(); i++) {
            VFileEvent event = events.get(i);
            String path = event.getPath();
            if (event instanceof VFileDeleteEvent && removeNestedDelete(path, deletedPaths)) {
                eventsToRemove.add(event);
                continue;
            }
            if (event instanceof VFileCreateEvent && !createdPaths.add(path)) {
                eventsToRemove.add(event);
                continue;
            }

            if (checkIfConflictingPaths(event, path, filesInvolved, middleDirsInvolved)) {
                break;
            }
            // some synthetic events really are composite events, e.g. VFileMoveEvent = VFileDeleteEvent+VFileCreateEvent,
            // so both paths should be checked for conflicts
            String path2 = getAlternativePath(event);
            if (path2 != null && !FileUtil.PATH_HASHING_STRATEGY.equals(path2, path) && checkIfConflictingPaths(
                event,
                path2,
                filesInvolved,
                middleDirsInvolved
            )) {
                break;
            }
        }

        return i;
    }

    private static @Nullable String getAlternativePath(VFileEvent event) {
        String path2 = null;
        if (event instanceof VFilePropertyChangeEvent pce
            && pce.getPropertyName().equals(VirtualFile.PROP_NAME)) {
            VirtualFile parent = pce.getFile().getParent();
            String newName = (String) pce.getNewValue();
            path2 = parent == null ? newName : parent.getPath() + "/" + newName;
        }
        else if (event instanceof VFileCopyEvent ce) {
            path2 = ce.getFile().getPath();
        }
        else if (event instanceof VFileMoveEvent vme) {
            String newName = vme.getFile().getName();
            path2 = vme.getNewParent().getPath() + "/" + newName;
        }
        return path2;
    }

    private static boolean removeNestedDelete(String path, Set<? super String> deletedPaths) {
        if (!deletedPaths.add(path)) {
            return true;
        }
        int li = path.length();
        while (true) {
            int liPrev = path.lastIndexOf('/', li - 1);
            if (liPrev == -1) {
                break;
            }
            path = path.substring(0, liPrev);
            li = liPrev;
            if (deletedPaths.contains(path)) {
                return true;
            }
        }

        return false;
    }

    private static boolean checkIfConflictingPaths(
        VFileEvent event,
        String path,
        MostlySingularMultiMap<String, VFileEvent> files,
        Set<? super String> middleDirs
    ) {
        Iterable<VFileEvent> stored = files.get(path);
        if (!canReconcileEvents(event, stored)) {
            // conflicting event found for (non-strict) descendant, stop
            return true;
        }
        if (middleDirs.contains(path)) {
            // conflicting event found for (non-strict) descendant, stop
            return true;
        }
        files.add(path, event);
        int li = path.length();
        while (true) {
            int liPrev = path.lastIndexOf('/', li - 1);
            if (liPrev == -1) {
                break;
            }
            String parentDir = path.substring(0, liPrev);
            if (files.containsKey(parentDir)) {
                // conflicting event found for ancestor, stop
                return true;
            }
            if (!middleDirs.add(parentDir)) {
                break;  // all parents up already stored, stop
            }
            li = liPrev;
        }

        return false;
    }

    // true if {@code event} and events in {@code stored} can be applied in one batch.
    // E.g. "content change" and {"writable property change", "content change"}
    private static boolean canReconcileEvents(VFileEvent event, Iterable<? extends VFileEvent> stored) {
        return ContainerUtil.and(stored, e -> canReconcile(event, e));
    }

    private static boolean canReconcile(VFileEvent event1, VFileEvent event2) {
        return isContentChangeLikeHarmlessEvent(event1) && isContentChangeLikeHarmlessEvent(event2);
    }

    private static boolean isContentChangeLikeHarmlessEvent(VFileEvent event1) {
        return event1 instanceof VFileContentChangeEvent
            || event1 instanceof VFilePropertyChangeEvent pce
            && (pce.getPropertyName().equals(VirtualFile.PROP_WRITABLE) || pce.getPropertyName().equals(VirtualFile.PROP_ENCODING)
        );
    }

    // finds a group of non-conflicting events, validate them.
    // "outApplyEvents" will contain handlers for applying the grouped events
    // "outValidatedEvents" will contain events for which VFileEvent.isValid() is true
    // return index after the last processed event
    private int groupAndValidate(
        List<? extends VFileEvent> events,
        int startIndex,
        List<? super Runnable> outApplyEvents,
        List<? super VFileEvent> outValidatedEvents,
        MostlySingularMultiMap<String, VFileEvent> filesInvolved,
        Set<? super String> middleDirsInvolved
    ) {
        Set<VFileEvent> toIgnore = Sets.newHashSet(HashingStrategy.identity()); // VFileEvents override equals()
        int endIndex = groupByPath(
            events,
            startIndex,
            filesInvolved,
            middleDirsInvolved,
            Sets.newHashSet(FileUtil.PATH_HASHING_STRATEGY),
            Sets.newHashSet(FileUtil.PATH_HASHING_STRATEGY),
            toIgnore
        );
        assert endIndex > startIndex : events.get(startIndex) + "; files: " + filesInvolved + "; middleDirs: " + middleDirsInvolved;
        // since all events in the group events[startIndex..endIndex) are mutually non-conflicting,
        // we can re-arrange creations/deletions together
        groupCreations(events, startIndex, endIndex, outValidatedEvents, outApplyEvents, toIgnore);
        groupDeletions(events, startIndex, endIndex, outValidatedEvents, outApplyEvents, toIgnore);
        groupOthers(events, startIndex, endIndex, outValidatedEvents, outApplyEvents);

        return endIndex;
    }

    // find all VFileCreateEvent events in [start..end)
    // group them by parent directory, validate in bulk for each directory, and return "applyCreations()" runnable
    private void groupCreations(
        List<? extends VFileEvent> events,
        int start,
        int end,
        List<? super VFileEvent> outValidated,
        List<? super Runnable> outApplyEvents,
        Set<? extends VFileEvent> toIgnore
    ) {
        MultiMap<VirtualDirectoryImpl, VFileCreateEvent> grouped = null;

        for (int i = start; i < end; i++) {
            VFileEvent e = events.get(i);
            if (!(e instanceof VFileCreateEvent) || toIgnore.contains(e)) {
                continue;
            }
            VFileCreateEvent event = (VFileCreateEvent) e;
            VirtualDirectoryImpl parent = (VirtualDirectoryImpl) event.getParent();
            if (grouped == null) {
                grouped = new MultiMap<>(new HashMap<>(end - start));
            }
            grouped.putValue(parent, event);
        }
        if (grouped != null) {
            // since the VCreateEvent.isValid() is extremely expensive, combine all creation events for the directory together
            // and use VirtualDirectoryImpl.validateChildrenToCreate() optimised for bulk validation
            boolean hasValidEvents = false;
            for (Map.Entry<VirtualDirectoryImpl, Collection<VFileCreateEvent>> entry : grouped.entrySet()) {
                VirtualDirectoryImpl directory = entry.getKey();
                List<VFileCreateEvent> createEvents = (List<VFileCreateEvent>) entry.getValue();
                directory.validateChildrenToCreate(createEvents);
                hasValidEvents |= !createEvents.isEmpty();
                outValidated.addAll(createEvents);
            }

            if (hasValidEvents) {
                MultiMap<VirtualDirectoryImpl, VFileCreateEvent> finalGrouped = grouped;
                outApplyEvents.add((Runnable) () -> {
                    applyCreations(finalGrouped);
                    incStructuralModificationCount();
                });
            }
        }
    }

    // find all VFileDeleteEvent events in [start..end)
    // group them by parent directory (can be null), filter out files which parent dir is to be deleted too,
    // and return "applyDeletions()" runnable
    private void groupDeletions(
        List<? extends VFileEvent> events,
        int start,
        int end,
        List<? super VFileEvent> outValidated,
        List<? super Runnable> outApplyEvents,
        Set<? extends VFileEvent> toIgnore
    ) {
        MultiMap<VirtualDirectoryImpl, VFileDeleteEvent> grouped = null;
        boolean hasValidEvents = false;
        for (int i = start; i < end; i++) {
            VFileEvent event = events.get(i);
            if (!(event instanceof VFileDeleteEvent) || toIgnore.contains(event) || !event.isValid()) {
                continue;
            }
            VFileDeleteEvent de = (VFileDeleteEvent) event;
            @Nullable VirtualDirectoryImpl parent = (VirtualDirectoryImpl) de.getFile().getParent();
            if (grouped == null) {
                grouped = new MultiMap<>(new HashMap<>(end - start));
            }
            grouped.putValue(parent, de);
            outValidated.add(event);
            hasValidEvents = true;
        }

        if (hasValidEvents) {
            MultiMap<VirtualDirectoryImpl, VFileDeleteEvent> finalGrouped = grouped;
            outApplyEvents.add((Runnable) () -> {
                clearIdCache();
                applyDeletions(finalGrouped);
                incStructuralModificationCount();
            });
        }
    }

    // find events other than VFileCreateEvent or VFileDeleteEvent in [start..end)
    // validate and return "applyEvent()" runnable for each event because it's assumed there won't be too many of them
    private void groupOthers(
        List<? extends VFileEvent> events,
        int start,
        int end,
        List<? super VFileEvent> outValidated,
        List<? super Runnable> outApplyEvents
    ) {
        for (int i = start; i < end; i++) {
            VFileEvent event = events.get(i);
            if (event instanceof VFileCreateEvent || event instanceof VFileDeleteEvent || !event.isValid()) {
                continue;
            }
            outValidated.add(event);
            outApplyEvents.add((Runnable) () -> applyEvent(event));
        }
    }

    private static final int INNER_ARRAYS_THRESHOLD = 1024; // max initial size, to avoid OOM on million-events processing

    @Override
    @RequiredWriteAction
    public void processEvents(List<? extends VFileEvent> events) {
        Application.get().assertWriteAccessAllowed();

        int startIndex = 0;
        int cappedInitialSize = Math.min(events.size(), INNER_ARRAYS_THRESHOLD);
        List<Runnable> applyEvents = new ArrayList<>(cappedInitialSize);
        MostlySingularMultiMap<String, VFileEvent> files = new MostlySingularMultiMap<>() {
            
            @Override
            protected Map<String, Object> createMap() {
                return Maps.newHashMap(cappedInitialSize, FileUtil.PATH_HASHING_STRATEGY);
            }
        };
        Set<String> middleDirs = Sets.newHashSet(cappedInitialSize, FileUtil.PATH_HASHING_STRATEGY);
        List<VFileEvent> validated = new ArrayList<>(cappedInitialSize);
        while (startIndex != events.size()) {
            applyEvents.clear();
            files.clear();
            middleDirs.clear();
            validated.clear();
            startIndex = groupAndValidate(events, startIndex, applyEvents, validated, files, middleDirs);

            if (!validated.isEmpty()) {
                // do defensive copy to cope with ill-written listeners that save passed list for later processing
                List<VFileEvent> toSend = List.of(validated.toArray(new VFileEvent[0]));
                fireBeforeEvents(toSend);

                applyEvents.forEach(Runnable::run);

                fireAfterEvents(toSend);
            }
        }
    }

    // remove children from specified directories using VirtualDirectoryImpl.removeChildren() optimised for bulk removals
    private void applyDeletions(MultiMap<VirtualDirectoryImpl, VFileDeleteEvent> deletions) {
        for (Map.Entry<VirtualDirectoryImpl, Collection<VFileDeleteEvent>> entry : deletions.entrySet()) {
            VirtualDirectoryImpl parent = entry.getKey();
            Collection<VFileDeleteEvent> deleteEvents = entry.getValue();
            // no valid containing directory, apply events the old way - one by one
            if (parent == null || !parent.isValid()) {
                deleteEvents.forEach(this::applyEvent);
                return;
            }

            int parentId = getFileId(parent);
            int[] oldIds = FSRecords.list(parentId);
            IntSet parentChildrenIds = IntSets.newHashSet(oldIds);

            List<CharSequence> childrenNamesDeleted = new ArrayList<>(deleteEvents.size());
            IntSet childrenIdsDeleted = IntSets.newHashSet(deleteEvents.size());

            for (VFileDeleteEvent event : deleteEvents) {
                VirtualFile file = event.getFile();
                int id = getFileId(file);
                childrenNamesDeleted.add(file.getNameSequence());
                childrenIdsDeleted.add(id);
                FSRecords.deleteRecordRecursively(id);
                invalidateSubtree(file);
                parentChildrenIds.remove(id);
            }
            FSRecords.updateList(parentId, parentChildrenIds.toArray());
            parent.removeChildren(childrenIdsDeleted, childrenNamesDeleted);
        }
    }

    // add children to specified directories using VirtualDirectoryImpl.createAndAddChildren() optimised for bulk additions
    private void applyCreations(MultiMap<VirtualDirectoryImpl, VFileCreateEvent> creations) {
        for (Map.Entry<VirtualDirectoryImpl, Collection<VFileCreateEvent>> entry : creations.entrySet()) {
            VirtualDirectoryImpl parent = entry.getKey();
            Collection<VFileCreateEvent> createEvents = entry.getValue();
            applyCreateEventsInDirectory(parent, createEvents);
        }
    }

    private void applyCreateEventsInDirectory(VirtualDirectoryImpl parent, Collection<? extends VFileCreateEvent> createEvents) {
        int parentId = getFileId(parent);
        NewVirtualFile vf = findFileById(parentId);
        if (!(vf instanceof VirtualDirectoryImpl)) {
            return;
        }
        // retain in myIdToDirCache at least for the duration of this block in order to subsequent findFileById() won't crash
        parent = (VirtualDirectoryImpl) vf;
        NewVirtualFileSystem delegate = getDelegate(parent);
        IntSet parentChildrenIds = IntSets.newHashSet(createEvents.size());

        List<ChildInfo> childrenAdded = getOrCreateChildInfos(
            parent,
            createEvents,
            VFileCreateEvent::getChildName,
            parentChildrenIds,
            delegate,
            (createEvent, childId) -> {
                createEvent.resetCache();
                String name = createEvent.getChildName();
                Pair<FileAttributes, String> childData =
                    getChildData(delegate, createEvent.getParent(), name, createEvent.getAttributes(), createEvent.getSymlinkTarget());
                if (childData == null) {
                    return null;
                }
                childId = makeChildRecord(parentId, name, childData, delegate);
                return new ChildInfoImpl(childId, name, childData.first, createEvent.getChildren(), createEvent.getSymlinkTarget(), createEvent.isAllChildren());
            }
        );
        FSRecords.updateList(parentId, parentChildrenIds.toArray());
        parent.createAndAddChildren(childrenAdded, false, (__, ___) -> {
        });

        saveScannedChildrenRecursively(createEvents, delegate);
    }

    private static void saveScannedChildrenRecursively(Collection<? extends VFileCreateEvent> createEvents, NewVirtualFileSystem delegate) {
        for (VFileCreateEvent createEvent : createEvents) {
            ChildInfo[] children = createEvent.getChildren();
            if (children == null || !createEvent.isDirectory()) {
                continue;
            }
            // todo avoid expensive findFile
            VirtualFile createdDir = createEvent.getFile();
            if (createdDir instanceof VirtualDirectoryImpl virtualDirectory) {
                saveScannedChildrenRecursively(virtualDirectory, children, createEvent.isAllChildren(), delegate);
            }
        }
    }

    private static void saveScannedChildrenRecursively(VirtualDirectoryImpl createdDirectory,
                                                       ChildInfo[] children,
                                                       boolean allChildren,
                                                       NewVirtualFileSystem delegate) {
        record ScannedChildren(VirtualDirectoryImpl directory, ChildInfo[] children, boolean allChildren) {
        }
        Queue<ScannedChildren> queue = new ArrayDeque<>();
        queue.add(new ScannedChildren(createdDirectory, children, allChildren));
        while (!queue.isEmpty()) {
            ScannedChildren queued = queue.remove();
            VirtualDirectoryImpl directory = queued.directory();
            IntSet childIds = IntSets.newHashSet();
            List<ChildInfo> scannedChildren = Arrays.asList(queued.children());
            List<ChildInfo> added = getOrCreateChildInfos(
                directory,
                scannedChildren,
                ChildInfo::getName,
                childIds,
                delegate,
                (childInfo, childId) -> {
                    // passed children have no ChildInfo.id, have to create new ones
                    if (childId < 0) {
                        String childName = childInfo.getName().toString();
                        Pair<FileAttributes, String> childData = getChildData(
                            delegate,
                            directory,
                            childName,
                            childInfo.getFileAttributes(),
                            childInfo.getSymLinkTarget()
                        );
                        if (childData == null) {
                            return null;
                        }
                        childId = makeChildRecord(directory.getId(), childName, childData, delegate);
                    }
                    return new ChildInfoImpl(
                        childId,
                        childInfo.getNameId(),
                        childInfo.getFileAttributes(),
                        childInfo.getChildren(),
                        childInfo.getSymLinkTarget(),
                        childInfo.isAllChildren()
                    );
                }
            );

            FSRecords.updateList(directory.getId(), childIds.toArray());
            // set "all children cached" only when the scanned list is complete; partial lists must stay partial
            if (queued.allChildren()) {
                setChildrenCached(directory.getId());
            }
            directory.createAndAddChildren(added, queued.allChildren(), (childCreated, childInfo) -> {
                // enqueue recursive children
                if (childCreated instanceof VirtualDirectoryImpl childVDir && childInfo.getChildren() != null) {
                    queue.add(new ScannedChildren(childVDir, childInfo.getChildren(), childInfo.isAllChildren()));
                }
            });
        }
    }

    // create ChildInfos and fill parentChildrenIds from createEvents.
    // N.B. be aware that the child can already exist for particular VFileCreateEvent,
    // due to asynchronicity of "refresh created directory" process
    
    private static <T> List<ChildInfo> getOrCreateChildInfos(
        VirtualDirectoryImpl parent,
        Collection<? extends T> createEvents,
        Function<? super T, ? extends CharSequence> nameExtractor,
        IntSet parentChildrenIds,
        NewVirtualFileSystem delegate,
        BiFunction<? super T, ? super Integer, ? extends ChildInfo> convertor
    ) {
        int parentId = parent.getId();
        NameId[] oldNameIds = FSRecords.listAll(parentId);
        int[] oldIds = new int[oldNameIds.length];
        CharSequenceHashingStrategy strategy = delegate.isCaseSensitive()
            ? CharSequenceHashingStrategy.CASE_SENSITIVE : CharSequenceHashingStrategy.CASE_INSENSITIVE;
        Set<CharSequence> persistedNames = Sets.newHashSet(oldNameIds.length, strategy);
        for (int i = 0; i < oldNameIds.length; i++) {
            NameId nameId = oldNameIds[i];
            parentChildrenIds.add(nameId.id);
            persistedNames.add(nameId.name);
            oldIds[i] = nameId.id;
        }

        List<ChildInfo> childrenAdded = new ArrayList<>(createEvents.size());
        for (T createEvent : createEvents) {
            CharSequence name = nameExtractor.apply(createEvent);
            int childId = -1;
            if (persistedNames.contains(name)) {
                childId = findExistingId(name.toString(), oldIds, delegate);
            }
            ChildInfo childInfo = convertor.apply(createEvent, childId);
            if (childInfo == null) {
                continue;
            }
            childrenAdded.add(childInfo);
            parentChildrenIds.add(childInfo.getId());
        }
        return childrenAdded;
    }

    @Override
    public @Nullable VirtualFileSystemEntry findRoot(String path, NewVirtualFileSystem fs) {
        if (path.isEmpty()) {
            LOG.error("Invalid root, fs=" + fs);
            return null;
        }

        String optimisticUrl = VirtualFileManager.constructUrl(fs.getProtocol(), StringUtil.trimTrailing(path, '/'));
        VirtualFileSystemEntry root = myRoots.get(optimisticUrl);
        if (root != null) {
            return root;
        }
        String rootUrl = normalizeRootUrl(path, fs);

        root = rootUrl.equals(optimisticUrl) ? null : myRoots.get(rootUrl);
        if (root != null) {
            return root;
        }

        CharSequence rootName;
        String rootPath;
        if (fs instanceof BaseArchiveFileSystem afs) {
            VirtualFile localFile = afs.findLocalByRootPath(path);
            if (localFile == null) {
                return null;
            }
            rootName = localFile.getNameSequence();
            rootPath = afs.getRootPathByLocal(localFile); // make sure to not create FsRoot with ".." garbage in path
        }
        else {
            rootName = rootPath = path;
        }

        FileAttributes attributes = fs.getAttributes(new StubVirtualFile() {
            
            @Override
            public String getPath() {
                return rootPath;
            }

            @Override
            public @Nullable VirtualFile getParent() {
                return null;
            }
        });
        if (attributes == null || !attributes.isDirectory()) {
            return null;
        }

        // avoid creating zillion of roots which are not actual roots
        String parentPath = fs instanceof LocalFileSystem ? PathUtil.getParentPath(rootPath) : "";
        if (!parentPath.isEmpty()) {
            FileAttributes parentAttributes = fs.getAttributes(new StubVirtualFile() {
                @Override
                public String getPath() {
                    return parentPath;
                }

                @Override
                public @Nullable VirtualFile getParent() {
                    return null;
                }
            });
            if (parentAttributes != null) {
                throw new IllegalArgumentException(
                    "Must pass FS root path, but got: '" + path + "', which has a parent '" + parentPath + "')." +
                        " Use NewVirtualFileSystem.extractRootPath() for obtaining root path"
                );
            }
        }

        int rootId = FSRecords.findRootRecord(rootUrl);

        int rootNameId = FileNameCache.storeName(rootName.toString());
        boolean mark;
        VirtualFileSystemEntry newRoot;
        synchronized (myRoots) {
            root = myRoots.get(rootUrl);
            if (root != null) {
                return root;
            }

            try {
                newRoot = new FsRoot(rootId, rootNameId, myVfsData, fs, StringUtil.trimTrailing(rootPath, '/'));
            }
            catch (VfsData.FileAlreadyCreatedException e) {
                for (Map.Entry<String, VirtualFileSystemEntry> entry : myRoots.entrySet()) {
                    VirtualFileSystemEntry existingRoot = entry.getValue();
                    if (existingRoot.getId() == rootId) {
                        String message =
                            "Duplicate FS roots: " + rootUrl + " / " + entry.getKey() + " id=" + rootId + " valid=" + existingRoot.isValid();
                        throw new RuntimeException(message, e);
                    }
                }
                throw new RuntimeException(
                    "No root duplication," +
                        " rootName='" + rootName + "';" +
                        " rootNameId=" + rootNameId + ";" +
                        " rootId=" + rootId + ";" +
                        " path='" + path + "';" +
                        " fs=" + fs + ";" +
                        " rootUrl='" + rootUrl + "'",
                    e
                );
            }
            incStructuralModificationCount();
            mark = writeAttributesToRecord(rootId, 0, rootName, fs, attributes, null);

            myRoots.put(rootUrl, newRoot);
            myIdToDirCache.put(rootId, newRoot);
        }

        if (!mark && attributes.lastModified != FSRecords.getTimestamp(rootId)) {
            newRoot.markDirtyRecursively();
        }

        LOG.assertTrue(rootId == newRoot.getId(), "root=" + newRoot + " expected=" + rootId + " actual=" + newRoot.getId());

        return newRoot;
    }

    private static String normalizeRootUrl(String basePath, NewVirtualFileSystem fs) {
        // need to protect against relative path of the form "/x/../y"
        String normalized = VfsImplUtil.normalize(fs, FileUtil.toCanonicalPath(basePath));
        return VirtualFileManager.constructUrl(fs.getProtocol(), UriUtil.trimTrailingSlashes(normalized));
    }

    @Override
    public void clearIdCache() {
        // remove all except roots
        myIdToDirCache.entrySet().removeIf(e -> e.getValue().getParent() != null);
    }

    @Override
    public @Nullable NewVirtualFile findFileById(int id) {
        VirtualFileSystemEntry cached = myIdToDirCache.get(id);
        return cached != null ? cached : FSRecords.findFileById(id, myIdToDirCache);
    }

    @Override
    public NewVirtualFile findFileByIdIfCached(int id) {
        return myVfsData.hasLoadedFile(id) ? findFileById(id) : null;
    }

    @Override
    
    public VirtualFile[] getRoots() {
        Collection<VirtualFileSystemEntry> roots = myRoots.values();
        return VirtualFileUtil.toVirtualFileArray(roots); // ConcurrentHashMap.keySet().toArray(new T[0]) guaranteed to return array with no nulls
    }

    @Override
    public VirtualFile[] getRoots(NewVirtualFileSystem fs) {
        List<VirtualFile> roots = new ArrayList<>();

        for (NewVirtualFile root : myRoots.values()) {
            if (root.getFileSystem() == fs) {
                roots.add(root);
            }
        }

        return VirtualFileUtil.toVirtualFileArray(roots);
    }

    @Override
    public VirtualFile[] getLocalRoots() {
        List<VirtualFile> roots = new SmartList<>();

        for (NewVirtualFile root : myRoots.values()) {
            if (root.isInLocalFileSystem() && !(root.getFileSystem() instanceof TempFileSystem)) {
                roots.add(root);
            }
        }
        return VirtualFileUtil.toVirtualFileArray(roots);
    }

    private void applyEvent(VFileEvent event) {
        if (LOG.isDebugEnabled()) {
            LOG.debug("Applying " + event);
        }
        try {
            if (event instanceof VFileCreateEvent ce) {
                executeCreateChild(ce.getParent(), ce.getChildName(), ce.getAttributes(), ce.getSymlinkTarget(), ce.isEmptyDirectory());
            }
            else if (event instanceof VFileDeleteEvent de) {
                executeDelete(de.getFile());
            }
            else if (event instanceof VFileContentChangeEvent cce) {
                VirtualFile file = cce.getFile();
                long length = cce.getNewLength();
                long timestamp = cce.getNewTimestamp();

                if (!cce.isLengthAndTimestampDiffProvided()) {
                    NewVirtualFileSystem delegate = getDelegate(file);
                    FileAttributes attributes = delegate.getAttributes(file);
                    length = attributes != null ? attributes.length : DEFAULT_LENGTH;
                    timestamp = attributes != null ? attributes.lastModified : DEFAULT_TIMESTAMP;
                }

                // a write through the VFS updates the cached content itself and never comes here; an applied event reports
                // a change made past the cache (a refresh, or a store written via NIO), so the cached content is outdated
                executeTouch(file, true, cce.getModificationStamp(), length, timestamp);
            }
            else if (event instanceof VFileCopyEvent ce) {
                executeCreateChild(
                    ce.getNewParent(),
                    ce.getNewChildName(),
                    null,
                    null,
                    ce.getFile().getRequiredChildren().isEmpty()
                );
            }
            else if (event instanceof VFileMoveEvent me) {
                executeMove(me.getFile(), me.getNewParent());
            }
            else if (event instanceof VFilePropertyChangeEvent pce) {
                VirtualFile file = pce.getFile();
                Object newValue = pce.getNewValue();
                switch (pce.getPropertyName()) {
                    case VirtualFile.PROP_NAME:
                        executeRename(file, (String) newValue);
                        break;
                    case VirtualFile.PROP_WRITABLE:
                        executeSetWritable(file, (Boolean) newValue);
                        if (LOG.isDebugEnabled()) {
                            LOG.debug("File " + file + " writable=" + file.isWritable() + " id=" + getFileId(file));
                        }
                        break;
                    case VirtualFile.PROP_HIDDEN:
                        executeSetHidden(file, (Boolean) newValue);
                        break;
                    case VirtualFile.PROP_SYMLINK_TARGET:
                        executeSetTarget(file, (String) newValue);
                        markForContentReloadRecursively(getFileId(file));
                        break;
                }
            }
        }
        catch (Exception e) {
            // Exception applying single event should not prevent other events from applying.
            LOG.error(e);
        }
    }

    @Override
    public String toString() {
        return "PersistentFS";
    }

    private void executeCreateChild(
        VirtualFile parent,
        String name,
        @Nullable FileAttributes attributes,
        @Nullable String symlinkTarget,
        boolean isEmptyDirectory
    ) {
        NewVirtualFileSystem delegate = getDelegate(parent);
        int parentId = getFileId(parent);
        Pair<FileAttributes, String> childData = getChildData(delegate, parent, name, attributes, symlinkTarget);
        if (childData != null) {
            int childId = makeChildRecord(parentId, name, childData, delegate);
            appendIdToParentList(parentId, childId);
            assert parent instanceof VirtualDirectoryImpl : parent;
            VirtualDirectoryImpl dir = (VirtualDirectoryImpl) parent;
            VirtualFileSystemEntry child = dir.createChild(name, childId, dir.getFileSystem(), childData.first, isEmptyDirectory);
            if (isEmptyDirectory) {
                // when creating empty directory we need to make sure every file crested inside will fire "file created" event
                // in order to virtual file pointer manager get those events to update its pointers properly
                // (because currently VirtualFilePointerManager ignores empty directory creation events for performance reasons)
                setChildrenCached(childId);
            }
            dir.addChild(child);
            incStructuralModificationCount();
        }
    }

    private static int makeChildRecord(
        int parentId,
        CharSequence name,
        Pair<FileAttributes, String> childData,
        NewVirtualFileSystem fs
    ) {
        int childId = FSRecords.createRecord();
        writeAttributesToRecord(childId, parentId, name, fs, childData.first, childData.second);
        assert childId > 0 : childId;
        return childId;
    }

    @Nullable // null when file not found
    private static Pair<FileAttributes, String> getChildData(
        NewVirtualFileSystem fs,
        VirtualFile parent,
        String name,
        @Nullable FileAttributes attributes,
        @Nullable String symlinkTarget
    ) {
        if (attributes == null) {
            FakeVirtualFile virtualFile = new FakeVirtualFile(parent, name);
            attributes = fs.getAttributes(virtualFile);
            symlinkTarget = attributes != null && attributes.isSymLink() ? fs.resolveSymLink(virtualFile) : null;
        }
        return attributes == null ? null : Pair.create(attributes, symlinkTarget);
    }

    private static void appendIdToParentList(int parentId, int childId) {
        int[] childrenList = FSRecords.list(parentId);
        childrenList = ArrayUtil.append(childrenList, childId);
        FSRecords.updateList(parentId, childrenList);
    }

    private void executeDelete(VirtualFile file) {
        if (!file.exists()) {
            LOG.error("Deleting a file which does not exist: " + ((VirtualFileWithId) file).getId() + " " + file.getPath());
            return;
        }
        clearIdCache();

        int id = getFileId(file);

        VirtualFile parent = file.getParent();
        int parentId = parent == null ? 0 : getFileId(parent);

        if (parentId == 0) {
            String rootUrl = normalizeRootUrl(file.getPath(), (NewVirtualFileSystem) file.getFileSystem());
            synchronized (myRoots) {
                myRoots.remove(rootUrl);
                myIdToDirCache.remove(id);
                FSRecords.deleteRootRecord(id);
            }
        }
        else {
            removeIdFromParentList(parentId, id, parent, file);
            VirtualDirectoryImpl directory = (VirtualDirectoryImpl) file.getParent();
            assert directory != null : file;
            directory.removeChild(file);
        }

        FSRecords.deleteRecordRecursively(id);

        invalidateSubtree(file);
        incStructuralModificationCount();
    }

    private static void invalidateSubtree(VirtualFile file) {
        VirtualFileSystemEntry impl = (VirtualFileSystemEntry) file;
        impl.invalidate();
        for (VirtualFile child : impl.getCachedChildren()) {
            invalidateSubtree(child);
        }
    }

    private static void removeIdFromParentList(int parentId, int id, VirtualFile parent, VirtualFile file) {
        int[] childList = FSRecords.list(parentId);

        int index = ArrayUtil.indexOf(childList, id);
        if (index == -1) {
            throw new RuntimeException(
                "Cannot find child (" + id + ")" + file + "\n\tin (" + parentId + ")" + parent + "\n" +
                    "\tactual children:" + Arrays.toString(childList)
            );
        }
        childList = ArrayUtil.remove(childList, index);
        FSRecords.updateList(parentId, childList);
    }

    private static void executeRename(VirtualFile file, String newName) {
        int id = getFileId(file);
        FSRecords.setName(id, newName);
        ((VirtualFileSystemEntry) file).setNewName(newName);
    }

    private static void executeSetWritable(VirtualFile file, boolean writableFlag) {
        setFlag(file, IS_READ_ONLY, !writableFlag);
        ((VirtualFileSystemEntry) file).updateProperty(VirtualFile.PROP_WRITABLE, writableFlag);
    }

    private static void executeSetHidden(VirtualFile file, boolean hiddenFlag) {
        setFlag(file, IS_HIDDEN, hiddenFlag);
        ((VirtualFileSystemEntry) file).updateProperty(VirtualFile.PROP_HIDDEN, hiddenFlag);
    }

    private static void executeSetTarget(VirtualFile file, @Nullable String target) {
        FSRecords.storeSymlinkTarget(getFileId(file), target);
    }

    private static void setFlag(VirtualFile file, int mask, boolean value) {
        setFlag(getFileId(file), mask, value);
    }

    private static void setFlag(int id, int mask, boolean value) {
        int oldFlags = FSRecords.getFlags(id);
        int flags = value ? oldFlags | mask : oldFlags & ~mask;

        if (oldFlags != flags) {
            FSRecords.setFlags(id, flags, true);
        }
    }

    private static void executeTouch(
        VirtualFile file,
        boolean reloadContentFromDelegate,
        long newModificationStamp,
        long newLength,
        long newTimestamp
    ) {
        if (reloadContentFromDelegate) {
            setFlag(file, MUST_RELOAD_CONTENT, true);
        }

        int fileId = getFileId(file);
        FSRecords.setLength(fileId, newLength);
        FSRecords.setTimestamp(fileId, newTimestamp);

        ((VirtualFileSystemEntry) file).setModificationStamp(newModificationStamp);
    }

    private void executeMove(VirtualFile file, VirtualFile newParent) {
        clearIdCache();

        int fileId = getFileId(file);
        int newParentId = getFileId(newParent);
        int oldParentId = getFileId(file.getParent());

        removeIdFromParentList(oldParentId, fileId, file.getParent(), file);
        FSRecords.setParent(fileId, newParentId);
        appendIdToParentList(newParentId, fileId);
        ((VirtualFileSystemEntry) file).setParent(newParent);
    }

    @Override
    public String getName(int id) {
        assert id > 0;
        return FSRecords.getName(id);
    }

    @TestOnly
    public void cleanPersistedContent(int id) {
        doCleanPersistedContent(id);
    }

    @TestOnly
    public void cleanPersistedContents() {
        int[] roots = FSRecords.listRoots();
        for (int root : roots) {
            markForContentReloadRecursively(root);
        }
    }

    private void markForContentReloadRecursively(int id) {
        if (isDirectory(getFileAttributes(id))) {
            for (int child : FSRecords.list(id)) {
                markForContentReloadRecursively(child);
            }
        }
        else {
            doCleanPersistedContent(id);
        }
    }

    private static void doCleanPersistedContent(int id) {
        setFlag(id, MUST_RELOAD_CONTENT, true);
    }

    @Override
    public boolean mayHaveChildren(int id) {
        return FSRecords.mayHaveChildren(id);
    }
}