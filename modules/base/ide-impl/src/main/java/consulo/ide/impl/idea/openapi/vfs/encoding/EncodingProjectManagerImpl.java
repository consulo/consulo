// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.openapi.vfs.encoding;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.WriteAction;
import consulo.application.progress.ProgressManager;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.util.ModificationTracker;
import consulo.component.util.SimpleModificationTracker;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.impl.internal.FileDocumentManagerImpl;
import consulo.ide.localize.IdeLocalize;
import consulo.language.internal.InternalStdFileTypes;
import consulo.localize.LocalizeValue;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Lists;
import consulo.util.collection.Maps;
import consulo.util.io.CharsetToolkit;
import consulo.util.io.FileUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.impl.internal.encoding.BaseApplicationEncodingManager;
import consulo.virtualFileSystem.encoding.ApplicationEncodingManager;
import consulo.virtualFileSystem.encoding.EncodingProjectManager;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import consulo.virtualFileSystem.internal.InternalNewVirtualFile;
import consulo.virtualFileSystem.pointer.LightFilePointer;
import consulo.virtualFileSystem.pointer.VirtualFilePointer;
import consulo.virtualFileSystem.pointer.VirtualFilePointerManager;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import consulo.virtualFileSystem.util.VirtualFileVisitor;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Singleton
@ServiceImpl(profiles = ComponentProfiles.PRODUCTION)
@State(name = "Encoding", storages = @Storage("encodings.xml"))
public final class EncodingProjectManagerImpl implements EncodingProjectManager, PersistentStateComponent<EncodingProjectManagerState>, Disposable {
    private static final String PROJECT_URL = "PROJECT";
    private final Project myProject;
    private final EncodingManagerImpl myIdeEncodingManager;
    private boolean myNative2AsciiForPropertiesFiles;
    private Charset myDefaultCharsetForPropertiesFiles;
    private @Nullable Charset myDefaultConsoleCharset;
    private final SimpleModificationTracker myModificationTracker = new SimpleModificationTracker();
    private BOMForNewUTF8Files myBomForNewUtf8Files = BOMForNewUTF8Files.NEVER;
    private final Map<VirtualFilePointer, Charset> myMapping = Maps.newConcurrentHashMap(new HashingStrategy<VirtualFilePointer>() {
        @Override
        public int hashCode(VirtualFilePointer pointer) {
            // TODO !! hashCode is unstable - VirtualFilePointer URL can change
            return FileUtil.PATH_HASHING_STRATEGY.hashCode(pointer.getUrl());
        }

        @Override
        public boolean equals(VirtualFilePointer o1, VirtualFilePointer o2) {
            return FileUtil.PATH_HASHING_STRATEGY.equals(o1.getUrl(), o2.getUrl());
        }
    });
    private volatile Charset myProjectCharset;

    @Inject
    public EncodingProjectManagerImpl(Project project, ApplicationEncodingManager applicationEncodingManager) {
        myProject = project;
        myIdeEncodingManager = (EncodingManagerImpl) applicationEncodingManager;
    }

    @Override
    public void dispose() {
    }

    @Override
    public EncodingProjectManagerState getState() {
        EncodingProjectManagerState state = new EncodingProjectManagerState();

        if (!myMapping.isEmpty()) {
            List<Map.Entry<VirtualFilePointer, Charset>> mappings = new ArrayList<>(myMapping.entrySet());
            Lists.quickSort(mappings, Comparator.comparing(e -> e.getKey().getUrl()));
            for (Map.Entry<VirtualFilePointer, Charset> mapping : mappings) {
                state.files.add(newFileState(mapping.getKey().getUrl(), mapping.getValue()));
            }
        }
        if (myProjectCharset != null) {
            state.files.add(newFileState(PROJECT_URL, myProjectCharset));
        }

        state.native2AsciiForPropertiesFiles = myNative2AsciiForPropertiesFiles;

        if (myDefaultCharsetForPropertiesFiles != null) {
            state.defaultCharsetForPropertiesFiles = myDefaultCharsetForPropertiesFiles.name();
        }
        if (myDefaultConsoleCharset != null) {
            state.defaultCharsetForConsole = myDefaultConsoleCharset.name();
        }
        if (myBomForNewUtf8Files != BOMForNewUTF8Files.NEVER) {
            state.addBOMForNewFiles = myBomForNewUtf8Files.name();
        }

        return state;
    }

