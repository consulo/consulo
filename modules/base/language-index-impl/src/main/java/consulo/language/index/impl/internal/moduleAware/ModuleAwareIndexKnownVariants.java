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
package consulo.language.index.impl.internal.moduleAware;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.index.io.EnumeratorIntegerDescriptor;
import consulo.index.io.KeyDescriptor;
import consulo.index.io.PersistentEnumerator;
import consulo.index.io.PersistentHashMap;
import consulo.index.io.data.DataExternalizer;
import consulo.index.io.data.DataInputOutputUtil;
import consulo.index.io.data.IOUtil;
import consulo.logging.Logger;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The variants a file of a library was last indexed under, primary first, each with the project it is of.
 * <p>
 * The index of a file is one for the whole application, but its variants come from the project which indexes it. A
 * header reached by two projects configured differently - every system header once two C/C++ projects are imported -
 * would lose one project's variant whenever the other indexed it, and each project would find the other's record
 * "drifted" and reindex it again. Remembering the variants lets the next indexing keep them next to its own: each
 * project's variant is built once, and switching projects reindexes nothing.
 * <p>
 * Only the variants of <i>other</i> projects are kept: when a project's own options change, its old variant is
 * replaced, not added - otherwise every reimport which moves a define or an include path would index each library
 * file under one more variant. A payload - for C/C++ every define and include path of a module, tens of kilobytes for
 * an Unreal engine - is the same for thousands of files, so it is stored once and the files refer to it by id.
 */
@ServiceAPI(ComponentScope.APPLICATION)
@ServiceImpl
@Singleton
public final class ModuleAwareIndexKnownVariants implements Disposable {
    private static final Logger LOG = Logger.getInstance(ModuleAwareIndexKnownVariants.class);
    private static final String DIR_NAME = "module-aware-index-known-variants";
    /**
     * Variants with their payloads inline, of every project alike - replaced by {@link #FILE_NAME} and
     * {@link #PAYLOADS_FILE_NAME}; deleted on open.
     */
    private static final String LEGACY_FILE_NAME = "variants.dat";
    private static final String FILE_NAME = "known.dat";
    private static final String PAYLOADS_FILE_NAME = "payloads.dat";

    /**
     * A remembered variant: the project it is of ({@link consulo.project.Project#getLocationHash()}) and its options.
     */
    public record Known(String owner, VariantDescriptor descriptor) {
    }

    private record StoredOption(String providerId, OptionsMeta.VariantTag tag, int payloadId) {
    }

    private record StoredVariant(String owner, List<StoredOption> options, String displayName) {
    }

