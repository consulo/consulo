// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.index.impl.internal.stub;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.index.impl.internal.moduleAware.ModuleAwareIndexVariants;
import consulo.language.index.impl.internal.moduleAware.VariantDescriptor;
import consulo.language.psi.stub.IndexOptionSelector;
import consulo.language.psi.stub.ModuleAwareIndexOptions;

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.impl.internal.ModalityStateImpl;
import consulo.application.progress.ProgressManager;
import consulo.application.util.function.Processors;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.RoamingType;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.util.ModificationTracker;
import java.util.concurrent.ConcurrentMap;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.language.parser.ParserDefinition;
import consulo.language.file.LanguageFileType;
import consulo.language.ast.IFileElementType;
import consulo.component.util.SimpleModificationTracker;
import consulo.index.io.*;
import consulo.index.io.data.DataExternalizer;
import consulo.index.io.data.DataInputOutputUtil;
import consulo.index.io.data.DataOutputStream;
import consulo.index.io.forward.KeyValueUpdateProcessor;
import consulo.index.io.forward.RemovedKeyProcessor;
import consulo.language.index.impl.internal.*;
import consulo.language.psi.PsiElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.stub.FileContent;
import consulo.language.psi.stub.*;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.content.scope.ProjectAwareSearchScope;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.FactoryMap;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Maps;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.util.concurrent.ConcurrencyUtil;
import consulo.util.io.BufferExposingByteArrayOutputStream;
import consulo.util.io.FileUtil;
import consulo.util.io.UnsyncByteArrayInputStream;
import consulo.util.lang.StringUtil;
import consulo.util.lang.lazy.LazyValue;
import consulo.virtualFileSystem.ManagingFS;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.internal.PersistentFS;
import gnu.trove.TObjectIntHashMap;
import consulo.application.dumb.IndexNotReadyException;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Singleton;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * @author max
 */
@ServiceImpl
@Singleton
@State(name = "FileBasedIndex", storages = @Storage(value = "stubIndex.xml", roamingType = RoamingType.DISABLED))
public final class StubIndexImpl extends StubIndex implements PersistentStateComponent<StubIndexState> {
    private static final AtomicReference<Boolean> ourForcedClean = new AtomicReference<>(null);
    private static final Logger LOG = Logger.getInstance(StubIndexImpl.class);

    private static class AsyncState {
        private final Map<StubIndexKey<?, ?>, UpdatableIndex<?, Void, FileContent, ?>> myIndices = new ConcurrentHashMap<>();
        private final Map<StubIndexKey<?, ?>, HashingStrategy<?>> myKeyHashingStrategies = new ConcurrentHashMap<>();
        private final TObjectIntHashMap<ID<?, ?>> myIndexIdToVersionMap = new TObjectIntHashMap<>();
    }

    private final Map<StubIndexKey<?, ?>, Supplier<Map<CompositeKey, StubIdList>>> myCachedStubIds = FactoryMap.createMap(
        k -> {
            UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> index = getStubUpdatingIndex();
            ModificationTracker tracker = index::getModificationStamp;
            return LazyValue.notNullWithModCount(Maps::newConcurrentHashMap, tracker::getModificationCount);
        },
        Maps::newConcurrentHashMap
    );

    // created on demand: the type of a changed file is only looked up while someone tracks a type
    private final ConcurrentMap<IFileElementType, SimpleModificationTracker> myPerFileElementTypeTrackers = new ConcurrentHashMap<>();

    private final StubProcessingHelper myStubProcessingHelper;
    private final IndexAccessValidator myAccessValidator = new IndexAccessValidator();
    private volatile @Nullable Future<AsyncState> myStateFuture;
    private volatile @Nullable AsyncState myState;
    private volatile boolean myInitialized;

    private @Nullable StubIndexState myPreviouslyRegistered;

    public StubIndexImpl() {
        myStubProcessingHelper = new StubProcessingHelper();
    }

    static @Nullable StubIndexImpl getInstanceOrInvalidate() {
        if (ourForcedClean.compareAndSet(null, Boolean.TRUE)) {
            return null;
        }
        return (StubIndexImpl)getInstance();
    }