    private static EncodingFileState newFileState(String url, Charset charset) {
        EncodingFileState fileState = new EncodingFileState();
        fileState.url = url;
        fileState.charset = charset.name();
        return fileState;
    }

    @Override
    public void loadState(EncodingProjectManagerState state) {
        myMapping.clear();
        if (!state.files.isEmpty()) {
            Map<VirtualFilePointer, Charset> mapping = new HashMap<>();
            for (EncodingFileState fileState : state.files) {
                String url = fileState.url;
                Charset charset = CharsetToolkit.forName(fileState.charset);
                if (charset == null) {
                    continue;
                }

                if (PROJECT_URL.equals(url)) {
                    myProjectCharset = charset;
                }
                else if (url != null) {
                    VirtualFilePointer file = VirtualFilePointerManager.getInstance().create(url, this, null);
                    mapping.put(file, charset);
                }
            }
            myMapping.putAll(mapping);
        }

        myNative2AsciiForPropertiesFiles = state.native2AsciiForPropertiesFiles;
        myDefaultCharsetForPropertiesFiles = CharsetToolkit.forName(state.defaultCharsetForPropertiesFiles);
        myDefaultConsoleCharset = CharsetToolkit.forName(state.defaultCharsetForConsole);
        myBomForNewUtf8Files = BOMForNewUTF8Files.getByNameOrDefault(state.addBOMForNewFiles);

        myModificationTracker.incModificationCount();
    }

    void reloadAlreadyLoadedDocuments() {
        if (myMapping.isEmpty()) {
            return;
        }

        FileDocumentManagerImpl fileDocumentManager = (FileDocumentManagerImpl) FileDocumentManager.getInstance();
        for (VirtualFilePointer pointer : myMapping.keySet()) {
            VirtualFile file = pointer.getFile();
            Document cachedDocument = file == null ? null : fileDocumentManager.getCachedDocument(file);
            if (cachedDocument != null) {
                // reload document in the right encoding if someone sneaky (you, BreakpointManager) managed to load the document before project opened
                reload(file, myProject, fileDocumentManager);
            }
        }
    }

    @Override
    public @Nullable Charset getEncoding(@Nullable VirtualFile virtualFile, boolean useParentDefaults) {
        VirtualFile parent = virtualFile;
        while (parent != null) {
            Charset charset = myMapping.get(new LightFilePointer(parent.getUrl()));
            if (charset != null || !useParentDefaults) {
                return charset;
            }
            parent = parent.getParent();
        }

        return getDefaultCharset();
    }

    @Override
    
    public ModificationTracker getModificationTracker() {
        return myModificationTracker;
    }

    @Override
    public void setEncoding(@Nullable VirtualFile virtualFileOrDir, @Nullable Charset charset) {
        Charset oldCharset;

        if (virtualFileOrDir == null) {
            oldCharset = myProjectCharset;
            myProjectCharset = charset;
        }
        else {
            VirtualFilePointer pointer = VirtualFilePointerManager.getInstance().create(virtualFileOrDir, this, null);
            if (charset == null) {
                oldCharset = myMapping.remove(pointer);
            }
            else {
                oldCharset = myMapping.put(pointer, charset);
            }
        }

        if (!Comparing.equal(oldCharset, charset) || virtualFileOrDir != null && !Comparing.equal(virtualFileOrDir.getCharset(), charset)) {
            myModificationTracker.incModificationCount();
            if (virtualFileOrDir != null) {
                virtualFileOrDir.setCharset(virtualFileOrDir.getBOM() == null ? charset : null);
            }
            reloadAllFilesUnder(virtualFileOrDir);
        }
    }

