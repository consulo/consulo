// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.impl.internal.file;

import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.util.registry.Registry;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.event.FileDocumentManagerListener;
import consulo.document.util.FileContentUtilCore;
import consulo.document.internal.RecomputeFileTypeMarker;
import consulo.language.file.FileTypeManager;
import consulo.language.file.FileViewProvider;
import consulo.language.impl.DebugUtil;
import consulo.language.impl.internal.psi.PsiManagerImpl;
import consulo.language.impl.internal.psi.PsiTreeChangeEventImpl;
import consulo.language.psi.*;
import consulo.language.psi.event.PsiTreeChangeEvent;
import consulo.language.psi.internal.ExternalChangeActionUtil;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.layer.event.ModuleRootEvent;
import consulo.module.content.layer.event.ModuleRootListener;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.RawFileLoader;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.*;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class PsiVFSListener implements BulkFileListener {
    private static final Logger LOG = Logger.getInstance(PsiVFSListener.class);

    private final FileTypeManager myFileTypeManager;
    private final Provider<ProjectFileIndex> myFileIndex;
    private final PsiManagerImpl myManager;
    final FileManagerImpl myFileManager;
    private final Project myProject;
    private boolean myReportedUnloadedPsiChange;

    @Inject
    public PsiVFSListener(
        Project project,
        FileTypeManager fileTypeManager,
        PsiManager psiManager,
        Provider<ProjectFileIndex> fileIndex
    ) {
        myProject = project;
        myFileTypeManager = fileTypeManager;
        myFileIndex = fileIndex;
        myManager = (PsiManagerImpl) psiManager;
        myFileManager = (FileManagerImpl) myManager.getFileManager();
    }

    private @Nullable PsiDirectory getCachedDirectory(VirtualFile parent) {
        return parent == null ? null : myFileManager.getCachedDirectory(parent);
    }

    @RequiredUIAccess
    private void fileCreated(VirtualFile vFile) {
        runExternalAction(() -> {
            VirtualFile parent = vFile.getParent();
            PsiDirectory parentDir = getCachedDirectory(parent);
            if (parentDir == null) {
                handleVfsChangeWithoutPsi(vFile);
                return;
            }
            PsiFileSystemItem item = vFile.isDirectory() ? myFileManager.findDirectory(vFile) : myFileManager.findFile(vFile);
            if (item != null && item.getProject() == myManager.getProject()) {
                PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
                treeEvent.setParent(parentDir);
                myManager.beforeChildAddition(treeEvent);
                treeEvent.setChild(item);
                myManager.childAdded(treeEvent);
            }
        });
    }

    @RequiredUIAccess
    private void beforeFileDeletion(VFileDeleteEvent event) {
        VirtualFile vFile = event.getFile();

        VirtualFile parent = vFile.getParent();
        PsiDirectory parentDir = getCachedDirectory(parent);
        if (parentDir == null) {
            return; // do not notify listeners if parent directory was never accessed via PSI
        }

        runExternalAction(() -> {
            PsiFileSystemItem item = vFile.isDirectory() ? myFileManager.findDirectory(vFile) : myFileManager.getCachedPsiFile(vFile);
            if (item != null) {
                PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
                treeEvent.setParent(parentDir);
                treeEvent.setChild(item);
                myManager.beforeChildRemoval(treeEvent);
            }
        });
    }

    // optimization: call myFileManager.removeInvalidFilesAndDirs() once for group of delete events, instead of once for each event
    @RequiredUIAccess
    private void filesDeleted(List<? extends VFileEvent> events) {
        boolean needToRemoveInvalidFilesAndDirs = false;
        for (VFileEvent event : events) {
            VFileDeleteEvent de = (VFileDeleteEvent) event;
            VirtualFile vFile = de.getFile();
            VirtualFile parent = vFile.getParent();

            PsiFile psiFile = myFileManager.getCachedPsiFileInner(vFile);
            PsiElement element;
            if (psiFile != null) {
                clearViewProvider(vFile, "PSI fileDeleted");
                element = psiFile;
            }
            else {
                PsiDirectory psiDir = myFileManager.getCachedDirectory(vFile);
                if (psiDir != null) {
                    needToRemoveInvalidFilesAndDirs = true;
                    element = psiDir;
                }
                else if (parent != null) {
                    handleVfsChangeWithoutPsi(parent);
                    return;
                }
                else {
                    element = null;
                }
            }
            PsiDirectory parentDir = getCachedDirectory(parent);
            if (element != null && parentDir != null) {
                runExternalAction(() -> {
                    PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
                    treeEvent.setParent(parentDir);
                    treeEvent.setChild(element);
                    myManager.childRemoved(treeEvent);
                });
            }
        }
        if (needToRemoveInvalidFilesAndDirs) {
            myFileManager.removeInvalidFilesAndDirs(false);
        }
    }

    private void clearViewProvider(VirtualFile vFile, String why) {
        DebugUtil.performPsiModification(why, () -> myFileManager.setViewProvider(vFile, null));
    }

    @RequiredUIAccess
    private void beforePropertyChange(VFilePropertyChangeEvent event) {
        VirtualFile vFile = event.getFile();
        String propertyName = event.getPropertyName();

        FileViewProvider viewProvider = myFileManager.findCachedViewProvider(vFile);

        VirtualFile parent = vFile.getParent();
        PsiDirectory parentDir = viewProvider != null && parent != null ? myFileManager.findDirectory(parent) : getCachedDirectory(parent);
        if (parent != null && parentDir == null) {
            return; // do not notifyListeners event if parent directory was never accessed via PSI
        }

        runExternalAction(() -> {
            PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
            treeEvent.setParent(parentDir);

            if (VirtualFile.PROP_NAME.equals(propertyName)) {
                String newName = (String) event.getNewValue();

                if (parentDir == null) {
                    return;
                }

                if (vFile.isDirectory()) {
                    PsiDirectory psiDir = myFileManager.findDirectory(vFile);
                    if (psiDir != null) {
                        if (!myFileTypeManager.isFileIgnored(newName)) {
                            treeEvent.setChild(psiDir);
                            treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_DIRECTORY_NAME);
                            treeEvent.setOldValue(vFile.getName());
                            treeEvent.setNewValue(newName);
                            myManager.beforePropertyChange(treeEvent);
                        }
                        else {
                            treeEvent.setChild(psiDir);
                            myManager.beforeChildRemoval(treeEvent);
                        }
                    }
                    else if ((!Registry.is("ide.hide.excluded.files") || !isExcludeRoot(vFile))
                        && !myFileTypeManager.isFileIgnored(newName)) {
                        myManager.beforeChildAddition(treeEvent);
                    }
                }
                else {
                    FileViewProvider viewProvider1 = myFileManager.findViewProvider(vFile);
                    PsiFile psiFile = viewProvider1.getPsi(viewProvider1.getBaseLanguage());
                    PsiFile psiFile1 = createFileCopyWithNewName(vFile, newName);

                    if (psiFile != null) {
                        if (psiFile1 == null) {
                            treeEvent.setChild(psiFile);
                            myManager.beforeChildRemoval(treeEvent);
                        }
                        else if (!psiFile1.getClass().equals(psiFile.getClass())) {
                            treeEvent.setOldChild(psiFile);
                            myManager.beforeChildReplacement(treeEvent);
                        }
                        else {
                            treeEvent.setChild(psiFile);
                            treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_FILE_NAME);
                            treeEvent.setOldValue(vFile.getName());
                            treeEvent.setNewValue(newName);
                            myManager.beforePropertyChange(treeEvent);
                        }
                    }
                    else if (psiFile1 != null) {
                        myManager.beforeChildAddition(treeEvent);
                    }
                }
            }
            else if (VirtualFile.PROP_WRITABLE.equals(propertyName)) {
                PsiFile psiFile = myFileManager.getCachedPsiFileInner(vFile);
                if (psiFile == null) {
                    return;
                }

                treeEvent.setElement(psiFile);
                treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_WRITABLE);
                treeEvent.setOldValue(event.getOldValue());
                treeEvent.setNewValue(event.getNewValue());
                myManager.beforePropertyChange(treeEvent);
            }
        });
    }

    private boolean isExcludeRoot(VirtualFile file) {
        VirtualFile parent = file.getParent();
        if (parent == null) {
            return false;
        }

        Module module = myFileIndex.get().getModuleForFile(parent);
        if (module == null) {
            return false;
        }
        VirtualFile[] excludeRoots = ModuleRootManager.getInstance(module).getExcludeRoots();
        for (VirtualFile root : excludeRoots) {
            if (root.equals(file)) {
                return true;
            }
        }
        return false;
    }

    @RequiredWriteAction
    private void propertyChanged(VFilePropertyChangeEvent event) {
        String propertyName = event.getPropertyName();
        VirtualFile vFile = event.getFile();

        FileViewProvider oldFileViewProvider = myFileManager.findCachedViewProvider(vFile);
        PsiFile oldPsiFile = myFileManager.getCachedPsiFile(vFile);

        VirtualFile parent = vFile.getParent();
        PsiDirectory parentDir = oldPsiFile != null && parent != null ? myFileManager.findDirectory(parent) : getCachedDirectory(parent);

        if (oldFileViewProvider != null // there is no need to rebuild if there were no PSI in the first place
            && FileContentUtilCore.FORCE_RELOAD_REQUESTOR.equals(event.getRequestor())) {
            myFileManager.forceReload(vFile);
            return;
        }

        // do not suppress reparse request for light files
        if (parentDir == null) {
            boolean fire = VirtualFile.PROP_NAME.equals(propertyName) && vFile.isDirectory();
            if (fire) {
                PsiDirectory psiDir = myFileManager.getCachedDirectory(vFile);
                fire = psiDir != null;
            }
            if (!fire && !VirtualFile.PROP_WRITABLE.equals(propertyName)) {
                handleVfsChangeWithoutPsi(vFile);
                return;
            }
        }

        runExternalAction(() -> {
            PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
            treeEvent.setParent(parentDir);

            switch (propertyName) {
                case VirtualFile.PROP_NAME:
                    if (vFile.isDirectory()) {
                        PsiDirectory psiDir = myFileManager.getCachedDirectory(vFile);
                        if (psiDir != null) {
                            if (myFileTypeManager.isFileIgnored(vFile)) {
                                myFileManager.removeFilesAndDirsRecursively(vFile);

                                treeEvent.setChild(psiDir);
                                myManager.childRemoved(treeEvent);
                            }
                            else {
                                treeEvent.setElement(psiDir);
                                treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_DIRECTORY_NAME);
                                treeEvent.setOldValue(event.getOldValue());
                                treeEvent.setNewValue(event.getNewValue());
                                myManager.propertyChanged(treeEvent);
                            }
                        }
                        else {
                            PsiDirectory psiDir1 = myFileManager.findDirectory(vFile);
                            if (psiDir1 != null) {
                                treeEvent.setChild(psiDir1);
                                myManager.childAdded(treeEvent);
                            }
                        }
                    }
                    else {
                        FileViewProvider fileViewProvider = myFileManager.createFileViewProvider(vFile, true);
                        PsiFile newPsiFile = fileViewProvider.getPsi(fileViewProvider.getBaseLanguage());
                        if (oldPsiFile != null) {
                            if (newPsiFile == null) {
                                clearViewProvider(vFile, "PSI renamed");

                                treeEvent.setChild(oldPsiFile);
                                myManager.childRemoved(treeEvent);
                            }
                            else if (!FileManagerImpl.areViewProvidersEquivalent(fileViewProvider, oldFileViewProvider)) {
                                myFileManager.setViewProvider(vFile, fileViewProvider);

                                treeEvent.setOldChild(oldPsiFile);
                                treeEvent.setNewChild(newPsiFile);
                                myManager.childReplaced(treeEvent);
                            }
                            else {
                                FileManagerImpl.clearPsiCaches(oldFileViewProvider);

                                treeEvent.setElement(oldPsiFile);
                                treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_FILE_NAME);
                                treeEvent.setOldValue(event.getOldValue());
                                treeEvent.setNewValue(event.getNewValue());
                                myManager.propertyChanged(treeEvent);
                            }
                        }
                        else if (newPsiFile != null) {
                            myFileManager.setViewProvider(vFile, fileViewProvider);
                            if (parentDir != null) {
                                treeEvent.setChild(newPsiFile);
                                myManager.childAdded(treeEvent);
                            }
                        }
                    }
                    break;
                case VirtualFile.PROP_WRITABLE:
                    if (oldPsiFile == null) {
                        return;
                    }

                    treeEvent.setElement(oldPsiFile);
                    treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_WRITABLE);
                    treeEvent.setOldValue(event.getOldValue());
                    treeEvent.setNewValue(event.getNewValue());
                    myManager.propertyChanged(treeEvent);
                    break;
                case VirtualFile.PROP_ENCODING:
                    if (oldPsiFile == null) {
                        return;
                    }

                    treeEvent.setElement(oldPsiFile);
                    treeEvent.setPropertyName(VirtualFile.PROP_ENCODING);
                    treeEvent.setOldValue(event.getOldValue());
                    treeEvent.setNewValue(event.getNewValue());
                    myManager.propertyChanged(treeEvent);
                    break;
            }
        });
    }

    @RequiredUIAccess
    private void beforeFileMovement(VFileMoveEvent event) {
        VirtualFile vFile = event.getFile();

        PsiDirectory oldParentDir = myFileManager.findDirectory(event.getOldParent());
        PsiDirectory newParentDir = myFileManager.findDirectory(event.getNewParent());
        if (oldParentDir == null && newParentDir == null) {
            return;
        }
        if (myFileTypeManager.isFileIgnored(vFile)) {
            return;
        }

        runExternalAction(() -> {
            PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);

            boolean isExcluded = vFile.isDirectory() && Registry.is("ide.hide.excluded.files") && myFileIndex.get().isExcluded(vFile);
            if (oldParentDir != null && !isExcluded) {
                PsiElement eventChild = vFile.isDirectory() ? myFileManager.findDirectory(vFile) : myFileManager.findFile(vFile);
                treeEvent.setChild(eventChild);
                if (newParentDir != null) {
                    treeEvent.setOldParent(oldParentDir);
                    treeEvent.setNewParent(newParentDir);
                    myManager.beforeChildMovement(treeEvent);
                }
                else {
                    treeEvent.setParent(oldParentDir);
                    myManager.beforeChildRemoval(treeEvent);
                }
            }
            else {
                LOG.assertTrue(newParentDir != null); // checked above
                treeEvent.setParent(newParentDir);
                myManager.beforeChildAddition(treeEvent);
            }
        });
    }

    // optimization: call myFileManager.removeInvalidFilesAndDirs() once for group of move events, instead of once for each event
    @RequiredUIAccess
    private void filesMoved(List<? extends VFileEvent> events) {
        List<PsiElement> oldElements = new ArrayList<>(events.size());
        List<PsiDirectory> oldParentDirs = new ArrayList<>(events.size());
        List<PsiDirectory> newParentDirs = new ArrayList<>(events.size());

        // find old directories before removing invalid ones
        for (VFileEvent e : events) {
            VFileMoveEvent event = (VFileMoveEvent) e;

            VirtualFile vFile = event.getFile();

            PsiDirectory oldParentDir = myFileManager.findDirectory(event.getOldParent());
            PsiDirectory newParentDir = myFileManager.findDirectory(event.getNewParent());

            PsiElement oldElement =
                vFile.isDirectory() ? myFileManager.getCachedDirectory(vFile) : myFileManager.getCachedPsiFileInner(vFile);
            oldElements.add(oldElement);
            oldParentDirs.add(oldParentDir);
            newParentDirs.add(newParentDir);
        }
        myFileManager.removeInvalidFilesAndDirs(true);

        for (int i = 0; i < events.size(); i++) {
            VFileMoveEvent event = (VFileMoveEvent) events.get(i);

            VirtualFile vFile = event.getFile();

            PsiDirectory oldParentDir = oldParentDirs.get(i);
            PsiDirectory newParentDir = newParentDirs.get(i);
            if (oldParentDir == null && newParentDir == null) {
                continue;
            }

            PsiElement oldElement = oldElements.get(i);
            PsiElement newElement;
            FileViewProvider newViewProvider;
            if (vFile.isDirectory()) {
                newElement = myFileManager.findDirectory(vFile);
                newViewProvider = null;
            }
            else {
                newViewProvider = myFileManager.createFileViewProvider(vFile, true);
                newElement = newViewProvider.getPsi(myFileManager.findViewProvider(vFile).getBaseLanguage());
            }

            if (oldElement == null && newElement == null) {
                continue;
            }

            runExternalAction(() -> {
                PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
                if (oldElement == null) {
                    myFileManager.setViewProvider(vFile, newViewProvider);
                    treeEvent.setParent(newParentDir);
                    treeEvent.setChild(newElement);
                    myManager.childAdded(treeEvent);
                }
                else {
                    if (newElement == null) {
                        clearViewProvider(vFile, "PSI moved");
                        treeEvent.setParent(oldParentDir);
                        treeEvent.setChild(oldElement);
                        myManager.childRemoved(treeEvent);
                    }
                    else {
                        if (newElement instanceof PsiDirectory
                            || FileManagerImpl.areViewProvidersEquivalent(newViewProvider, ((PsiFile) oldElement).getViewProvider())) {
                            treeEvent.setOldParent(oldParentDir);
                            treeEvent.setNewParent(newParentDir);
                            treeEvent.setChild(oldElement);
                            myManager.childMoved(treeEvent);
                        }
                        else {
                            myFileManager.setViewProvider(vFile, newViewProvider);
                            PsiTreeChangeEventImpl treeRemoveEvent = new PsiTreeChangeEventImpl(myManager);
                            treeRemoveEvent.setParent(oldParentDir);
                            treeRemoveEvent.setChild(oldElement);
                            myManager.childRemoved(treeRemoveEvent);
                            PsiTreeChangeEventImpl treeAddEvent = new PsiTreeChangeEventImpl(myManager);
                            treeAddEvent.setParent(newParentDir);
                            treeAddEvent.setChild(newElement);
                            myManager.childAdded(treeAddEvent);
                        }
                    }
                }
            });
        }
    }

    private @Nullable PsiFile createFileCopyWithNewName(VirtualFile vFile, String name) {
        // TODO[ik] remove this. Event handling and generation must be in view providers mechanism since we
        // need to track changes in _all_ psi views (e.g. namespace changes in XML)
        FileTypeManager instance = FileTypeManager.getInstance();
        if (instance.isFileIgnored(name)) {
            return null;
        }
        FileType fileTypeByFileName = instance.getFileTypeByFileName(name);
        Document document = FileDocumentManager.getInstance().getDocument(vFile);
        return PsiFileFactory.getInstance(myManager.getProject())
            .createFileFromText(
                name,
                fileTypeByFileName,
                document != null ? document.getCharsSequence() : "",
                vFile.getModificationStamp(),
                true,
                false
            );
    }

    class MyModuleRootListener implements ModuleRootListener {
        private int depthCounter; // accessed from within write action only

        @Override
        @RequiredUIAccess
        public void beforeRootsChange(ModuleRootEvent event) {
            if (event.isCausedByFileTypesChange()) {
                return;
            }
            runExternalAction(() -> {
                depthCounter++;
                if (depthCounter > 1) {
                    return;
                }

                PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
                treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_ROOTS);
                myManager.beforePropertyChange(treeEvent);
            });
        }

        @Override
        @RequiredUIAccess
        public void rootsChanged(ModuleRootEvent event) {
            myFileManager.dispatchPendingEvents();

            if (event.isCausedByFileTypesChange()) {
                return;
            }
            runExternalAction(() -> {
                depthCounter--;
                assert depthCounter >= 0 : depthCounter;
                if (depthCounter > 0) {
                    return;
                }

                DebugUtil.performPsiModification(null, () -> myFileManager.possiblyInvalidatePhysicalPsi());

                PsiTreeChangeEventImpl treeEvent = new PsiTreeChangeEventImpl(myManager);
                treeEvent.setPropertyName(PsiTreeChangeEvent.PROP_ROOTS);
                myManager.propertyChanged(treeEvent);
            });
        }
    }

    class MyFileDocumentManagerAdapter implements FileDocumentManagerListener {
        @Override
        @RequiredUIAccess
        public void fileWithNoDocumentChanged(VirtualFile file) {
            FileViewProvider viewProvider = myFileManager.findCachedViewProvider(file);
            if (viewProvider != null) {
                runExternalAction(() -> {
                    if (RecomputeFileTypeMarker.recomputeFileTypeIfNecessary(file)) {
                        myFileManager.forceReload(file);
                    }
                    else {
                        myFileManager.reloadPsiAfterTextChange(viewProvider, file);
                    }
                });
            }
            else {
                handleVfsChangeWithoutPsi(file);
            }
        }

        @Override
        @RequiredUIAccess
        public void fileContentReloaded(VirtualFile file, Document document) {
            FileViewProvider psiFile = myFileManager.findCachedViewProvider(file);
            if (!file.isValid()
                || psiFile == null
                || !RawFileLoader.getInstance().isTooLarge(file.getLength())
                || psiFile instanceof PsiLargeFile) {
                return;
            }
            runExternalAction(() -> myFileManager.reloadPsiAfterTextChange(psiFile, file));
        }
    }

    @RequiredWriteAction
    private void handleVfsChangeWithoutPsi(VirtualFile vFile) {
        if (!myReportedUnloadedPsiChange && isInRootModel(vFile)) {
            myFileManager.firePropertyChangedForUnloadedPsi();
            myReportedUnloadedPsiChange = true;
        }
    }

    private boolean isInRootModel(VirtualFile file) {
        ProjectFileIndex index = ProjectFileIndex.getInstance(myProject);
        return index.isInContent(file) || index.isInLibrary(file);
    }

    @RequiredUIAccess
    private static void runExternalAction(Runnable runnable) {
        Application.get().runWriteAction(ExternalChangeActionUtil.externalChangeAction(runnable));
    }

    @Override
    @RequiredUIAccess
    public void before(List<? extends VFileEvent> events) {
        myReportedUnloadedPsiChange = false;
        for (VFileEvent event : events) {
            if (event instanceof VFileDeleteEvent deleteEvent) {
                beforeFileDeletion(deleteEvent);
            }
            else if (event instanceof VFilePropertyChangeEvent propertyChangeEvent) {
                beforePropertyChange(propertyChangeEvent);
            }
            else if (event instanceof VFileMoveEvent moveEvent) {
                beforeFileMovement(moveEvent);
            }
        }
    }

    @Override
    public void after(List<? extends VFileEvent> events) {
        groupAndFire(events);
        myReportedUnloadedPsiChange = false;
    }

    // group same type events together and call fireForGrouped() for the each batch
    private void groupAndFire(List<? extends VFileEvent> events) {
        // group several VFileDeleteEvents together, several VFileMoveEvents together, place all other events into one-element lists

        BiPredicate<VFileEvent, VFileEvent> check =
            (event1, event2) -> event1 instanceof VFileDeleteEvent && event2 instanceof VFileDeleteEvent
                || event1 instanceof VFileMoveEvent && event2 instanceof VFileMoveEvent;

        groupAndRuns(events, check, it -> fireForGrouped(it));
    }

    @RequiredWriteAction
    private void fireForGrouped(List<? extends VFileEvent> subList) {
        VFileEvent event = subList.get(0);
        if (event instanceof VFileDeleteEvent) {
            filesDeleted(subList);
        }
        else if (event instanceof VFileMoveEvent) {
            filesMoved(subList);
        }
        else {
            assert subList.size() == 1;
            if (event instanceof VFileCopyEvent ce) {
                VirtualFile copy = ce.findCreatedFile();
                if (copy != null) {
                    fileCreated(copy); // no need to group creation
                }
            }
            else if (event instanceof VFileCreateEvent) {
                VirtualFile file = event.getFile();
                if (file != null) {
                    fileCreated(file); // no need to group creation
                }
            }
            else if (event instanceof VFilePropertyChangeEvent pce) {
                propertyChanged(pce);
            }
        }
    }

    private static <T> void groupAndRuns(List<? extends T> values, BiPredicate<T, T> func, Consumer<List<? extends T>> consumer) {
        if (values.isEmpty()) {
            return;
        }

        if (values.size() == 1) {
            consumer.accept(values);
            return;
        }

        T prev = values.get(0);
        int startIndex = -1;

        for (int i = 1; i < values.size(); i++) {
            T event = values.get(i);

            try {
                if (func.test(prev, event)) {
                    if (startIndex == -1) {
                        startIndex = i - 1;
                    }
                }
                else if (i == 1) {
                    consumer.accept(Collections.singletonList(prev));

                    startIndex = i;
                }
                else if (startIndex == -1) {
                    startIndex = i;
                }
                else {
                    List<? extends T> subList = values.subList(startIndex, i);
                    consumer.accept(subList);

                    startIndex = i;
                }
            }
            finally {
                prev = event;
            }
        }

        if (startIndex != -1) {
            List<? extends T> list = values.subList(startIndex, values.size());
            consumer.accept(list);
        }
    }
}
