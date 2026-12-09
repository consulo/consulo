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
package consulo.language.index.impl.internal.stub;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.language.psi.stub.IndexingDataKeys;
import consulo.language.psi.PsiFile;
import consulo.language.impl.internal.psi.stub.FileContentImpl;
import consulo.language.index.impl.internal.moduleAware.VariantDescriptor;
import consulo.language.index.impl.internal.moduleAware.ModuleAwareIndexVariants;
import consulo.application.ReadAction;
import consulo.component.ProcessCanceledException;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.index.io.ID;
import consulo.index.io.IndexStorage;
import consulo.index.io.PersistentHashMapValueStorage;
import consulo.index.io.StorageException;
import consulo.index.io.data.DataExternalizer;
import consulo.index.io.data.DataInputOutputUtil;
import consulo.index.io.forward.InputDataDiffBuilder;
import consulo.index.io.internal.DebugAssertions;
import consulo.language.Language;
import consulo.application.progress.ProgressManager;
import consulo.language.file.LanguageFileType;
import consulo.language.impl.internal.psi.stub.IndexedFileImpl;
import consulo.language.index.impl.internal.*;
import consulo.language.index.impl.internal.forward.EmptyForwardIndex;
import consulo.language.internal.SerializationManagerEx;
import consulo.language.internal.SubstitutedFileType;
import consulo.language.parser.ParserDefinition;
import consulo.language.psi.stub.*;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.util.collection.primitive.ints.ConcurrentIntObjectMap;
import consulo.util.collection.primitive.ints.IntMaps;
import consulo.util.lang.BitUtil;
import consulo.virtualFileSystem.FileAttribute;
import consulo.virtualFileSystem.NewVirtualFile;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@ExtensionImpl
public class StubUpdatingIndex extends SingleEntryFileBasedIndexExtension<SerializedStubTree>
    implements CustomImplementationFileBasedIndexExtension<Integer, SerializedStubTree> {
    private static final ExtensionPointCacheKey<ModuleAwareIndexOptionProvider, List<String>> OPTION_PROVIDER_IDS =
        ExtensionPointCacheKey.create("StubUpdatingIndex.optionProviderIds", walker -> {
            List<String> ids = new ArrayList<>();
            walker.walk(provider -> ids.add(provider.getId()));
            return List.copyOf(ids);
        });
    static final Logger LOG = Logger.getInstance(StubUpdatingIndex.class);
    private static final int VERSION = 44 + (PersistentHashMapValueStorage.COMPRESSION_ENABLED ? 1 : 0);

    // todo remove once we don't need this for stub-ast mismatch debug info
    private static final FileAttribute INDEXED_STAMP = new FileAttribute("stubIndexStamp", 3, true);
    /**
     * The stamps of the stubs of unsaved documents, by file id. They live as long as the transient data of the stub index.
     */
    private static final ConcurrentIntObjectMap<IndexingStampInfo> TRANSIENT_STAMPS = IntMaps.newConcurrentIntObjectHashMap();

    public static final ID<Integer, SerializedStubTree> INDEX_ID = ID.create("Stubs");

    private final FileBasedIndex.InputFilter myInputFilter;

    public static boolean canHaveStub(ProjectLocator projectLocator, VirtualFile file) {
        return canHaveStub(projectLocator, null, file);
    }

    public static boolean canHaveStub(ProjectLocator projectLocator, @Nullable Project project, VirtualFile file) {
        FileType fileType = SubstitutedFileType.substituteFileType(
            file,
            file.getFileType(),
            project == null ? projectLocator.guessProjectForFile(file) : project
        );
        if (fileType instanceof LanguageFileType languageFileType) {
            Language l = languageFileType.getLanguage();
            ParserDefinition parserDefinition = ParserDefinition.forLanguage(l);
            if (parserDefinition == null) {
                return false;
            }

            if (parserDefinition.getFileNodeType() instanceof IStubFileElementType stubFileElementType) {
                if (stubFileElementType.shouldBuildStubFor(file)) {
                    return true;
                }
                if (file instanceof NewVirtualFile newVirtualFile
                    && FileBasedIndex.getInstance() instanceof FileBasedIndexImpl fileBasedIndexImpl) {
                    IndexedFileImpl indexedFile = new IndexedFileImpl(newVirtualFile, fileType);
                    if (fileBasedIndexImpl.getIndex(INDEX_ID).getIndexingStateForFile(newVirtualFile.getId(), indexedFile).isUpToDate()) {
                        return true;
                    }
                }
            }
        }
        BinaryFileStubBuilder builder = BinaryFileStubBuilder.forFileType(fileType);
        return builder != null && builder.acceptsFile(file);
    }

    private final ProjectLocator myProjectLocator;

    @Inject
    public StubUpdatingIndex(ProjectLocator projectLocator) {
        myProjectLocator = projectLocator;

        myInputFilter = (project, file) -> canHaveStub(myProjectLocator, project, file);
    }

    
    @Override
    public ID<Integer, SerializedStubTree> getName() {
        return INDEX_ID;
    }

    
    @Override
    public SingleEntryIndexer<SerializedStubTree> getIndexer() {
        return new SingleEntryIndexer<>(false) {
            @Override
            public @Nullable SerializedStubTree computeValue(FileContent inputData) {
                return ReadAction.compute(() -> {
                    SerializedStubTree serializedStubTree = null;
                    PsiFile primaryPsi = null;
                    VirtualFile file = inputData.getFile();
                    try {
                        Project project = inputData instanceof FileContentImpl impl ? impl.getProject() : null;
                        List<VariantDescriptor> descriptors = project == null ? List.of() : ModuleAwareIndexVariants.descriptorsToIndex(project, file);
                        if (descriptors.isEmpty()) {
                            Stub rootStub = StubTreeBuilder.buildStubTree(inputData);
                            if (rootStub != null) {
                                serializedStubTree = serialize(rootStub);
                            }
                        }
                        else {
                            List<SerializedStubTree.StubVariant> variants = new ArrayList<>(descriptors.size() - 1);
                            SerializedStubTree primary = null;
                            for (int i = 0; i < descriptors.size(); i++) {
                                VariantDescriptor descriptor = descriptors.get(i);
                                FileContentImpl copy = new FileContentImpl(file, inputData.getContent());
                                copy.setProject(project);
                                copy.putUserData(IndexingDataKeys.INDEX_OPTIONS, descriptor.payloadMap());
                                Stub rootStub = StubTreeBuilder.buildStubTree(copy);
                                if (rootStub == null) {
                                    if (i == 0) {
                                        break;
                                    }
                                    continue;
                                }
                                SerializedStubTree variantTree = serialize(rootStub);
                                if (i == 0) {
                                    primary = variantTree;
                                    primaryPsi = copy.getPsiFile();
                                }
                                else {
                                    variants.add(new SerializedStubTree.StubVariant(descriptor, variantTree));
                                }
                            }
                            if (primary != null) {
                                serializedStubTree = primary.withVariants(descriptors.get(0), variants);
                                ModuleAwareIndexVariants.rememberIndexed(project, file, descriptors);
                            }
                        }
                    }
                    catch (ProcessCanceledException pce) {
                        throw pce;
                    }
                    catch (SerializerNotFoundException e) {
                        throw new RuntimeException(e);
                    }
                    catch (Throwable t) {
                        LOG.error("Error indexing: " + inputData.getFile(), t);
                    }

                    if (serializedStubTree == null) {
                        return null;
                    }

                    boolean isBinary = file.getFileType().isBinary();
                    int contentLength = isBinary ? -1 : (primaryPsi != null ? primaryPsi : inputData.getPsiFile()).getTextLength();
                    long byteLength = file.getLength();

                    if (inputData instanceof FileContentImpl fileContent && fileContent.isTransientContent()) {
                        // an unsaved document is indexed into the transient storage, so its stamp must not reach the persistent storage
                        TRANSIENT_STAMPS.put(
                            SingleEntryFileBasedIndexExtension.getFileKey(file),
                            new IndexingStampInfo(file.getTimeStamp(), byteLength, contentLength)
                        );
                    }
                    else {
                        rememberIndexingStamp(file, isBinary, byteLength, contentLength);
                    }

                    if (LOG.isDebugEnabled()) {
                        LOG.debug("Indexing " + file + "; " + IndexingStampInfo.dumpSize(byteLength, contentLength));
                    }
                    return serializedStubTree;
                });
            }

            private SerializedStubTree serialize(Stub rootStub) throws IOException, SerializerNotFoundException {
                SerializedStubTree tree = new SerializedStubTree(
                    rootStub,
                    SerializationManagerEx.getInstanceEx(),
                    StubForwardIndexExternalizer.IdeStubForwardIndexesExternalizer.INSTANCE
                );
                if (DebugAssertions.DEBUG) {
                    Stub deserialized = tree.retrieveStubFromBytes(SerializationManagerEx.getInstanceEx());
                    check(deserialized, rootStub);
                }
                return tree;
            }
        };
    }

    private static void checkStubIndexes(SerializedStubTree prebuiltSerializedTree, Stub calculatedStub) {
        Map<StubIndexKey, Map<Object, StubIdList>> calculatedStubIndexes = SerializedStubTree.indexTree(calculatedStub);
        assert calculatedStubIndexes.equals(prebuiltSerializedTree.getStubIndicesValueMap());
    }

    private static void check(Stub stub, Stub stub2) {
        assert stub.getStubType() == stub2.getStubType();
        List<? extends Stub> stubs = stub.getChildrenStubs();
        List<? extends Stub> stubs2 = stub2.getChildrenStubs();
        assert stubs.size() == stubs2.size();
        for (int i = 0, len = stubs.size(); i < len; ++i) {
            check(stubs.get(i), stubs2.get(i));
        }
    }

    private static final byte IS_BINARY_MASK = 1;
    private static final byte BYTE_AND_CHAR_LENGTHS_ARE_THE_SAME_MASK = 1 << 1;

    private static void rememberIndexingStamp(VirtualFile file, boolean isBinary, long contentByteLength, int contentCharLength) {
        try (DataOutputStream stream = INDEXED_STAMP.writeAttribute(file)) {
            DataInputOutputUtil.writeTIME(stream, file.getTimeStamp());
            DataInputOutputUtil.writeLONG(stream, contentByteLength);

            boolean lengthsAreTheSame = contentByteLength == contentCharLength;
            byte flags = 0;
            flags = BitUtil.set(flags, IS_BINARY_MASK, isBinary);
            flags = BitUtil.set(flags, BYTE_AND_CHAR_LENGTHS_ARE_THE_SAME_MASK, lengthsAreTheSame);
            stream.writeByte(flags);

            if (!lengthsAreTheSame && !isBinary) {
                DataInputOutputUtil.writeINT(stream, contentCharLength);
            }
        }
        catch (IOException e) {
            LOG.error(e);
        }
    }

    public static @Nullable IndexingStampInfo getIndexingStampInfo(VirtualFile file) {
        IndexingStampInfo transientStamp = TRANSIENT_STAMPS.get(SingleEntryFileBasedIndexExtension.getFileKey(file));
        return transientStamp != null ? transientStamp : readIndexingStamp(file);
    }

    private static @Nullable IndexingStampInfo readIndexingStamp(VirtualFile file) {
        try (DataInputStream stream = INDEXED_STAMP.readAttribute(file)) {
            if (stream == null) {
                return null;
            }
            long stamp = DataInputOutputUtil.readTIME(stream);
            long byteLength = DataInputOutputUtil.readLONG(stream);

            byte flags = stream.readByte();
            boolean isBinary = BitUtil.isSet(flags, IS_BINARY_MASK);
            boolean readOnlyOneLength = BitUtil.isSet(flags, BYTE_AND_CHAR_LENGTHS_ARE_THE_SAME_MASK);

            int charLength;
            if (isBinary) {
                charLength = -1;
            }
            else if (readOnlyOneLength) {
                charLength = (int) byteLength;
            }
            else {
                charLength = DataInputOutputUtil.readINT(stream);
            }
            return new IndexingStampInfo(stamp, byteLength, charLength);
        }
        catch (IOException e) {
            LOG.error(e);
            return null;
        }
    }

    
    @Override
    public DataExternalizer<SerializedStubTree> getValueExternalizer() {
        return new SerializedStubTreeDataExternalizer();
    }

    
    @Override
    public FileBasedIndex.InputFilter getInputFilter() {
        return myInputFilter;
    }

    @Override
    public int getVersion() {
        return VERSION;
    }

    /**
     * Stubs implicitly depend on every registered module-aware option provider — any of them
     * may produce options that affect parse-time decisions for files of its input type.
     * The platform filters by file type at record / revalidation time, so this broad set
     * only costs work for files actually claimed by some provider.
     */
    @Override
    public List<String> getOptionProviderIds() {
        return Application.get().getExtensionPoint(ModuleAwareIndexOptionProvider.class).getOrBuildCache(OPTION_PROVIDER_IDS);
    }

    
    @Override
    public UpdatableIndex<Integer, SerializedStubTree, FileContent, ?> createIndexImplementation(
        FileBasedIndexExtension<Integer, SerializedStubTree> extension,
        IndexStorage<Integer, SerializedStubTree> storage
    ) throws StorageException, IOException {
        if (storage instanceof MemoryIndexStorage memStorage) {
            memStorage.addBufferingStateListener(new MemoryIndexStorage.BufferingStateListener() {
                @Override
                public void bufferingStateChanged(boolean newState) {
                    ((StubIndexImpl) StubIndex.getInstance()).setDataBufferingEnabled(newState);
                }

                @Override
                public void memoryStorageCleared() {
                    ((StubIndexImpl) StubIndex.getInstance()).cleanupMemoryStorage();
                }
            });
        }
        return new MyIndex(extension, storage);
    }

    private static class MyIndex extends VfsAwareMapReduceIndex<Integer, SerializedStubTree, FileContent, MyIndex.Data> {
        private StubIndexImpl myStubIndex;
        private final StubVersionMap myStubVersionMap = new StubVersionMap();

        MyIndex(
            FileBasedIndexExtension<Integer, SerializedStubTree> extension,
            IndexStorage<Integer, SerializedStubTree> storage
        ) throws StorageException, IOException {
            super(extension, storage, new EmptyForwardIndex(), new StubUpdatingForwardIndexAccessor(), null);
            ((StubUpdatingForwardIndexAccessor) getForwardIndexAccessor()).setIndex(this);
            checkNameStorage();
        }

        @Override
        protected void doFlush() throws IOException, StorageException {
            StubIndexImpl stubIndex = getStubIndex();
            try {
                stubIndex.flush();
            }
            finally {
                super.doFlush();
            }
        }

        
        private StubIndexImpl getStubIndex() {
            StubIndexImpl index = myStubIndex;
            if (index == null) {
                myStubIndex = index = (StubIndexImpl) StubIndex.getInstance();
            }
            return index;
        }

        private static void checkNameStorage() throws StorageException {
            SerializationManagerEx serializationManager = SerializationManagerEx.getInstanceEx();
            if (serializationManager.isNameStorageCorrupted()) {
                serializationManager.repairNameStorage();
                throw new StorageException("NameStorage for stubs serialization has been corrupted");
            }
        }

        @Override
        public void removeTransientDataForFile(int inputId) {
            super.removeTransientDataForFile(inputId);
            TRANSIENT_STAMPS.remove(inputId);
        }

        @Override
        public void cleanupMemoryStorage() {
            super.cleanupMemoryStorage();
            TRANSIENT_STAMPS.clear();
        }

        @Override
        protected void removeTransientDataForInMemoryKeys(int inputId, Map<? extends Integer, ? extends SerializedStubTree> map) {
            super.removeTransientDataForInMemoryKeys(inputId, map);
            removeStubIndexKeys(inputId, getStubIndexMaps(map));
        }

        @Override
        public void removeTransientDataForKeys(int inputId, Collection<? extends Integer> keys) {
            Map<StubIndexKey, Map<Object, StubIdList>> maps;
            try {
                Map<Integer, SerializedStubTree> data = getIndexedFileData(inputId);
                maps = getStubIndexMaps(data);
            }
            catch (StorageException e) {
                throw new RuntimeException(e);
            }
            super.removeTransientDataForKeys(inputId, keys);
            removeStubIndexKeys(inputId, maps);
        }

        private static void removeStubIndexKeys(int inputId, Map<StubIndexKey, Map<Object, StubIdList>> indexedStubs) {
            StubIndexImpl stubIndex = (StubIndexImpl) StubIndex.getInstance();
            for (StubIndexKey key : indexedStubs.keySet()) {
                stubIndex.removeTransientDataForFile(key, inputId, indexedStubs.get(key).keySet());
            }
        }

        
        private static Map<StubIndexKey, Map<Object, StubIdList>> getStubIndexMaps(
            Map<? extends Integer, ? extends SerializedStubTree> data
        ) {
            if (data.isEmpty()) {
                return Collections.emptyMap();
            }
            SerializedStubTree tree = data.values().iterator().next();
            return tree == null ? Collections.emptyMap() : tree.getStubIndicesValueMap();
        }

        @Override
        protected void doClear() throws StorageException, IOException {
            StubIndexImpl stubIndex = StubIndexImpl.getInstanceOrInvalidate();
            if (stubIndex != null) {
                stubIndex.clearAllIndices();
            }
            myStubVersionMap.clear();
            super.doClear();
            TRANSIENT_STAMPS.clear();
        }

        @Override
        protected void doDispose() throws StorageException {
            try {
                super.doDispose();
            }
            finally {
                getStubIndex().dispose();
            }
        }

        
        @Override
        protected InputDataDiffBuilder<Integer, SerializedStubTree> getKeysDiffBuilderInMemoryMode(
            int inputId,
            Map<Integer, SerializedStubTree> keysAndValues
        ) {
            return new StubCumulativeInputDiffBuilder(inputId, keysAndValues.isEmpty() ? null : keysAndValues.values().iterator().next());
        }

        static final class Data {
            private final FileType myFileType;

            Data(FileType fileType) {
                myFileType = fileType;
            }
        }

        @Override
        public Data getFileIndexMetaData(IndexedFile file) {
            FileType[] fileType = {null};
            ProgressManager.getInstance().executeNonCancelableSection(() -> {
                fileType[0] = file.getFileType();
            });
            return new Data(fileType[0]);
        }

        @Override
        public void setIndexedStateForFileOnFileIndexMetaData(int fileId,
                                                              @Nullable Data fileData,
                                                              boolean isProvidedByInfrastructureExtension) {
            super.setIndexedStateForFileOnFileIndexMetaData(fileId, fileData, isProvidedByInfrastructureExtension);
            LOG.assertTrue(fileData != null, "getFileIndexMetaData doesn't return null");
            persistIndexedState(fileId, fileData.myFileType);
        }

        @Override
        public void setIndexedStateForFile(int fileId, IndexedFile file, boolean isProvidedByInfrastructureExtension) {
            super.setIndexedStateForFile(fileId, file, isProvidedByInfrastructureExtension);
            persistIndexedState(fileId, file.getFile());
        }

        private void persistIndexedState(int fileId, VirtualFile file) {
            try {
                myStubVersionMap.persistIndexedState(fileId, file);
            }
            catch (IOException e) {
                LOG.error(e);
            }
        }

        private void persistIndexedState(int fileId, FileType fileType) {
            try {
                myStubVersionMap.persistIndexedState(fileId, fileType);
            }
            catch (IOException e) {
                LOG.error(e);
            }
        }

        @Override
        public FileIndexingStateWithExplanation getIndexingStateForFile(int fileId, IndexedFile file) {
            FileIndexingStateWithExplanation indexingState = super.getIndexingStateForFile(fileId, file);
            if (indexingState.updateRequired()) {
                return indexingState;
            }

            try {
                return myStubVersionMap.isIndexed(fileId, file.getFile())
                    ? FileIndexingStateWithExplanation.upToDate()
                    : FileIndexingStateWithExplanation.outdated("stub version is not the current one");
            }
            catch (IOException e) {
                LOG.error(e);
                return FileIndexingStateWithExplanation.outdated("IOException while reading stub version");
            }
        }
    }
}