    @Override
    public void setEncodingOnSave(VirtualFile file, Charset charset) {
        // what is found out from the content has not to be remembered
        if (!StandardCharsets.UTF_8.equals(charset) || getEncoding(file, false) != null) {
            VirtualFilePointer pointer = VirtualFilePointerManager.getInstance().create(file, this, null);
            if (!charset.equals(myMapping.put(pointer, charset))) {
                myModificationTracker.incModificationCount();
            }
        }
        file.setCharset(charset);
    }

    private static void clearAndReload(VirtualFile virtualFileOrDir, Project project) {
        virtualFileOrDir.setCharset(null);
        reload(virtualFileOrDir, project, (FileDocumentManagerImpl) FileDocumentManager.getInstance());
    }

    private static void reload(
        VirtualFile virtualFile,
        Project project,
        FileDocumentManagerImpl documentManager
    ) {
        WriteAction.runLater(() -> ProjectLocator.computeWithPreferredProject(
            virtualFile,
            project,
            () -> {
                documentManager.contentsChanged(new VFileContentChangeEvent(null, virtualFile, 0, 0, false));
                return null;
            }
        ));
    }

    @Override
    
    public Collection<Charset> getFavorites() {
        Set<Charset> result = BaseApplicationEncodingManager.widelyKnownCharsets();
        result.addAll(myMapping.values());
        result.add(getDefaultCharset());
        return result;
    }

    
    /**
     * @return readonly map of current mappings. to modify mappings use {@link #setMapping(Map)}
     */
    @Override
    
    public Map<? extends VirtualFile, ? extends Charset> getAllMappings() {
        return myMapping.entrySet().stream().map(e -> Pair.create(e.getKey().getFile(), e.getValue())).filter(e -> e.getFirst() != null)
            .collect(Collectors.toMap(p -> p.getFirst(), p -> p.getSecond(), (c1, c2) -> c1));
    }

    @RequiredUIAccess
    @Override
    public void setMapping(Map<? extends VirtualFile, ? extends Charset> mapping) {
        setMapping(mapping, Map.of());
    }

    /**
     * @param answers what to do with the files whose content does not fit the new encoding. A file without an answer keeps its encoding.
     */
    @RequiredUIAccess
    void setMapping(
        Map<? extends VirtualFile, ? extends Charset> mapping,
        Map<VirtualFile, IncompatibleEncodingQuestion.Answer> answers
    ) {
        Application app = myProject.getApplication();
        app.assertIsDispatchThread();
        FileDocumentManager.getInstance().saveAllDocuments();  // consider all files as unmodified
        Map<VirtualFilePointer, Charset> newMap = new HashMap<>(mapping.size());
        Map<VirtualFilePointer, Charset> oldMap = new HashMap<>(myMapping);

        // ChangeFileEncodingAction should not start progress "reload files..."
        suppressReloadDuring(() -> {
            ProjectFileIndex fileIndex = ProjectRootManager.getInstance(myProject).getFileIndex();
            for (Map.Entry<? extends VirtualFile, ? extends Charset> entry : mapping.entrySet()) {
                VirtualFile virtualFile = entry.getKey();
                Charset charset = entry.getValue();
                if (charset == null) {
                    throw new IllegalArgumentException("Null charset for " + virtualFile + "; mapping: " + mapping);
                }
                if (virtualFile == null) {
                    myProjectCharset = charset;
                }
                else {
                    if (!fileIndex.isInContent(virtualFile)) {
                        continue;
                    }
                    VirtualFilePointer pointer = VirtualFilePointerManager.getInstance().create(virtualFile, this, null);

                    if (!virtualFile.isDirectory() && !Objects.equals(charset, oldMap.get(pointer))) {
                        Document document;
                        byte[] bytes;
                        try {
                            document = FileDocumentManager.getInstance().getDocument(virtualFile);
                            if (document == null) {
                                throw new IOException();
                            }
                            bytes = virtualFile.contentsToByteArray();
                        }
                        catch (IOException e) {
                            continue;
                        }
                        // the content is converted before the encodings of the directories change, as that reloads the documents
                        IncompatibleEncodingQuestion.Answer answer = answers.get(virtualFile);
                        if (EncodingUtil.isAbsolutelySafe(virtualFile, document.getText(), bytes, charset)) {
                            ChangeFileEncodingAction.setEncoding(app, myProject, virtualFile, charset);
                        }
                        else if (answer != null && answer != IncompatibleEncodingQuestion.Answer.CANCEL) {
                            ChangeFileEncodingAction.changeTo(app, myProject, document, null, virtualFile, charset, answer);
                        }
                        else {
                            Charset oldCharset = oldMap.get(pointer);
                            if (oldCharset != null) {
                                newMap.put(pointer, oldCharset);
                            }
                            continue;
                        }
                    }
                    newMap.put(pointer, charset);
                }
            }
        });

        updateMapping(newMap);
    }

