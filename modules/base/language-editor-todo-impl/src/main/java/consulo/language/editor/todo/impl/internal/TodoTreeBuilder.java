/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.language.editor.todo.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.EditorHighlighter;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.language.editor.highlight.HighlighterFactory;
import consulo.language.editor.todo.impl.internal.node.TodoTreeHelper;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.psi.*;
import consulo.language.psi.event.PsiTreeChangeAdapter;
import consulo.language.psi.event.PsiTreeChangeEvent;
import consulo.language.psi.search.PsiTodoSearchHelper;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.project.event.DumbModeListener;
import consulo.ui.ex.tree.NodeDescriptor;
import consulo.usage.UsageTreeColorsScheme;
import consulo.util.collection.Maps;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatusListener;
import consulo.virtualFileSystem.status.FileStatusManager;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * @author Vladimir Kondratyev
 */
public abstract class TodoTreeBuilder implements Disposable {
    public static final Comparator<NodeDescriptor> NODE_DESCRIPTOR_COMPARATOR =
        Comparator.<NodeDescriptor>comparingInt(NodeDescriptor::getWeight).thenComparingInt(NodeDescriptor::getIndex);

    private static final int NEVER_SEARCHED = -1;
    private static final int BATCH_SIZE = 200;

    protected final Project myProject;

    /**
     * All files that have T.O.D.O items are presented as tree. This tree help a lot
     * to separate these files by directories. A new search makes a new tree, which takes the place of this one once it is complete.
     */
    private volatile FileTree myFileTree = new FileTree();
    /**
     * This set contains "dirty" files. File is "dirty" if it's currently not unknown
     * whether the file contains T.O.D.O item or not. To determine this it's necessary
     * to perform some (perhaps, CPU expensive) operation. These "dirty" files are
     * validated in {@code validateCache()} method.
     */
    protected final Set<VirtualFile> myDirtyFileSet = ConcurrentHashMap.newKeySet();

    private final Map<VirtualFile, EditorHighlighter> myFile2Highlighter = Maps.newConcurrentSoftValueHashMap();

    // the files are searched again when the second one is behind
    private final AtomicInteger myRequestedSearch = new AtomicInteger();
    private volatile int myDoneSearch = NEVER_SEARCHED;

    /**
     * If this flag is false then nothing is searched and the tree is not updated. It is done when the flag becomes true.
     * This is done for optimization reasons: if TodoPane is not visible then
     * updates isn't invoked.
     */
    private volatile boolean myUpdatable;
    private volatile boolean myUpdateNeeded = true;
    private volatile boolean myDisposed;

    private volatile TodoTreeStructure myTreeStructure;
    private volatile Runnable myUpdateListener = () -> {
    };

    TodoTreeBuilder(Project project) {
        myProject = project;
    }

    /**
     * Initializes the builder. Subclasses should don't forget to call this method after constructor has
     * been invoked.
     */
    public final void init() {
        TodoTreeStructure treeStructure = createTreeStructure();
        // the root node, which is made with the builder, asks it for the structure
        myTreeStructure = treeStructure;
        treeStructure.setTreeBuilder(this);

        PsiManager.getInstance(myProject).addPsiTreeChangeListenerBackgroundable(new MyPsiTreeChangeListener(), this);
        FileStatusManager.getInstance(myProject).addFileStatusListener(new MyFileStatusListener(), this);
        myProject.getMessageBus().connect(this).subscribe(DumbModeListener.class, new DumbModeListener() {
            @Override
            public void exitDumbMode() {
                // the index may have got files nobody has told about, and what was opened meanwhile could not be read
                rebuildCache();
            }
        });
    }

    /**
     * @param updateListener called on a background thread each time the elements have to be read again
     */
    void setUpdateListener(Runnable updateListener) {
        myUpdateListener = updateListener;
    }

    public boolean isDisposed() {
        return myDisposed;
    }

    @Override
    public final void dispose() {
        myDisposed = true;
    }

    final boolean isUpdatable() {
        return myUpdatable;
    }

    /**
     * Sets whether the builder updates the tree when data change.
     */
    final void setUpdatable(boolean updatable) {
        if (myUpdatable != updatable) {
            myUpdatable = updatable;
            if (updatable && myUpdateNeeded) {
                scheduleUpdate();
            }
        }
    }

    protected abstract TodoTreeStructure createTreeStructure();

    public final TodoTreeStructure getTodoTreeStructure() {
        return myTreeStructure;
    }

    protected PsiTodoSearchHelper getSearchHelper() {
        return PsiTodoSearchHelper.getInstance(myProject);
    }

