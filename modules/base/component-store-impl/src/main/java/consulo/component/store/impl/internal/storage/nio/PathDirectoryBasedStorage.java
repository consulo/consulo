/*
 * Copyright 2013-2024 consulo.io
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
package consulo.component.store.impl.internal.storage.nio;

import consulo.application.Application;
import consulo.component.persist.StateSplitterEx;
import consulo.component.persist.Storage;
import consulo.component.store.impl.internal.DefaultStateSerializer;
import consulo.component.store.impl.internal.json.StateJsonBinder;
import consulo.component.store.impl.internal.json.StateJsonSerializerImpl;
import consulo.component.store.impl.internal.storage.*;
import consulo.component.store.internal.PathMacrosService;
import consulo.component.store.internal.StateStorageException;
import consulo.component.store.internal.TrackingPathMacroSubstitutor;
import consulo.disposer.Disposable;
import consulo.util.collection.SmartHashSet;
import consulo.util.interner.Interner;
import consulo.util.io.PathKt;
import consulo.util.jdom.JDOMUtil;
import consulo.util.jdom.interner.JDOMInterner;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.util.xml.serializer.WriteExternalException;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.SavingRequestor;
import consulo.virtualFileSystem.VirtualFile;
import consulo.util.io.FileAttributes;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.event.VFileCreateEvent;
import consulo.virtualFileSystem.event.VFileDeleteEvent;
import consulo.virtualFileSystem.event.VFileEvent;
import consulo.virtualFileSystem.event.VirtualFileEvent;
import consulo.virtualFileSystem.event.VirtualFileListener;
import consulo.virtualFileSystem.internal.VirtualFileTracker;
import org.jspecify.annotations.Nullable;
import org.jdom.Element;
import org.jdom.JDOMException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * @author VISTALL
 * @since 2024-08-11
 */
public class PathDirectoryBasedStorage extends StateStorageBase<DirectoryStorageData> {
    private final Path myDir;
    private final StateSplitterEx mySplitter;
    private final boolean myCollectVfsEvents;

    private DirectoryStorageData myStorageData;

    public PathDirectoryBasedStorage(@Nullable TrackingPathMacroSubstitutor pathMacroSubstitutor,
                                     Path dir,
                                     StateSplitterEx splitter,
                                     Disposable parentDisposable,
                                     final @Nullable StateStorageListener listener,
                                     boolean collectVfsEvents,
                                     PathMacrosService pathMacrosService) {
        super(pathMacroSubstitutor, pathMacrosService);

        myDir = dir;
        mySplitter = splitter;
        // VFS events are only kept in sync for the local file system - a file on a remote platform is not tracked by PersistentFS
        myCollectVfsEvents = collectVfsEvents && PathStorageUtil.isLocal(dir);

        if (myCollectVfsEvents && listener != null) {
            VirtualFileTracker virtualFileTracker = Application.get().getInstance(VirtualFileTracker.class);
            String url = LocalFileSystem.PROTOCOL_PREFIX + myDir.toAbsolutePath().toString().replace(myDir.getFileSystem().getSeparator(), "/");
            virtualFileTracker.addTracker(url, new VirtualFileListener() {
                @Override
                public void contentsChanged(VirtualFileEvent event) {
                    notifyIfNeed(event);
                }

                @Override
                public void fileDeleted(VirtualFileEvent event) {
                    notifyIfNeed(event);
                }

                @Override
                public void fileCreated(VirtualFileEvent event) {
                    notifyIfNeed(event);
                }

                private void notifyIfNeed(VirtualFileEvent event) {
                    VirtualFile file = event.getFile();
                    // storage directory will be removed if the only child was removed
                    if (file.isDirectory() || isStorageFileName(file.getName())) {
                        listener.storageFileChanged(event, PathDirectoryBasedStorage.this);
                    }
                }
            }, false, parentDisposable);
        }
    }

    // Append the event to the store's batch, so it is applied once, synchronously, after all writes. When no batch is
    // supplied (a direct save outside the store flow), apply it immediately and synchronously - never async, otherwise a
    // refresh could observe the stale VFS record before the event is fired.
    static void collect(@Nullable List<VFileEvent> events, VFileEvent event) {
        if (events != null) {
            events.add(event);
        }
        else {
            RefreshQueue.getInstance().processSingleEvent(event);
        }
    }