    /**
     * @return readonly map of current mappings. to modify mappings use {@link #setPointerMapping(Map)}
     */
    @Override
    public Map<? extends VirtualFilePointer, ? extends Charset> getAllPointersMappings() {
        return Collections.unmodifiableMap(myMapping);
    }

    /**
     * Applies a whole mapping at once. Every caller that has more than one directory to configure must use this rather
     * than a {@link #setEncoding} per directory: that one starts a modal reload each time, and a modal progress pumps
     * the event queue, so a second queued call re-enters this code on the EDT and nests another progress.
     */
    @RequiredUIAccess
    @Override
    public void setPointerMapping(Map<? extends VirtualFilePointer, ? extends Charset> mapping) {
        myProject.getApplication().assertIsDispatchThread();
        FileDocumentManager.getInstance().saveAllDocuments();  // consider all files as unmodified
        Map<VirtualFilePointer, Charset> newMap = new HashMap<>(mapping.size());

        // ChangeFileEncodingAction should not start progress "reload files..."
        suppressReloadDuring(() -> {
            ProjectFileIndex fileIndex = ProjectRootManager.getInstance(myProject).getFileIndex();
            for (Map.Entry<? extends VirtualFilePointer, ? extends Charset> entry : mapping.entrySet()) {
                VirtualFilePointer filePointer = entry.getKey();
                Charset charset = entry.getValue();
                if (charset == null) {
                    throw new IllegalArgumentException("Null charset for " + filePointer + "; mapping: " + mapping);
                }
                if (filePointer == null) {
                    myProjectCharset = charset;
                }
                else {
                    VirtualFile virtualFile = filePointer.getFile();
                    if (virtualFile != null && !fileIndex.isInContent(virtualFile)) {
                        continue;
                    }
                    newMap.put(filePointer, charset);
                }
            }
        });

        updateMapping(newMap);
    }