    /**
     * @return read-only iterator of all current PSI files that can contain TODOs.
     * Don't invoke its {@code remove} method. For "removing" use {@code markFileAsDirty} method.
     * <b>Note, that {@code next()} method of iterator can return {@code null} elements.</b>
     * These {@code null} elements correspond to the invalid PSI files (PSI file cannot be found by
     * virtual file, or virtual file is invalid).
     * The reason why we return such "dirty" iterator is the performance.
     */
    public Iterator<PsiFile> getAllFiles() {
        final Iterator<VirtualFile> iterator = myFileTree.getFileIterator();
        return new Iterator<>() {
            @Override
            public boolean hasNext() {
                return iterator.hasNext();
            }

            @Override
            @RequiredReadAction
            public @Nullable PsiFile next() {
                VirtualFile vFile = iterator.next();
                if (vFile == null || !vFile.isValid()) {
                    return null;
                }
                PsiFile psiFile = PsiManager.getInstance(myProject).findFile(vFile);
                if (psiFile == null || !psiFile.isValid()) {
                    return null;
                }
                return psiFile;
            }

            @Override
            public void remove() {
                throw new IllegalArgumentException();
            }
        };
    }

    /**
     * @return read-only iterator of all valid PSI files that can have T.O.D.O items
     * and which are located under specified {@code psiDirectory}.
     * @see FileTree#getFiles(VirtualFile)
     */
    @RequiredReadAction
    public Iterator<PsiFile> getFiles(PsiDirectory psiDirectory) {
        return getFiles(psiDirectory, true);
    }

    /**
     * @return read-only iterator of all valid PSI files that can have T.O.D.O items
     * and which are located under specified {@code psiDirectory}.
     * @see FileTree#getFiles(VirtualFile)
     */
    @RequiredReadAction
    public Iterator<PsiFile> getFiles(PsiDirectory psiDirectory, boolean skip) {
        List<VirtualFile> files = myFileTree.getFiles(psiDirectory.getVirtualFile());
        List<PsiFile> psiFileList = new ArrayList<>(files.size());
        PsiManager psiManager = PsiManager.getInstance(myProject);
        for (VirtualFile file : files) {
            Module module = psiDirectory.getModule();
            if (module != null) {
                boolean isInContent = ModuleRootManager.getInstance(module).getFileIndex().isInContent(file);
                if (!isInContent) {
                    continue;
                }
            }
            if (file.isValid()) {
                PsiFile psiFile = psiManager.findFile(file);
                if (psiFile != null) {
                    PsiDirectory directory = psiFile.getContainingDirectory();
                    if (directory == null || !skip || !TodoTreeHelper.skipDirectory(directory)) {
                        psiFileList.add(psiFile);
                    }
                }
            }
        }
        return psiFileList.iterator();
    }

    /**
     * @return read-only iterator of all valid PSI files that can have T.O.D.O items
     * and which are located under specified {@code psiDirectory}.
     * @see FileTree#getFiles(VirtualFile)
     */
    @RequiredReadAction
    public Iterator<PsiFile> getFilesUnderDirectory(PsiDirectory psiDirectory) {
        List<VirtualFile> files = myFileTree.getFilesUnderDirectory(psiDirectory.getVirtualFile());
        List<PsiFile> psiFileList = new ArrayList<>(files.size());
        PsiManager psiManager = PsiManager.getInstance(myProject);
        for (VirtualFile file : files) {
            Module module = psiDirectory.getModule();
            if (module != null) {
                boolean isInContent = ModuleRootManager.getInstance(module).getFileIndex().isInContent(file);
                if (!isInContent) {
                    continue;
                }
            }
            if (file.isValid()) {
                PsiFile psiFile = psiManager.findFile(file);
                if (psiFile != null) {
                    psiFileList.add(psiFile);
                }
            }
        }
        return psiFileList.iterator();
    }

    /**
     * @return read-only iterator of all valid PSI files that can have T.O.D.O items
     * and which in specified {@code module}.
     * @see FileTree#getFiles(VirtualFile)
     */
    @RequiredReadAction
    public Iterator<PsiFile> getFiles(Module module) {
        if (module.isDisposed()) {
            return Collections.emptyIterator();
        }
        List<PsiFile> psiFileList = new ArrayList<>();
        ProjectFileIndex fileIndex = ProjectRootManager.getInstance(myProject).getFileIndex();
        VirtualFile[] contentRoots = ModuleRootManager.getInstance(module).getContentRoots();
        for (VirtualFile virtualFile : contentRoots) {
            List<VirtualFile> files = myFileTree.getFiles(virtualFile);
            PsiManager psiManager = PsiManager.getInstance(myProject);
            for (VirtualFile file : files) {
                if (fileIndex.getModuleForFile(file) != module) {
                    continue;
                }
                if (file.isValid()) {
                    PsiFile psiFile = psiManager.findFile(file);
                    if (psiFile != null) {
                        psiFileList.add(psiFile);
                    }
                }
            }
        }
        return psiFileList.iterator();
    }