    @Override
    public void analyzeExternalChangesAndUpdateIfNeed(Set<String> result) {
        // todo reload only changed file, compute diff
        DirectoryStorageData oldData = myStorageData;
        DirectoryStorageData newData = loadState();
        myStorageData = newData;
        if (oldData == null) {
            result.addAll(newData.getComponentNames());
        }
        else {
            result.addAll(oldData.getComponentNames());
            result.addAll(newData.getComponentNames());
        }

        String jsonComponentName = newData.getJsonComponentName();
        if (jsonComponentName != null && !newData.getUnresolvedJson().isEmpty()) {
            result.add(jsonComponentName);
        }
    }

    @Override
    public @Nullable <S> S getState(Object component, String componentName, Class<S> stateClass) throws StateStorageException {
        resolveJson(getStorageData(), component, componentName);
        return super.getState(component, componentName, stateClass);
    }

    private void resolveJson(DirectoryStorageData data, Object component, String componentName) {
        Map<String, byte[]> unresolvedJson = data.getUnresolvedJson();
        if (unresolvedJson.isEmpty() || data.getJsonComponentName() != null && !componentName.equals(data.getJsonComponentName())) {
            return;
        }

        data.setJsonComponentName(componentName);
        Interner<String> interner = Interner.createStringInterner();
        for (Iterator<Map.Entry<String, byte[]>> iterator = unresolvedJson.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<String, byte[]> entry = iterator.next();
            Element state;
            try {
                state = mySplitter.readJson(component, expandPaths(entry.getValue()), StateJsonSerializerImpl.INSTANCE);
            }
            catch (Throwable e) {
                LOG.error("Unable to read " + myDir.resolve(entry.getKey()), e);
                continue;
            }

            if (state == null) {
                LOG.warn("Unable to read " + myDir.resolve(entry.getKey()) + ", left as is");
                continue;
            }

            JDOMInterner.internStringsInElement(state, interner);
            if (myPathMacroSubstitutor != null) {
                myPathMacroSubstitutor.expandPaths(state);
                myPathMacroSubstitutor.addUnknownMacros(componentName, myPathMacrosService.getMacroNames(state));
            }

            data.setState(componentName, entry.getKey(), state);
            iterator.remove();
        }
    }

    /**
     * Value by value: a path is not escaped when it is put into the text of the file.
     */
    private byte[] expandPaths(byte[] json) {
        TrackingPathMacroSubstitutor substitutor = myPathMacroSubstitutor;
        if (substitutor == null) {
            return json;
        }
        try {
            return StateJsonBinder.substituteStrings(
                json,
                text -> substitutePaths(text, substitutor::expandPath, substitutor::expandPaths)
            );
        }
        catch (IOException e) {
            // the splitter tells that it cannot be read
            return json;
        }
    }

    private static String substitutePaths(String text, UnaryOperator<String> textOperator, Consumer<Element> elementOperator) {
        if (!text.startsWith("<")) {
            return textOperator.apply(text);
        }
        // a part of the state may be xml, a path is a whole value in it
        try {
            Element element = JDOMUtil.load(new StringReader(text));
            Element substituted = element.clone();
            elementOperator.accept(substituted);
            return JDOMUtil.areElementsEqual(element, substituted) ? text : JDOMUtil.writeElement(substituted);
        }
        catch (IOException | JDOMException e) {
            return text;
        }
    }

    @Override
    protected @Nullable Element getStateAndArchive(DirectoryStorageData storageData, String componentName) {
        return storageData.getCompositeStateAndArchive(componentName, mySplitter);
    }

    
    private DirectoryStorageData loadState() {
        DirectoryStorageData storageData = new DirectoryStorageData();
        DirectoryStorageData oldData = myStorageData;
        if (oldData != null) {
            storageData.setJsonComponentName(oldData.getJsonComponentName());
        }
        loadFrom(storageData, myDir, myPathMacroSubstitutor);
        return storageData;
    }