    private void updateMapping(Map<VirtualFilePointer, Charset> newMap) {
        Map<VirtualFilePointer, Charset> oldMap = new HashMap<>(myMapping);
        myMapping.clear();
        myMapping.putAll(newMap);

        Set<VirtualFilePointer> changed = new HashSet<>(oldMap.keySet());
        for (Map.Entry<VirtualFilePointer, Charset> entry : newMap.entrySet()) {
            VirtualFilePointer file = entry.getKey();
            Charset charset = entry.getValue();
            Charset oldCharset = oldMap.get(file);
            if (Comparing.equal(oldCharset, charset)) {
                changed.remove(file);
            }
        }

        Set<VirtualFilePointer> added = new HashSet<>(newMap.keySet());
        added.removeAll(oldMap.keySet());

        Set<VirtualFilePointer> removed = new HashSet<>(oldMap.keySet());
        removed.removeAll(newMap.keySet());

        changed.addAll(added);
        changed.addAll(removed);
        changed.remove(null);

        if (!changed.isEmpty()) {
            Predicate<VirtualFile> reloadProcessor = createChangeCharsetProcessor(myProject);
            tryStartReloadWithProgress(() -> {
                Set<VirtualFile> processed = new HashSet<>();
                next:
                for (VirtualFilePointer changedFilePointer : changed) {
                    VirtualFile changedFile = changedFilePointer.getFile();
                    if (changedFile == null) {
                        continue;
                    }
                    for (VirtualFile processedFile : processed) {
                        if (VirtualFileUtil.isAncestor(processedFile, changedFile, false)) {
                            continue next;
                        }
                    }
                    processSubFiles(changedFile, reloadProcessor);
                    processed.add(changedFile);
                }
            });
        }

        myModificationTracker.incModificationCount();
    }

    
    private static Predicate<VirtualFile> createChangeCharsetProcessor(Project project) {
        return file -> {
            if (file.isDirectory()) {
                return true;
            }
            if (!(file instanceof InternalNewVirtualFile)) {
                return false;
            }
            Document cachedDocument = FileDocumentManager.getInstance().getCachedDocument(file);
            if (cachedDocument == null) {
                if (file.isCharsetSet()) {
                    file.setCharset(null, null, false);
                }
                return true;
            }
            ProgressManager.progress(IdeLocalize.progressTextReloadingFiles(), LocalizeValue.of(file.getPresentableUrl()));
            project.getUIAccess().give(() -> clearAndReload(file, project));
            return true;
        };
    }

    /**
     * @param file      null means all in the project
     * @param processor
     * @return
     */
    private boolean processSubFiles(@Nullable VirtualFile file, Predicate<? super VirtualFile> processor) {
        if (file == null) {
            for (VirtualFile virtualFile : ProjectRootManager.getInstance(myProject).getContentRoots()) {
                if (!processSubFiles(virtualFile, processor)) {
                    return false;
                }
            }
            return true;
        }

        return VirtualFileVisitor.CONTINUE == VirtualFileUtil.visitChildrenRecursively(file, new VirtualFileVisitor<Void>() {
            @Override
            public boolean visitFile(VirtualFile file) {
                return processor.test(file);
            }
        });
    }

    //retrieves encoding for the Project node
    @Override
    
    public Charset getDefaultCharset() {
        Charset charset = myProjectCharset;
        // if the project charset was not specified, use the IDE encoding, save this back
        return charset == null ? myIdeEncodingManager.getDefaultCharset() : charset;
    }

    public @Nullable Charset getConfiguredDefaultCharset() {
        return myProjectCharset;
    }

    private static final ThreadLocal<Boolean> SUPPRESS_RELOAD = new ThreadLocal<>();

    static void suppressReloadDuring(Runnable action) {
        Boolean old = SUPPRESS_RELOAD.get();
        try {
            SUPPRESS_RELOAD.set(Boolean.TRUE);
            action.run();
        }
        finally {
            SUPPRESS_RELOAD.set(old);
        }
    }

    private void tryStartReloadWithProgress(Runnable reloadAction) {
        Boolean suppress = SUPPRESS_RELOAD.get();
        if (Objects.equals(suppress, Boolean.TRUE)) {
            return;
        }
        FileDocumentManager.getInstance().saveAllDocuments();  // consider all files as unmodified
        ProgressManager.getInstance().runProcessWithProgressSynchronously(
            () -> suppressReloadDuring(reloadAction),
            IdeLocalize.progressTitleReloadFiles().get(),
            false,
            myProject
        );
    }

    private void reloadAllFilesUnder(@Nullable VirtualFile root) {
        tryStartReloadWithProgress(() -> processSubFiles(root, file -> {
            if (!(file instanceof InternalNewVirtualFile)) {
                return true;
            }
            Document cachedDocument = FileDocumentManager.getInstance().getCachedDocument(file);
            if (cachedDocument != null) {
                ProgressManager.progress(IdeLocalize.progressTextReloadingFile(), LocalizeValue.of(file.getPresentableUrl()));
                reload(file, myProject, (FileDocumentManagerImpl) FileDocumentManager.getInstance());
            }
            // for not loaded files deep under project, reset encoding to give them chance re-detect the right one later
            else if (file.isCharsetSet() && !file.equals(root)) {
                file.setCharset(null);
            }
            return true;
        }));
    }