    private AsyncState getAsyncState() {
        AsyncState state = myState; // memory barrier
        if (state == null) {
            Future<AsyncState> stateFuture = myStateFuture;
            if (stateFuture == null) {
                // the stub indexes are reloaded together with the file based indexes
                throw IndexNotReadyException.create();
            }
            try {
                myState = state = stateFuture.get();
            }
            catch (Throwable t) {
                throw new RuntimeException(t);
            }
        }
        return state;
    }

    public static <K, I> FileBasedIndexExtension<K, Void> wrapStubIndexExtension(StubIndexExtension<K, ?> extension) {
        return new FileBasedIndexExtension<>() {
            @Override
            public ID<K, Void> getName() {
                return (ID<K, Void>)extension.getKey();
            }

            @Override
            public FileBasedIndex.InputFilter getInputFilter() {
                return (p, f) -> {
                    throw new UnsupportedOperationException();
                };
            }

            @Override
            public boolean dependsOnFileContent() {
                return true;
            }


            @Override
            public DataIndexer<K, Void, FileContent> getIndexer() {
                return i -> {
                    throw new AssertionError();
                };
            }

            @Override
            public KeyDescriptor<K> getKeyDescriptor() {
                return extension.getKeyDescriptor();
            }

            @Override
            public DataExternalizer<Void> getValueExternalizer() {
                return VoidDataExternalizer.INSTANCE;
            }

            @Override
            public int getVersion() {
                return extension.getVersion();
            }

            @Override
            public boolean traceKeyHashToVirtualFileMapping() {
                return extension instanceof StringStubIndexExtension stubExt && stubExt.traceKeyHashToVirtualFileMapping();
            }
        };
    }