    public void loadFrom(DirectoryStorageData data, Path dir, @Nullable TrackingPathMacroSubstitutor pathMacroSubstitutor) {
        if (!Files.exists(dir)) {
            return;
        }

        Interner<String> interner = Interner.createStringInterner();
        try {
            Files.walk(dir, 1).filter(PathDirectoryBasedStorage::isStorageFile).forEach(path -> {
                String fileName = path.getFileName().toString();
                if (StringUtil.endsWithIgnoreCase(fileName, StorageFormat.JSON_EXTENSION)) {
                    try {
                        data.addUnresolvedJson(fileName, Files.readAllBytes(path));
                    }
                    catch (IOException e) {
                        LOG.info("Unable to load state", e);
                        data.addUnreadableFile(fileName);
                    }
                    return;
                }

                if (Files.exists(dir.resolve(getJsonFileName(fileName)))) {
                    // left there after somebody else wrote the new one, which counts then
                    return;
                }

                try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    Element element = JDOMUtil.loadDocument(reader).getRootElement();
                    String name = StorageData.getComponentNameIfValid(element);
                    if (name == null) {
                        return;
                    }

                    if (!element.getName().equals(StorageData.COMPONENT)) {
                        LOG.error("Incorrect root tag name (" + element.getName() + ") in " + path);
                        return;
                    }

                    List<Element> elementChildren = element.getChildren();
                    if (elementChildren.isEmpty()) {
                        return;
                    }

                    Element state = elementChildren.get(0).detach();
                    JDOMInterner.internStringsInElement(state, interner);
                    if (pathMacroSubstitutor != null) {
                        pathMacroSubstitutor.expandPaths(state);
                        pathMacroSubstitutor.addUnknownMacros(name, myPathMacrosService.getMacroNames(state));
                    }

                    data.setState(name, path.getFileName().toString(), state);
                }
                catch (IOException | JDOMException e) {
                    LOG.info("Unable to load state", e);
                    data.addUnreadableFile(fileName);
                }
            });
        }
        catch (IOException e) {
            throw new StateStorageException(e);
        }
    }

    /**
     * @param fileName with the extension of an xml file
     */
    private static String getJsonFileName(String fileName) {
        return fileName.substring(0, fileName.length() - DirectoryStorageData.DEFAULT_EXT.length()) + StorageFormat.JSON_EXTENSION;
    }

    public static boolean isStorageFile(Path path) {
        return isStorageFileName(path.getFileName().toString());
    }

    // ignore system files like .DS_Store on Mac
    private static boolean isStorageFileName(String fileName) {
        return StringUtil.endsWithIgnoreCase(fileName, DirectoryStorageData.DEFAULT_EXT) ||
            StringUtil.endsWithIgnoreCase(fileName, StorageFormat.JSON_EXTENSION);
    }

    @Override
    
    protected DirectoryStorageData getStorageData(boolean reloadData) {
        if (myStorageData != null && !reloadData) {
            return myStorageData;
        }

        myStorageData = loadState();
        return myStorageData;
    }

    @Override
    public @Nullable ExternalizationSession startExternalization() {
        return checkIsSavingDisabled() ? null : new MySaveSession(this, getStorageData());
    }

    private static class MySaveSession implements VfsEventCollectingSaveSession, ExternalizationSession, SavingRequestor {
        private final PathDirectoryBasedStorage storage;
        private final DirectoryStorageData originalStorageData;
        private DirectoryStorageData copiedStorageData;

        private final Set<String> dirtyFileNames = new SmartHashSet<>();
        private final Set<String> removedFileNames = new SmartHashSet<>();
        private final Map<String, byte[]> jsonContents = new HashMap<>();

        private MySaveSession(PathDirectoryBasedStorage storage, DirectoryStorageData storageData) {
            this.storage = storage;
            originalStorageData = storageData;
        }

        @Override
        public void setState(Object component, String componentName, Object state, Storage storageSpec) {
            Element compositeState;
            try {
                compositeState = DefaultStateSerializer.serializeState(state, storageSpec);
            }
            catch (WriteExternalException e) {
                LOG.debug(e);
                return;
            }
            catch (Throwable e) {
                LOG.error("Unable to serialize " + componentName + " state", e);
                return;
            }

            Set<String> originalFileNames = originalStorageData.getFileNames(componentName);
            removedFileNames.addAll(originalFileNames);
            if (JDOMUtil.isEmpty(compositeState)) {
                doSetState(componentName, null, null);
            }
            else {
                List<Pair<Element, String>> subStates = storage.mySplitter.splitState(compositeState);
                Set<String> usedFileNames = new HashSet<>();
                for (Pair<Element, String> pair : subStates) {
                    usedFileNames.add(pair.second);
                }
                for (Pair<Element, String> pair : subStates) {
                    String fileName = getReadableFileName(pair.second, usedFileNames);
                    String jsonFileName = StringUtil.endsWithIgnoreCase(fileName, DirectoryStorageData.DEFAULT_EXT)
                        ? getJsonFileName(fileName)
                        : null;
                    byte[] json = jsonFileName == null ? null : writeJson(component, componentName, pair.first);
                    if (json != null) {
                        fileName = jsonFileName;
                        jsonContents.put(fileName, json);
                    }
                    else if (jsonFileName != null && originalFileNames.contains(jsonFileName)) {
                        LOG.error(storage.myDir.resolve(jsonFileName) + " cannot be written as json, left unchanged");
                        removedFileNames.remove(jsonFileName);
                        continue;
                    }
                    removedFileNames.remove(fileName);
                    doSetState(componentName, fileName, pair.first);
                }

                if (!removedFileNames.isEmpty()) {
                    for (String fileName : removedFileNames) {
                        doSetState(componentName, fileName, null);
                    }
                }
            }
        }

        /**
         * @return another name if there is a file which could not be read, it is not overwritten
         */
        private String getReadableFileName(String fileName, Set<String> usedFileNames) {
            if (!StringUtil.endsWithIgnoreCase(fileName, DirectoryStorageData.DEFAULT_EXT) || isReadable(fileName)) {
                return fileName;
            }
            String name = fileName.substring(0, fileName.length() - DirectoryStorageData.DEFAULT_EXT.length());
            for (int i = 2; ; i++) {
                String otherFileName = name + i + DirectoryStorageData.DEFAULT_EXT;
                if (isReadable(otherFileName) && usedFileNames.add(otherFileName)) {
                    return otherFileName;
                }
            }
        }

        private boolean isReadable(String fileName) {
            return !originalStorageData.isUnreadable(fileName) && !originalStorageData.isUnreadable(getJsonFileName(fileName));
        }

        private byte @Nullable [] writeJson(Object component, String componentName, Element subState) {
            Element collapsed = subState.clone();
            if (storage.myPathMacroSubstitutor != null) {
                storage.myPathMacroSubstitutor.collapsePaths(collapsed);
            }

            try {
                byte[] json = storage.mySplitter.writeJson(component, collapsed, StateJsonSerializerImpl.INSTANCE);
                TrackingPathMacroSubstitutor substitutor = storage.myPathMacroSubstitutor;
                if (json != null && substitutor != null) {
                    // the element may have had the json in one piece
                    json = StateJsonBinder.substituteStrings(
                        json,
                        text -> substitutePaths(text, substitutor::collapsePath, substitutor::collapsePaths)
                    );
                }
                return json == null ? null : StateJsonBinder.prettyPrint(json);
            }
            catch (Throwable e) {
                LOG.error("Unable to write " + componentName + " state as json", e);
                return null;
            }
        }

        private void doSetState(String componentName, @Nullable String fileName, @Nullable Element subState) {
            if (copiedStorageData == null) {
                copiedStorageData = DirectoryStorageData.setStateAndCloneIfNeed(componentName, fileName, subState, originalStorageData);
                if (copiedStorageData != null && fileName != null) {
                    dirtyFileNames.add(fileName);
                }
            }
            else if (copiedStorageData.setState(componentName, fileName, subState) != null && fileName != null) {
                dirtyFileNames.add(fileName);
            }
        }

        @Override
        public @Nullable SaveSession createSaveSession(boolean force) {
            return storage.checkIsSavingDisabled() || copiedStorageData == null ? null : this;
        }

        @Override
        public void save(boolean force, @Nullable List<VFileEvent> events) {
            Path dir = storage.myDir;
            if (copiedStorageData.isEmpty()) {
                if (Files.exists(dir)) {
                    try {
                        PathKt.delete(dir);
                    }
                    catch (IOException e) {
                        throw new StateStorageException(e);
                    }
                }
                storage.myStorageData = copiedStorageData;
                return;
            }

            try {
                Files.createDirectories(dir);
            }
            catch (IOException e) {
                throw new StateStorageException(e);
            }

            boolean saved = dirtyFileNames.isEmpty() || saveStates(dir);
            if (saved) {
                addReplacedFiles(dir);
            }
            else {
                // one of them may be all there is of what could not be written, the next save tries again
                removedFileNames.clear();
            }
            if (Files.exists(dir) && !removedFileNames.isEmpty()) {
                try {
                    deleteFiles(dir);
                }
                catch (IOException e) {
                    throw new StateStorageException(e);
                }
            }

            if (saved) {
                storage.myStorageData = copiedStorageData;
            }

            if (storage.myCollectVfsEvents) {
                collectVfsEvents(events);
            }
        }

        /**
         * An old file which was left beside a json one goes with it, else it would count again.
         */
        private void addReplacedFiles(Path dir) {
            Set<String> changedFileNames = new HashSet<>(dirtyFileNames);
            changedFileNames.addAll(removedFileNames);
            for (String fileName : changedFileNames) {
                if (StringUtil.endsWithIgnoreCase(fileName, StorageFormat.JSON_EXTENSION)) {
                    String oldFileName = fileName.substring(0, fileName.length() - StorageFormat.JSON_EXTENSION.length())
                        + DirectoryStorageData.DEFAULT_EXT;
                    if (!dirtyFileNames.contains(oldFileName) && Files.exists(dir.resolve(oldFileName))) {
                        removedFileNames.add(oldFileName);
                    }
                }
            }
        }

        // Keep the VFS in sync via explicit save-tagged events per changed/removed child (same as the file storage)
        private void collectVfsEvents(@Nullable List<VFileEvent> events) {
            LocalFileSystem lfs = LocalFileSystem.getInstance();
            VirtualFile dir = lfs.findFileByNioFile(storage.myDir);
            if (dir == null || !dir.isValid()) {
                // this save created the directory: one save-tagged event for it, its files are loaded with it - otherwise
                // the next refresh finds the directory and reports our own write as an external change
                VirtualFile parent = lfs.findFileByNioFile(storage.myDir.getParent());
                Path io = storage.myDir;
                if (parent != null && parent.isValid() && Files.isDirectory(io)) {
                    FileAttributes attributes = new FileAttributes(true, false, false, false, 0, PathStorageUtil.lastModified(io), true);
                    collect(events, new VFileCreateEvent(this, parent, io.getFileName().toString(), true, attributes, null, false, null));
                }
                return;
            }
            for (String fileName : dirtyFileNames) {
                Path childPath = storage.myDir.resolve(fileName);
                VirtualFile file = lfs.findFileByNioFile(childPath);
                if (file != null && file.isValid()) {
                    collect(events, new VFileContentChangeEvent(this, file, file.getModificationStamp(), -1, file.getTimeStamp(),
                        PathStorageUtil.lastModified(childPath), file.getLength(), PathStorageUtil.length(childPath), false));
                }
                else if (dir != null && dir.isValid() && Files.exists(childPath)) {
                    FileAttributes attributes = new FileAttributes(false, false, false, false, PathStorageUtil.length(childPath),
                        PathStorageUtil.lastModified(childPath), true);
                    collect(events, new VFileCreateEvent(this, dir, fileName, false, attributes, null, false, null));
                }
            }
            for (String fileName : removedFileNames) {
                Path childPath = storage.myDir.resolve(fileName);
                VirtualFile file = lfs.findFileByNioFile(childPath);
                if (file != null && file.isValid()) {
                    collect(events, new VFileDeleteEvent(this, file, false));
                }
            }
        }

        /**
         * @return {@code false} if one of the files could not be written
         */
        private boolean saveStates(Path dir) {
            Element storeElement = new Element(StorageData.COMPONENT);
            AtomicBoolean saved = new AtomicBoolean(true);

            for (String componentName : copiedStorageData.getComponentNames()) {
                copiedStorageData.processComponent(componentName, (fileName, state) -> {
                    if (!dirtyFileNames.contains(fileName)) {
                        return;
                    }

                    byte[] json = jsonContents.get(fileName);
                    if (json != null) {
                        try {
                            Files.createDirectories(dir);
                            PathStorageUtil.writeFile(dir.resolve(fileName), json, null);
                        }
                        catch (IOException e) {
                            saved.set(false);
                            LOG.error(e);
                        }
                        return;
                    }

                    Element element = copiedStorageData.stateToElement(fileName, state);
                    if (storage.myPathMacroSubstitutor != null) {
                        storage.myPathMacroSubstitutor.collapsePaths(element);
                    }

                    try {
                        storeElement.setAttribute(StorageData.NAME, componentName);
                        storeElement.addContent(element);

                        Path childFile = dir.resolve(fileName);
                        Files.createDirectories(dir);
                        byte[] byteOut = StorageUtil.writeToBytes(storeElement, "\n");
                        PathStorageUtil.writeFile(childFile, byteOut, null);
                    }
                    catch (IOException e) {
                        saved.set(false);
                        LOG.error(e);
                    }
                    finally {
                        element.detach();
                    }
                });
            }
            return saved.get();
        }

        private void deleteFiles(Path dir) throws IOException {
            Files.walk(dir, 1).forEach(path -> {
                if (removedFileNames.contains(path.getFileName().toString())) {
                    try {
                        PathKt.delete(path);
                    }
                    catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                }
            });
        }
    }
}