    /**
     * Marks specified file as dirty. It means that file is being add into "dirty" file set.
     * It presents in current file set also but the next validateCache call will validate this
     * "dirty" file. This method should be invoked when any modifications inside the file
     * have happened.
     */
    private void markFileAsDirty(@Nullable VirtualFile file) {
        if (file != null && !(file instanceof LightVirtualFile)) { // If PSI file isn't valid then its VirtualFile can be null
            myDirtyFileSet.add(file);
        }
    }

    /**
     * @return whether there was something to mark
     */
    private boolean markFilesUnderAsDirty(VirtualFile directory) {
        boolean marked = false;
        for (Iterator<VirtualFile> iterator = myFileTree.getFileIterator(); iterator.hasNext(); ) {
            VirtualFile file = iterator.next();
            if (VirtualFileUtil.isAncestor(directory, file, true)) {
                markFileAsDirty(file);
                marked = true;
            }
        }
        return marked;
    }

    /**
     * Searches the files again, in background.
     */
    public final void rebuildCache() {
        myRequestedSearch.incrementAndGet();
        updateTree();
    }

    /**
     * Checks the files which were changed, and reads the elements again. In background, and only while the tree is visible.
     */
    public final void updateTree() {
        myUpdateNeeded = true;
        if (myUpdatable) {
            scheduleUpdate();
        }
    }

    private void scheduleUpdate() {
        if (myDisposed || myProject.isDisposed()) {
            return;
        }
        ReadAction.nonBlocking(() -> {
                update();
                return Boolean.TRUE;
            })
            .inSmartMode(myProject)
            .withDocumentsCommitted(myProject)
            .expireWith(this)
            .coalesceBy(this)
            .submitDefault()
            .onSuccess(ignored -> myUpdateListener.run());
    }

    @RequiredReadAction
    private synchronized void update() {
        myUpdateNeeded = false;
        try {
            int requestedSearch = myRequestedSearch.get();
            if (requestedSearch != myDoneSearch) {
                List<VirtualFile> dirtyFiles = List.copyOf(myDirtyFileSet);
                FileTree fileTree = new FileTree();
                if (myDoneSearch == NEVER_SEARCHED) {
                    // there is nothing to replace yet, so what is found is shown as the search goes
                    myFileTree = fileTree;
                    int[] count = new int[1];
                    collectFiles(file -> {
                        fileTree.add(file);
                        if (++count[0] % BATCH_SIZE == 0) {
                            myUpdateListener.run();
                        }
                    });
                }
                else {
                    collectFiles(fileTree::add);
                }

                myFileTree = fileTree;
                myFile2Highlighter.clear();
                dirtyFiles.forEach(myDirtyFileSet::remove);
                myDoneSearch = requestedSearch;
            }
            validateDirtyFiles();
            getTodoTreeStructure().validateCache();
        }
        catch (ProcessCanceledException e) {
            myUpdateNeeded = true;
            throw e;
        }
    }

    @RequiredReadAction
    protected void collectFiles(Consumer<? super VirtualFile> collector) {
        TodoTreeStructure treeStructure = getTodoTreeStructure();
        PsiTodoSearchHelper searchHelper = getSearchHelper();
        for (PsiFile psiFile : searchHelper.findFilesWithTodoItems()) {
            ProgressManager.checkCanceled();
            if (searchHelper.getTodoItemsCount(psiFile) > 0 && treeStructure.accept(psiFile)) {
                collector.accept(psiFile.getVirtualFile());
            }
        }
    }

    @RequiredReadAction
    private void validateDirtyFiles() {
        FileTree fileTree = myFileTree;
        TodoTreeStructure treeStructure = getTodoTreeStructure();
        for (VirtualFile file : List.copyOf(myDirtyFileSet)) {
            ProgressManager.checkCanceled();
            PsiFile psiFile = file.isValid() ? PsiManager.getInstance(myProject).findFile(file) : null;
            boolean accepted = psiFile != null && treeStructure.accept(psiFile);
            fileTree.removeFile(file);
            if (accepted) {
                fileTree.add(file); // file can be moved. remove/add calls move it to another place
            }
            // it is made again from the new text
            myFile2Highlighter.remove(file);
            myDirtyFileSet.remove(file);
        }
    }