    @Override
    public boolean isNative2Ascii(VirtualFile virtualFile) {
        return FileTypeRegistry.getInstance()
            .isFileOfType(virtualFile, InternalStdFileTypes.PROPERTIES) && myNative2AsciiForPropertiesFiles;
    }

    @Override
    public boolean isNative2AsciiForPropertiesFiles() {
        return myNative2AsciiForPropertiesFiles;
    }

    @Override
    public void setNative2AsciiForPropertiesFiles(VirtualFile virtualFile, boolean native2Ascii) {
        if (myNative2AsciiForPropertiesFiles != native2Ascii) {
            myNative2AsciiForPropertiesFiles = native2Ascii;
            EncodingManagerImpl.firePropertyChange(null, PROP_NATIVE2ASCII_SWITCH, !native2Ascii, native2Ascii, myProject);
        }
    }

    // empty means system default
    @Override
    public String getDefaultCharsetName() {
        Charset charset = getEncoding(null, false);
        return charset == null ? "" : charset.name();
    }

    @Override
    public void setDefaultCharsetName(String name) {
        setEncoding(null, name.isEmpty() ? null : CharsetToolkit.forName(name));
    }

    @Override
    public @Nullable Charset getDefaultCharsetForPropertiesFiles(@Nullable VirtualFile virtualFile) {
        return myDefaultCharsetForPropertiesFiles;
    }

    @Override
    public void setDefaultCharsetForPropertiesFiles(@Nullable VirtualFile virtualFile, @Nullable Charset charset) {
        Charset old = myDefaultCharsetForPropertiesFiles;
        if (!Comparing.equal(old, charset)) {
            myDefaultCharsetForPropertiesFiles = charset;
            EncodingManagerImpl.firePropertyChange(null, PROP_PROPERTIES_FILES_ENCODING, old, charset, myProject);
        }
    }

    @Override
    
    public Charset getDefaultConsoleEncoding() {
        return myIdeEncodingManager.getDefaultConsoleEncoding();
    }

    public @Nullable Charset getCachedCharsetFromContent(Document document) {
        return myIdeEncodingManager.getCachedCharsetFromContent(document);
    }

    public enum BOMForNewUTF8Files {
        ALWAYS(IdeLocalize.fileEncodingOptionBomAlways()),
        NEVER(IdeLocalize.fileEncodingOptionBomNever()),
        WINDOWS_ONLY(IdeLocalize.fileEncodingOptionBomWindowsOnly());

        private final LocalizeValue myText;

        BOMForNewUTF8Files(LocalizeValue text) {
            myText = text;
        }

        public LocalizeValue getText() {
            return myText;
        }

        
        private static BOMForNewUTF8Files getByNameOrDefault(@Nullable String name) {
            if (!StringUtil.isEmpty(name)) {
                for (BOMForNewUTF8Files value : values()) {
                    if (value.name().equalsIgnoreCase(name)) {
                        return value;
                    }
                }
            }
            return NEVER;
        }
    }

    public void setBOMForNewUtf8Files(BOMForNewUTF8Files option) {
        myBomForNewUtf8Files = option;
    }

    
    BOMForNewUTF8Files getBOMForNewUTF8Files() {
        return myBomForNewUtf8Files;
    }

    @Override
    public boolean shouldAddBOMForNewUtf8File() {
        switch (myBomForNewUtf8Files) {
            case ALWAYS:
                return true;
            case NEVER:
                return false;
            case WINDOWS_ONLY:
                return Platform.current().os().isWindows();
            default:
                throw new IllegalStateException(myBomForNewUtf8Files.toString());
        }
    }
}