    private static final DataExternalizer<List<StoredVariant>> EXTERNALIZER = new DataExternalizer<>() {
        @Override
        public void save(DataOutput out, List<StoredVariant> value) throws IOException {
            DataInputOutputUtil.writeINT(out, value.size());
            for (StoredVariant variant : value) {
                IOUtil.writeUTF(out, variant.owner());
                DataInputOutputUtil.writeINT(out, variant.options().size());
                for (StoredOption option : variant.options()) {
                    IOUtil.writeUTF(out, option.providerId());
                    DataInputOutputUtil.writeINT(out, option.tag().ordinal());
                    DataInputOutputUtil.writeINT(out, option.payloadId());
                }
                IOUtil.writeUTF(out, variant.displayName());
            }
        }

        @Override
        public List<StoredVariant> read(DataInput in) throws IOException {
            OptionsMeta.VariantTag[] tags = OptionsMeta.VariantTag.values();
            int count = DataInputOutputUtil.readINT(in);
            List<StoredVariant> variants = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String owner = IOUtil.readUTF(in);
                int optionCount = DataInputOutputUtil.readINT(in);
                List<StoredOption> options = new ArrayList<>(optionCount);
                for (int k = 0; k < optionCount; k++) {
                    String providerId = IOUtil.readUTF(in);
                    int ordinal = DataInputOutputUtil.readINT(in);
                    if (ordinal < 0 || ordinal >= tags.length) {
                        throw new IOException("Unknown VariantTag ordinal: " + ordinal);
                    }
                    options.add(new StoredOption(providerId, tags[ordinal], DataInputOutputUtil.readINT(in)));
                }
                variants.add(new StoredVariant(owner, List.copyOf(options), IOUtil.readUTF(in)));
            }
            return variants;
        }
    };

    private static final KeyDescriptor<byte[]> PAYLOAD_DESCRIPTOR = new KeyDescriptor<>() {
        @Override
        public void save(DataOutput out, byte[] value) throws IOException {
            DataInputOutputUtil.writeINT(out, value.length);
            out.write(value);
        }

        @Override
        public byte[] read(DataInput in) throws IOException {
            byte[] value = new byte[DataInputOutputUtil.readINT(in)];
            in.readFully(value);
            return value;
        }

        @Override
        public int hashCode(byte[] value) {
            return Arrays.hashCode(value);
        }

        @Override
        public boolean equals(byte[] first, byte[] second) {
            return Arrays.equals(first, second);
        }
    };

    public static ModuleAwareIndexKnownVariants getInstance() {
        return Application.get().getInstance(ModuleAwareIndexKnownVariants.class);
    }

    private final @Nullable PersistentHashMap<Integer, List<StoredVariant>> myStorage;
    private final @Nullable PersistentEnumerator<byte[]> myPayloads;
    /**
     * Payloads by id: few distinct ones, read for every library file indexed - decoded once and shared.
     */
    private final Map<Integer, byte[]> myPayloadCache = new ConcurrentHashMap<>();

    public ModuleAwareIndexKnownVariants() {
        PersistentEnumerator<byte[]> payloads = null;
        PersistentHashMap<Integer, List<StoredVariant>> storage = null;
        try {
            IOUtil.deleteAllFilesStartingWith(ModuleAwareIndexStorages.cacheFile(DIR_NAME, LEGACY_FILE_NAME));
            File payloadsFile = ModuleAwareIndexStorages.cacheFile(DIR_NAME, PAYLOADS_FILE_NAME);
            File file = ModuleAwareIndexStorages.cacheFile(DIR_NAME, FILE_NAME);
            payloads = IOUtil.openCleanOrResetBroken(() -> new PersistentEnumerator<>(payloadsFile.toPath(), PAYLOAD_DESCRIPTOR, 1024), () -> {
                // the variants refer to the payloads by id: both go together
                IOUtil.deleteAllFilesStartingWith(payloadsFile);
                IOUtil.deleteAllFilesStartingWith(file);
            });
            storage = ModuleAwareIndexStorages.open(file, () -> new PersistentHashMap<>(file.toPath(), EnumeratorIntegerDescriptor.INSTANCE, EXTERNALIZER));
        }
        catch (IOException e) {
            LOG.error("Failed to open " + DIR_NAME + " storage; files reached by several projects will be reindexed on switches", e);
            closeQuietly(payloads);
            payloads = null;
            storage = null;
        }
        myPayloads = payloads;
        myStorage = storage;
    }

    /**
     * Every variant remembered for {@code fileId}, of every project.
     */
    public List<Known> get(int fileId) {
        if (myStorage == null || myPayloads == null) {
            return List.of();
        }
        try {
            List<StoredVariant> stored = myStorage.get(fileId);
            if (stored == null || stored.isEmpty()) {
                return List.of();
            }
            List<Known> result = new ArrayList<>(stored.size());
            for (StoredVariant variant : stored) {
                List<VariantDescriptor.ProviderOption> options = new ArrayList<>(variant.options().size());
                for (StoredOption option : variant.options()) {
                    options.add(new VariantDescriptor.ProviderOption(option.providerId(), option.tag(), payloadOf(option.payloadId())));
                }
                result.add(new Known(variant.owner(), new VariantDescriptor(options, variant.displayName())));
            }
            return result;
        }
        catch (IOException e) {
            LOG.warn("Failed to read the known variants of fileId=" + fileId, e);
            return List.of();
        }
    }

    /**
     * Remembers what {@code fileId} was just indexed under by {@code owner}: the variants it took from other projects
     * stay theirs, every other one is {@code owner}'s - its earlier variants, which were not indexed again, are gone.
     */
    public void put(int fileId, String owner, List<VariantDescriptor> indexed) {
        if (myStorage == null || myPayloads == null) {
            return;
        }
        try {
            List<Known> previous = get(fileId);
            List<StoredVariant> result = new ArrayList<>(indexed.size());
            for (VariantDescriptor descriptor : indexed) {
                result.add(store(ownerOf(previous, owner, descriptor), descriptor));
            }
            myStorage.put(fileId, result);
        }
        catch (IOException e) {
            LOG.warn("Failed to store the known variants of fileId=" + fileId, e);
        }
    }

    /**
     * The project a just indexed variant is of: the other project it was remembered for, else the indexing one.
     */
    private static String ownerOf(List<Known> previous, String owner, VariantDescriptor descriptor) {
        for (Known known : previous) {
            if (!known.owner().equals(owner) && known.descriptor().options().equals(descriptor.options())) {
                return known.owner();
            }
        }
        return owner;
    }

    private StoredVariant store(String owner, VariantDescriptor descriptor) throws IOException {
        List<StoredOption> options = new ArrayList<>(descriptor.options().size());
        for (VariantDescriptor.ProviderOption option : descriptor.options()) {
            options.add(new StoredOption(option.providerId(), option.tag(), payloadIdOf(option.payload())));
        }
        return new StoredVariant(owner, List.copyOf(options), descriptor.displayName());
    }

    private int payloadIdOf(byte[] payload) throws IOException {
        assert myPayloads != null;
        int id = myPayloads.enumerate(payload);
        myPayloadCache.putIfAbsent(id, payload);
        return id;
    }

    private byte[] payloadOf(int id) throws IOException {
        byte[] cached = myPayloadCache.get(id);
        if (cached != null) {
            return cached;
        }
        assert myPayloads != null;
        byte[] payload = myPayloads.valueOf(id);
        if (payload == null) {
            throw new IOException("No payload " + id);
        }
        byte[] previous = myPayloadCache.putIfAbsent(id, payload);
        return previous == null ? payload : previous;
    }

    /**
     * How many distinct payloads are stored - one per distinct options, however many files share them.
     */
    public int getPayloadCount() {
        if (myPayloads == null) {
            return 0;
        }
        try {
            return myPayloads.getAllDataObjects(null).size();
        }
        catch (IOException e) {
            LOG.warn("Failed to count " + DIR_NAME + " payloads", e);
            return 0;
        }
    }

    public void flush() {
        if (myStorage != null) {
            myStorage.force();
        }
        if (myPayloads != null) {
            myPayloads.force();
        }
    }

    @Override
    public void dispose() {
        if (myStorage != null) {
            try {
                myStorage.close();
            }
            catch (IOException e) {
                LOG.warn("Failed to close " + DIR_NAME + " storage", e);
            }
        }
        closeQuietly(myPayloads);
    }

    private static void closeQuietly(@Nullable PersistentEnumerator<byte[]> payloads) {
        if (payloads == null) {
            return;
        }
        try {
            payloads.close();
        }
        catch (IOException e) {
            LOG.warn("Failed to close " + DIR_NAME + " payloads", e);
        }
    }
}