    /**
     * @return {@code SelectInEditorManager} for the specified {@code psiFile}. Highlighters are
     * lazy created and initialized.
     */
    public EditorHighlighter getHighlighter(PsiFile psiFile, Document document) {
        VirtualFile file = psiFile.getVirtualFile();
        EditorHighlighter highlighter = myFile2Highlighter.get(file);
        if (highlighter == null) {
            highlighter = HighlighterFactory.createHighlighter(UsageTreeColorsScheme.getInstance().getScheme(), file.getName(), myProject);
            highlighter.setText(document.getCharsSequence());
            myFile2Highlighter.put(file, highlighter);
        }
        return highlighter;
    }

    public boolean isDirectoryEmpty(PsiDirectory psiDirectory) {
        return myFileTree.isDirectoryEmpty(psiDirectory.getVirtualFile());
    }

    /**
     * Only marks the files: it is called on the thread which changes the PSI, under the write lock.
     */
    private final class MyPsiTreeChangeListener extends PsiTreeChangeAdapter {
        private void fileChanged(PsiTreeChangeEvent e) {
            PsiFile file = e.getFile();
            if (file != null) {
                markFileAsDirty(file.getVirtualFile());
                updateTree();
            }
        }

        @Override
        public void childAdded(PsiTreeChangeEvent e) {
            if (e.getFile() == null && e.getChild() instanceof PsiFile psiFile) {
                markFileAsDirty(psiFile.getVirtualFile());
                updateTree();
                return;
            }
            fileChanged(e);
        }

        @Override
        public void childRemoved(PsiTreeChangeEvent e) {
            fileChanged(e);
        }

        @Override
        public void beforeChildRemoval(PsiTreeChangeEvent e) {
            // a local modification is handled once it is made, see childRemoved
            if (e.getFile() != null) {
                return;
            }
            // the update waits for the end of the change
            if (e.getChild() instanceof PsiFile psiFile) {
                markFileAsDirty(psiFile.getVirtualFile());
                updateTree();
            }
            else if (e.getChild() instanceof PsiDirectory psiDirectory && markFilesUnderAsDirty(psiDirectory.getVirtualFile())) {
                updateTree();
            }
        }

        @Override
        public void childMoved(PsiTreeChangeEvent e) {
            if (e.getFile() != null) { // local change
                fileChanged(e);
            }
            else if (e.getChild() instanceof PsiFile psiFile) { // file was moved
                if (myFileTree.contains(psiFile.getVirtualFile())) {
                    markFileAsDirty(psiFile.getVirtualFile());
                    updateTree();
                }
            }
            else if (e.getChild() instanceof PsiDirectory psiDirectory && markFilesUnderAsDirty(psiDirectory.getVirtualFile())) {
                updateTree();
            }
        }

        @Override
        public void childReplaced(PsiTreeChangeEvent e) {
            fileChanged(e);
        }

        @Override
        public void childrenChanged(PsiTreeChangeEvent e) {
            fileChanged(e);
        }

        @Override
        public void propertyChanged(PsiTreeChangeEvent e) {
            String propertyName = e.getPropertyName();
            if (PsiTreeChangeEvent.PROP_ROOTS.equals(propertyName)) { // rebuild all tree when source roots were changed
                rebuildCache();
            }
            else if (PsiTreeChangeEvent.PROP_UNLOADED_PSI.equals(propertyName)) {
                // a file nobody has read yet was changed, the event does not tell which one
                rebuildCache();
            }
            else if (PsiTreeChangeEvent.PROP_WRITABLE.equals(propertyName) || PsiTreeChangeEvent.PROP_FILE_NAME.equals(propertyName)) {
                // don't do anything if file cannot contain to-do items
                if (e.getElement() instanceof PsiFile psiFile && myFileTree.contains(psiFile.getVirtualFile())) {
                    updateTree();
                }
            }
            else if (PsiTreeChangeEvent.PROP_DIRECTORY_NAME.equals(propertyName)) {
                updateTree();
            }
        }
    }

    private final class MyFileStatusListener implements FileStatusListener {
        @Override
        public void fileStatusesChanged() {
            updateTree();
        }

        @Override
        public void fileStatusChanged(VirtualFile virtualFile) {
            if (myFileTree.contains(virtualFile)) {
                updateTree();
            }
        }
    }
}