    private static <K> void registerIndexer(
        StubIndexExtension<K, ?> extension,
        boolean forceClean,
        AsyncState state,
        IndexVersionRegistrationSink registrationResultSink
    ) throws IOException {
        StubIndexKey<K, ?> indexKey = extension.getKey();
        int version = extension.getVersion();
        FileBasedIndexExtension<K, Void> wrappedExtension = wrapStubIndexExtension(extension);
        synchronized (state) {
            state.myIndexIdToVersionMap.put(indexKey, version);
        }

        File indexRootDir = IndexInfrastructure.getIndexRootDir(indexKey);

        IndexVersion.IndexVersionDiff versionDiff = forceClean
            ? new IndexVersion.IndexVersionDiff.InitialBuild(version)
            : IndexVersion.versionDiffers(indexKey, version);

        registrationResultSink.setIndexVersionDiff(indexKey, versionDiff);
        if (versionDiff != IndexVersion.IndexVersionDiff.UP_TO_DATE) {
            String[] children = indexRootDir.list();
            // rebuild only if there exists what to rebuild
            boolean indexRootHasChildren = children != null && children.length > 0;

            if (indexRootHasChildren) {
                FileUtil.deleteWithRenaming(indexRootDir);
            }
            IndexVersion.rewriteVersion(indexKey, version); // todo snapshots indices
        }
        UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> stubUpdatingIndex = getStubUpdatingIndex();
        ReadWriteLock lock = stubUpdatingIndex.getLock();

        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                VfsAwareMapIndexStorage<K, Void> storage = new VfsAwareMapIndexStorage<>(
                    IndexInfrastructure.getStorageFile(indexKey).toPath(),
                    wrappedExtension.getKeyDescriptor(),
                    wrappedExtension.getValueExternalizer(),
                    wrappedExtension.getCacheSize(),
                    wrappedExtension.keyIsUniqueForIndexedFile(),
                    wrappedExtension.traceKeyHashToVirtualFileMapping(),
                    new StorageLockContext(/*checkAccess:*/false, /*cacheChannels:*/true)
                );
                MemoryIndexStorage<K, Void> memStorage = new MemoryIndexStorage<>(storage, indexKey);
                UpdatableIndex<K, Void, FileContent, ?> index =
                    new VfsAwareMapReduceIndex<K, Void, FileContent, Void>(wrappedExtension, memStorage, null, null, lock);

                HashingStrategy<K> keyHashingStrategy = new HashingStrategy<>() {
                    private final KeyDescriptor<K> descriptor = extension.getKeyDescriptor();

                    @Override
                    public int hashCode(K object) {
                        return descriptor.hashCode(object);
                    }

                    @Override
                    public boolean equals(K o1, K o2) {
                        return descriptor.equals(o1, o2);
                    }
                };

                synchronized (state) {
                    state.myIndices.put(indexKey, index);
                    state.myKeyHashingStrategies.put(indexKey, keyHashingStrategy);
                }
                break;
            }
            catch (IOException e) {
                registrationResultSink.setIndexVersionDiff(indexKey, new IndexVersion.IndexVersionDiff.CorruptedRebuild(version));
                onExceptionInstantiatingIndex(indexKey, version, indexRootDir, e);
            }
            catch (RuntimeException e) {
                Throwable cause = FileBasedIndexImpl.getCauseToRebuildIndex(e);
                if (cause == null) {
                    throw e;
                }
                onExceptionInstantiatingIndex(indexKey, version, indexRootDir, e);
            }
        }
    }

    <K> HashingStrategy<K> getKeyHashingStrategy(StubIndexKey<K, ?> stubIndexKey) {
        return (HashingStrategy<K>)getAsyncState().myKeyHashingStrategies.get(stubIndexKey);
    }

    private static <K> void onExceptionInstantiatingIndex(
        StubIndexKey<K, ?> indexKey,
        int version,
        File indexRootDir,
        Exception e
    ) throws IOException {
        LOG.info(e);
        FileUtil.deleteWithRenaming(indexRootDir);
        IndexVersion.rewriteVersion(indexKey, version); // todo snapshots indices
    }

    public long getIndexModificationStamp(StubIndexKey<?, ?> indexId, Project project) {
        UpdatableIndex<?, Void, FileContent, ?> index = getAsyncState().myIndices.get(indexId);
        if (index != null) {
            FileBasedIndex.getInstance().ensureUpToDate(StubUpdatingIndex.INDEX_ID, project, GlobalSearchScope.allScope(project));
            return index.getModificationStamp();
        }
        return -1;
    }

    public void flush() throws StorageException {
        if (!myInitialized) {
            return;
        }
        for (UpdatableIndex<?, Void, FileContent, ?> index : getAsyncState().myIndices.values()) {
            index.flush();
        }
    }

    public static class StubIdExternalizer implements DataExternalizer<StubIdList> {
        public static final StubIdExternalizer INSTANCE = new StubIdExternalizer();

        @Override
        public void save(DataOutput out, StubIdList value) throws IOException {
            int size = value.size();
            if (size == 0) {
                DataInputOutputUtil.writeINT(out, Integer.MAX_VALUE);
            }
            else if (size == 1) {
                DataInputOutputUtil.writeINT(out, value.get(0)); // most often case
            }
            else {
                DataInputOutputUtil.writeINT(out, -size);
                for (int i = 0; i < size; ++i) {
                    DataInputOutputUtil.writeINT(out, value.get(i));
                }
            }
        }


        @Override
        public StubIdList read(DataInput in) throws IOException {
            int size = DataInputOutputUtil.readINT(in);
            if (size == Integer.MAX_VALUE) {
                return new StubIdList();
            }
            if (size >= 0) {
                return new StubIdList(size);
            }
            size = -size;
            int[] result = new int[size];
            for (int i = 0; i < size; ++i) {
                result[i] = DataInputOutputUtil.readINT(in);
            }
            return new StubIdList(result, size);
        }
    }

    <K> void serializeIndexValue(DataOutput out, StubIndexKey<K, ?> stubIndexKey, Map<K, StubIdList> map) throws IOException {
        UpdatableIndex<K, Void, FileContent, ?> index = getIndex(stubIndexKey);
        if (index == null) {
            return;
        }
        KeyDescriptor<K> keyDescriptor = index.getExtension().getKeyDescriptor();

        BufferExposingByteArrayOutputStream indexOs = new BufferExposingByteArrayOutputStream();
        DataOutputStream indexDos = new DataOutputStream(indexOs);
        for (K key : map.keySet()) {
            keyDescriptor.save(indexDos, key);
            StubIdExternalizer.INSTANCE.save(indexDos, map.get(key));
        }
        DataInputOutputUtil.writeINT(out, indexDos.size());
        out.write(indexOs.getInternalBuffer(), 0, indexOs.size());
    }

    <K> Map<K, StubIdList> deserializeIndexValue(DataInput in, StubIndexKey<K, ?> stubIndexKey, @Nullable K requestedKey)
        throws IOException {
        UpdatableIndex<K, Void, FileContent, ?> index = getIndex(stubIndexKey);
        KeyDescriptor<K> keyDescriptor = index.getExtension().getKeyDescriptor();

        int bufferSize = DataInputOutputUtil.readINT(in);
        byte[] buffer = new byte[bufferSize];
        in.readFully(buffer);
        UnsyncByteArrayInputStream indexIs = new UnsyncByteArrayInputStream(buffer);
        DataInputStream indexDis = new DataInputStream(indexIs);
        HashingStrategy<K> hashingStrategy = getKeyHashingStrategy(stubIndexKey);
        Map<K, StubIdList> result = Maps.newHashMap(hashingStrategy);
        while (indexDis.available() > 0) {
            K key = keyDescriptor.read(indexDis);
            StubIdList read = StubIdExternalizer.INSTANCE.read(indexDis);
            if (requestedKey != null) {
                if (hashingStrategy.equals(requestedKey, key)) {
                    result.put(key, read);
                    return result;
                }
            }
            else {
                result.put(key, read);
            }
        }
        return result;
    }

    void skipIndexValue(DataInput in) throws IOException {
        int bufferSize = DataInputOutputUtil.readINT(in);
        in.skipBytes(bufferSize);
    }

    @Override
    @RequiredReadAction
    public <Key, Psi extends PsiElement> boolean processElements(
        StubIndexKey<Key, Psi> indexKey,
        Key key,
        Project project,
        @Nullable ProjectAwareSearchScope scope,
        @Nullable IdFilter idFilter,
        Class<Psi> requiredClass,
        Predicate<? super Psi> processor
    ) {
        IdIterator ids = getContainingIds(indexKey, key, project, idFilter, scope);
        UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> stubUpdatingIndex = getStubUpdatingIndex();
        if (stubUpdatingIndex == null) {
            return true;
        }
        PersistentFS fs = (PersistentFS)ManagingFS.getInstance();
        IndexOptionSelector selector = ModuleAwareIndexOptions.currentSelector();
        // already ensured up-to-date in getContainingIds() method
        try {
            while (ids.hasNext()) {
                int id = ids.next();
                ProgressManager.checkCanceled();
                VirtualFile file = IndexInfrastructure.findFileByIdIfCached(fs, id);
                if (file == null || (scope != null && !scope.contains(file))) {
                    continue;
                }
                SerializedStubTree tree = myStubProcessingHelper.readTree(file, stubUpdatingIndex, true);
                if (tree == null) {
                    continue;
                }
                int current = ModuleAwareIndexVariants.currentVariant(tree, file, project);
                int variantCount = tree.getVariantCount();
                int[] variants;
                if (selector == IndexOptionSelector.ALL_VARIANTS && variantCount > 1) {
                    variants = new int[variantCount];
                    for (int i = 0; i < variantCount; i++) {
                        variants[i] = i;
                    }
                }
                else {
                    variants = new int[]{ModuleAwareIndexVariants.selectVariant(tree, file, selector, project)};
                }
                boolean found = false;
                for (int variant : variants) {
                    StubIdList list = myCachedStubIds.get(indexKey).get().computeIfAbsent(
                        new CompositeKey<>(key, id, variant),
                        __ -> myStubProcessingHelper.retrieveStubIdList(indexKey, key, file, tree, variant, variantCount == 1)
                    );
                    if (list == null) {
                        continue;
                    }
                    found = true;
                    VariantDescriptor foreign = variant == current ? null : tree.getDescriptor(variant);
                    if (!myStubProcessingHelper.processStubsInFile(project, file, foreign, list, processor, scope, requiredClass)) {
                        return false;
                    }
                }
                if (!found && variantCount > 1 && selector == IndexOptionSelector.ALL_VARIANTS) {
                    myStubProcessingHelper.retrieveStubIdList(indexKey, key, file, tree, current, true);
                }
            }
        }
        catch (RuntimeException e) {
            Throwable cause = FileBasedIndexImpl.getCauseToRebuildIndex(e);
            if (cause != null) {
                forceRebuild(cause);
            }
            else {
                throw e;
            }
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private <Key> UpdatableIndex<Key, Void, FileContent, ?> getIndex(StubIndexKey<Key, ?> indexKey) {
        return (UpdatableIndex<Key, Void, FileContent, ?>)getAsyncState().myIndices.get(indexKey);
    }

    // Self repair for IDEA-181227, caused by (yet) unknown file event processing problem in indices
    // FileBasedIndex.requestReindex doesn't handle the situation properly because update requires old data that was lost
    private <Key> void wipeProblematicFileIdsForParticularKeyAndStubIndex(
        StubIndexKey<Key, ?> indexKey,
        Key key,
        UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> stubUpdatingIndex
    ) {
        Set<VirtualFile> filesWithProblems = myStubProcessingHelper.takeAccumulatedFilesWithIndexProblems();

        if (filesWithProblems != null) {
            ((FileBasedIndexImpl)FileBasedIndex.getInstance()).runCleanupAction(() -> {
                boolean locked = stubUpdatingIndex.getWriteLock().tryLock();
                if (!locked) {
                    return; // nested indices invocation, can not cleanup without deadlock
                }
                try {
                    Map<Key, StubIdList> artificialOldValues = new HashMap<>();
                    artificialOldValues.put(key, new StubIdList());

                    for (VirtualFile file : filesWithProblems) {
                        updateIndex(indexKey, FileBasedIndex.getFileId(file), artificialOldValues, Collections.emptyMap());
                    }
                }
                finally {
                    stubUpdatingIndex.getWriteLock().unlock();
                }
            });
        }
    }

    @Override
    public void forceRebuild(Throwable e) {
        FileBasedIndex.getInstance().scheduleRebuild(StubUpdatingIndex.INDEX_ID, e);
    }

    private static void requestRebuild() {
        FileBasedIndex.getInstance().requestRebuild(StubUpdatingIndex.INDEX_ID);
    }

    @Override
    public <K> Collection<K> getAllKeys(StubIndexKey<K, ?> indexKey, Project project) {
        Set<K> allKeys = new HashSet<>();
        processAllKeys(indexKey, project, Processors.cancelableCollectProcessor(allKeys));
        return allKeys;
    }

    @Override
    public <K> boolean processAllKeys(
        StubIndexKey<K, ?> indexKey,
        Predicate<? super K> processor,
        ProjectAwareSearchScope scope,
        @Nullable IdFilter idFilter
    ) {
        UpdatableIndex<K, Void, FileContent, ?> index = getIndex(indexKey); // wait for initialization to finish
        if (index == null) {
            return true;
        }
        FileBasedIndex.getInstance().ensureUpToDate(StubUpdatingIndex.INDEX_ID, scope.getProject(), scope);

        try {
            return myAccessValidator.validate(
                StubUpdatingIndex.INDEX_ID,
                () -> FileBasedIndexImpl.disableUpToDateCheckIn(() -> index.processAllKeys(processor, scope, idFilter))
            );
        }
        catch (StorageException e) {
            forceRebuild(e);
        }
        catch (RuntimeException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException || cause instanceof StorageException) {
                forceRebuild(e);
            }
            throw e;
        }
        return true;
    }

    @Override
    @RequiredReadAction
    public <Key> IdIterator getContainingIds(
        StubIndexKey<Key, ?> indexKey,
        Key dataKey,
        Project project,
        @Nullable ProjectAwareSearchScope scope
    ) {
        return getContainingIds(indexKey, dataKey, project, null, scope);
    }

    @RequiredReadAction
    private <Key> IdIterator getContainingIds(
        StubIndexKey<Key, ?> indexKey,
        Key dataKey,
        Project project,
        @Nullable IdFilter idFilter,
        @Nullable ProjectAwareSearchScope scope
    ) {
        FileBasedIndexImpl fileBasedIndex = (FileBasedIndexImpl)FileBasedIndex.getInstance();
        ID<Integer, SerializedStubTree> stubUpdatingIndexId = StubUpdatingIndex.INDEX_ID;
        UpdatableIndex<Key, Void, FileContent, ?> index = getIndex(indexKey);   // wait for initialization to finish
        if (index == null) {
            return IdIterator.EMPTY;
        }

        if (idFilter == null) {
            idFilter = ((FileBasedIndexImpl)FileBasedIndex.getInstance()).createProjectIndexableFiles(project);
        }

        fileBasedIndex.ensureUpToDate(stubUpdatingIndexId, project, scope);

        UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> stubUpdatingIndex = fileBasedIndex.getIndex(stubUpdatingIndexId);

        try {
            IntList result = IntLists.newArrayList();
            IdFilter finalIdFilter = idFilter;
            myAccessValidator.validate(stubUpdatingIndexId, () -> {
                try {
                    // disable up-to-date check to avoid locks on attempt to acquire index write lock while holding at the same time the readLock for this index
                    return FileBasedIndexImpl.disableUpToDateCheckIn(() -> ConcurrencyUtil.withLock(
                        stubUpdatingIndex.getReadLock(),
                        () -> index.getData(dataKey).forEach((id, value) -> {
                            if (finalIdFilter == null || finalIdFilter.containsFileId(id)) {
                                result.add(id);
                            }
                            return true;
                        })
                    ));
                }
                finally {
                    wipeProblematicFileIdsForParticularKeyAndStubIndex(indexKey, dataKey, stubUpdatingIndex);
                }
            });
            return new IdIterator() {
                int cursor;

                @Override
                public boolean hasNext() {
                    return cursor < result.size();
                }

                @Override
                public int next() {
                    return result.get(cursor++);
                }

                @Override
                public int size() {
                    return result.size();
                }
            };
        }
        catch (StorageException e) {
            forceRebuild(e);
        }
        catch (RuntimeException e) {
            Throwable cause = FileBasedIndexImpl.getCauseToRebuildIndex(e);
            if (cause != null) {
                forceRebuild(cause);
            }
            else {
                throw e;
            }
        }

        return IdIterator.EMPTY;
    }

    @Override
    public void afterLoad(boolean first) {
        initializeStubIndexes();
    }

    /**
     * Registers the stub indexes of the current stub index extensions, does nothing while the registered ones are not disposed.
     */
    public synchronized void initializeStubIndexes() {
        if (myStateFuture != null) {
            return;
        }

        // ensure that FileBasedIndex task "FileIndexDataInitialization" submitted first
        FileBasedIndex.getInstance();
        Future<AsyncState> stateFuture = IndexInfrastructure.submitGenesisTask(new StubIndexInitialization());
        myStateFuture = stateFuture;

        if (!IndexInfrastructure.ourDoAsyncIndicesInitialization) {
            try {
                stateFuture.get();
            }
            catch (Throwable t) {
                LOG.error(t);
            }
        }
    }

    static void initExtensions() {
        // initialize stub index keys
        for (StubIndexExtension extension : StubIndexExtension.EP_NAME.getExtensionList()) {
            extension.getKey();
        }
    }

    public synchronized void dispose() {
        if (myStateFuture == null) {
            return;
        }

        try {
            AsyncState state = getAsyncState();
            myPreviouslyRegistered = new StubIndexState(state.myIndices.keySet());
            for (UpdatableIndex<?, ?, ?, ?> index : state.myIndices.values()) {
                try {
                    index.dispose();
                }
                catch (Throwable e) {
                    LOG.error(e);
                }
            }
        }
        finally {
            clearState();
        }
    }

    private void clearState() {
        myCachedStubIds.clear();
        if (Application.get().getInstanceIfCreated(SerializationManager.class) instanceof SerializationManagerImpl serializationManager) {
            serializationManager.dropSerializerData();
        }
        myStateFuture = null;
        myState = null;
        myInitialized = false;
        LOG.info("StubIndexExtension-s were unloaded");
    }

    void setDataBufferingEnabled(boolean enabled) {
        for (UpdatableIndex<?, ?, ?, ?> index : getAsyncState().myIndices.values()) {
            index.setBufferingEnabled(enabled);
        }
    }

    void cleanupMemoryStorage() {
        UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> stubUpdatingIndex = getStubUpdatingIndex();
        stubUpdatingIndex.getWriteLock().lock();

        try {
            for (UpdatableIndex<?, ?, ?, ?> index : getAsyncState().myIndices.values()) {
                index.cleanupMemoryStorage();
            }
        }
        finally {
            stubUpdatingIndex.getWriteLock().unlock();
        }
    }

    void clearAllIndices() {
        if (!myInitialized) {
            return;
        }
        for (UpdatableIndex<?, ?, ?, ?> index : getAsyncState().myIndices.values()) {
            try {
                index.clear();
            }
            catch (StorageException e) {
                LOG.error(e);
                throw new RuntimeException(e);
            }
        }
    }

    <K> void removeTransientDataForFile(StubIndexKey<K, ?> key, int inputId, Collection<? extends K> keys) {
        UpdatableIndex<K, Void, FileContent, ?> index = getIndex(key);
        index.removeTransientDataForKeys(inputId, keys);
    }

    private boolean dropUnregisteredIndices(AsyncState state) {
        if (Application.get().isDisposed() || !IndexInfrastructure.hasIndices()) {
            return false;
        }

        Set<String> indicesToDrop =
            new HashSet<>(myPreviouslyRegistered != null ? myPreviouslyRegistered.registeredIndices : Collections.emptyList());
        for (ID<?, ?> key : state.myIndices.keySet()) {
            indicesToDrop.remove(key.getName());
        }

        if (!indicesToDrop.isEmpty()) {
            LOG.info("Dropping indices:" + StringUtil.join(indicesToDrop, ","));

            for (String s : indicesToDrop) {
                StubIndexKey<?, ?> key = StubIndexKey.createIndexKey(s);
                FileUtil.delete(IndexInfrastructure.getIndexRootDir(key));
                // the key only names the directory: the plugin of the index registers it when loaded again
                ID.unloadId(key);
            }
            return true;
        }
        return false;
    }

    @Override
    public @Nullable StubIndexState getState() {
        if (!myInitialized) {
            return myPreviouslyRegistered;
        }
        return new StubIndexState(getAsyncState().myIndices.keySet());
    }

    @Override
    public void loadState(StubIndexState state) {
        myPreviouslyRegistered = state;
    }

    @Override
    public ModificationTracker getPerFileElementTypeModificationTracker(IFileElementType fileElementType) {
        return myPerFileElementTypeTrackers.computeIfAbsent(fileElementType, type -> new SimpleModificationTracker());
    }

    /**
     * The stub tree of a file has changed: the tracker of its file element type changes
     */
    void stubTreeChanged(int fileId) {
        if (myPerFileElementTypeTrackers.isEmpty()) {
            return;
        }

        VirtualFile file = VirtualFileManager.getInstance().findFileById(fileId);
        if (file == null || !(file.getFileType() instanceof LanguageFileType languageFileType)) {
            return;
        }

        ParserDefinition parserDefinition = ParserDefinition.forLanguage(languageFileType.getLanguage());
        if (parserDefinition == null) {
            return;
        }

        SimpleModificationTracker tracker = myPerFileElementTypeTrackers.get(parserDefinition.getFileNodeType());
        if (tracker != null) {
            tracker.incModificationCount();
        }
    }

    public <K> void updateIndex(
        StubIndexKey<K, ?> key,
        int fileId,
        Map<K, StubIdList> oldInputData,
        Map<K, StubIdList> newInputData
    ) {
        try {
            UpdatableIndex<K, Void, FileContent, ?> index = getIndex(key);
            if (index == null) {
                return;
            }
            index.updateWithMap(new AbstractUpdateData<>(fileId) {
                @Override
                protected boolean iterateKeys(
                    KeyValueUpdateProcessor<? super K, ? super Void> addProcessor,
                    KeyValueUpdateProcessor<? super K, ? super Void> updateProcessor,
                    RemovedKeyProcessor<? super K> removeProcessor
                ) throws StorageException {
                    boolean modified = false;

                    for (K oldKey : oldInputData.keySet()) {
                        if (!newInputData.containsKey(oldKey)) {
                            removeProcessor.process(oldKey, fileId);
                            if (!modified) {
                                modified = true;
                            }
                        }
                    }

                    for (K oldKey : newInputData.keySet()) {
                        if (!oldInputData.containsKey(oldKey)) {
                            addProcessor.process(oldKey, null, fileId);
                            if (!modified) {
                                modified = true;
                            }
                        }
                    }

                    return modified;
                }

                @Override
                public boolean newDataIsEmpty() {
                    return newInputData.isEmpty();
                }
            });
        }
        catch (StorageException e) {
            LOG.info(e);
            requestRebuild();
        }
    }

    private class StubIndexInitialization extends IndexInfrastructure.DataInitialization<AsyncState> {
        private final AsyncState state = new AsyncState();
        private final IndexVersionRegistrationSink myIndicesRegistrationSink = new IndexVersionRegistrationSink();

        @Override
        protected void prepare() {
            Iterator<StubIndexExtension> extensionsIterator = IndexInfrastructure.hasIndices()
                ? StubIndexExtension.EP_NAME.getExtensionList().iterator() : Collections.emptyIterator();

            boolean forceClean = Objects.equals(ourForcedClean.getAndSet(Boolean.FALSE), Boolean.TRUE);
            while (extensionsIterator.hasNext()) {
                StubIndexExtension extension = extensionsIterator.next();
                if (extension == null) {
                    break;
                }
                extension.getKey(); // initialize stub index keys

                addNestedInitializationTask(() -> registerIndexer(extension, forceClean, state, myIndicesRegistrationSink));
            }
        }

        @Override
        protected void onThrowable(Throwable t) {
            LOG.error(t);
        }

        @Override
        protected AsyncState finish() {
            boolean someIndicesWereDropped = dropUnregisteredIndices(state);

            StringBuilder updated = new StringBuilder();
            String updatedIndices = myIndicesRegistrationSink.changedIndices();
            if (!updatedIndices.isEmpty()) {
                updated.append(updatedIndices);
            }
            if (someIndicesWereDropped) {
                updated.append(" and some indices were dropped");
            }
            myIndicesRegistrationSink.logChangedAndFullyBuiltIndices(
                LOG,
                "Following stub indices will be updated:",
                "Following stub indices will be built:"
            );

            if (updated.length() > 0) {
                Throwable e = new Throwable(updated.toString());
                // avoid direct forceRebuild as it produces dependency cycle (IDEA-105485)
                Application.get().invokeLater(() -> forceRebuild(e), ModalityStateImpl.NON_MODAL);
            }

            myInitialized = true;
            return state;
        }
    }

    private static UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> getStubUpdatingIndex() {
        return ((FileBasedIndexImpl)FileBasedIndex.getInstance()).getIndex(StubUpdatingIndex.INDEX_ID);
    }

    private static class CompositeKey<K> {
        private final K key;
        private final int fileId;
        private final int variant;

        private CompositeKey(K key, int id, int variant) {
            this.key = key;
            fileId = id;
            this.variant = variant;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }
            CompositeKey<?> that = (CompositeKey<?>)o;
            return fileId == that.fileId && variant == that.variant && Objects.equals(key, that.key);
        }

        @Override
        public int hashCode() {
            return Objects.hash(key, fileId, variant);
        }
    }
}
