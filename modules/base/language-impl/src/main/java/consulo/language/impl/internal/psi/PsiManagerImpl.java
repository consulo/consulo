// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.impl.internal.psi;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.WriteAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.content.FileIndexFacade;
import consulo.language.file.FileViewProvider;
import consulo.language.impl.internal.file.FileManager;
import consulo.language.impl.internal.file.FileManagerImpl;
import consulo.language.psi.*;
import consulo.language.psi.event.PsiTreeChangeListener;
import consulo.language.psi.event.PsiTreeChangePreprocessor;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.Lists;
import consulo.virtualFileSystem.NonPhysicalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileFilter;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import org.jetbrains.annotations.TestOnly;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class PsiManagerImpl extends PsiManagerEx implements Disposable {
    private static final Logger LOG = Logger.getInstance(PsiManagerImpl.class);

    private final Project myProject;
    private final Provider<FileIndexFacade> myFileIndex;
    private final PsiModificationTracker myModificationTracker;

    private final FileManagerImpl myFileManager;

    private final List<PsiTreeChangePreprocessor> myTreeChangePreprocessors = Lists.newLockFreeCopyOnWriteList();
    private final List<PsiTreeChangePreprocessor> myTreeChangePreprocessorsBackgroundable = Lists.newLockFreeCopyOnWriteList();
    private final List<PsiTreeChangeListener> myTreeChangeListeners = Lists.newLockFreeCopyOnWriteList();
    private final List<PsiTreeChangeListener> myTreeChangeListenersBackgroundable = Lists.newLockFreeCopyOnWriteList();
    private boolean myTreeChangeEventIsFiring;

    private boolean myIsDisposed;

    private VirtualFileFilter myAssertOnFileLoadingFilter = VirtualFileFilter.NONE;

    private final AtomicInteger myBatchFilesProcessingModeCount = new AtomicInteger(0);

    @Inject
    public PsiManagerImpl(
        Application application,
        Project project,
        Provider<FileIndexFacade> fileIndexFacadeProvider,
        PsiModificationTracker modificationTracker
    ) {
        myProject = project;
        myFileIndex = fileIndexFacadeProvider;
        myModificationTracker = modificationTracker;
        // the modification counters are atomic: a change is counted in place, by the thread changing the PSI, before any other
        // preprocessor sees it
        if (modificationTracker instanceof PsiModificationTrackerImpl tracker) {
            myTreeChangePreprocessorsBackgroundable.add(tracker::treeChanged);
        }

        myFileManager = new FileManagerImpl(application, this, fileIndexFacadeProvider);
    }

    @Override
    public void dispose() {
        myIsDisposed = true;
    }

    @Override
    public boolean isDisposed() {
        return myIsDisposed;
    }

    @Override
    public void dropResolveCaches() {
        myFileManager.processQueue();
        beforeChange(true);
    }

    @RequiredWriteAction
    @Override
    public void dropPsiCaches() {
        myProject.getApplication().assertWriteAccessAllowed();

        dropResolveCaches();

        myFileManager.firePropertyChangedForUnloadedPsi();
    }

    @RequiredReadAction
    @Override
    public @Nullable PsiFile findCachedFile(VirtualFile file) {
        return getFileManager().getCachedPsiFile(file);
    }

    @Override
    public boolean isInProject(PsiElement element) {
        if (element instanceof PsiDirectoryContainer dirContainer) {
            PsiDirectory[] dirs = dirContainer.getDirectories();
            for (PsiDirectory dir : dirs) {
                if (!isInProject(dir)) {
                    return false;
                }
            }
            return true;
        }

        PsiFile file = element.getContainingFile();
        VirtualFile virtualFile = null;
        if (file != null) {
            virtualFile = file.getViewProvider().getVirtualFile();
        }
        else if (element instanceof PsiFileSystemItem fileSystemItem) {
            virtualFile = fileSystemItem.getVirtualFile();
        }
        return file != null && file.isPhysical() && virtualFile.getFileSystem() instanceof NonPhysicalFileSystem
            || virtualFile != null && myFileIndex.get().isInContent(virtualFile);
    }

    @Override
    @TestOnly
    public void setAssertOnFileLoadingFilter(VirtualFileFilter filter, Disposable parentDisposable) {
        // Find something to ensure there's no changed files waiting to be processed in repository indices.
        myAssertOnFileLoadingFilter = filter;
        Disposer.register(parentDisposable, () -> myAssertOnFileLoadingFilter = VirtualFileFilter.NONE);
    }

    @Override
    public boolean isAssertOnFileLoading(VirtualFile file) {
        return myAssertOnFileLoadingFilter.accept(file);
    }

    @Override
    
    public Project getProject() {
        return myProject;
    }

    @Override
    
    public FileManager getFileManager() {
        return myFileManager;
    }

    @Override
    public boolean areElementsEquivalent(PsiElement element1, PsiElement element2) {
        ProgressIndicatorProvider.checkCanceled(); // We hope this method is being called often enough to cancel daemon processes smoothly

        if (element1 == element2) {
            return true;
        }
        if (element1 == null || element2 == null) {
            return false;
        }

        return element1.equals(element2) || element1.isEquivalentTo(element2) || element2.isEquivalentTo(element1);
    }

    @Override
    @RequiredReadAction
    public PsiFile findFile(VirtualFile file) {
        ProgressIndicatorProvider.checkCanceled();
        return myFileManager.findFile(file);
    }

    
    @Override
    public FileViewProvider findViewProvider(VirtualFile file) {
        ProgressIndicatorProvider.checkCanceled();
        return myFileManager.findViewProvider(file);
    }

    @Override
    @RequiredReadAction
    public PsiDirectory findDirectory(VirtualFile file) {
        ProgressIndicatorProvider.checkCanceled();
        return myFileManager.findDirectory(file);
    }

    @Override
    public void reloadFromDisk(PsiFile file) {
        myFileManager.reloadFromDisk(file);
    }

    @Override
    public void addPsiTreeChangeListener(PsiTreeChangeListener listener) {
        myTreeChangeListeners.add(listener);
    }

    @Override
    public void addPsiTreeChangeListener(PsiTreeChangeListener listener, Disposable parentDisposable) {
        addPsiTreeChangeListener(listener);
        Disposer.register(parentDisposable, () -> removePsiTreeChangeListener(listener));
    }

    @Override
    public void removePsiTreeChangeListener(PsiTreeChangeListener listener) {
        myTreeChangeListeners.remove(listener);
    }

    @Override
    public void addPsiTreeChangeListenerBackgroundable(PsiTreeChangeListener listener, Disposable parentDisposable) {
        myTreeChangeListenersBackgroundable.add(listener);
        Disposer.register(parentDisposable, () -> myTreeChangeListenersBackgroundable.remove(listener));
    }

    private static String logPsi(@Nullable PsiElement element) {
        return element == null ? " null" : element.getClass().getName();
    }

    @Override
    @RequiredWriteAction
    public void beforeChildAddition(PsiTreeChangeEventImpl event) {
        beforeChange(true);
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.BEFORE_CHILD_ADDITION);
        if (LOG.isDebugEnabled()) {
            LOG.debug("beforeChildAddition: event = " + event);
        }
        fireEvent(event);
    }

    @Override
    @RequiredWriteAction
    public void beforeChildRemoval(PsiTreeChangeEventImpl event) {
        beforeChange(true);
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.BEFORE_CHILD_REMOVAL);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "beforeChildRemoval: child = " + logPsi(event.getChild()) +
                    ", parent = " + logPsi(event.getParent())
            );
        }
        fireEvent(event);
    }

    @Override
    @RequiredWriteAction
    public void beforeChildReplacement(PsiTreeChangeEventImpl event) {
        beforeChange(true);
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.BEFORE_CHILD_REPLACEMENT);
        if (LOG.isDebugEnabled()) {
            LOG.debug("beforeChildReplacement: oldChild = " + logPsi(event.getOldChild()));
        }
        fireEvent(event);
    }

    @RequiredWriteAction
    public void beforeChildrenChange(PsiTreeChangeEventImpl event) {
        beforeChange(true);
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.BEFORE_CHILDREN_CHANGE);
        if (LOG.isDebugEnabled()) {
            LOG.debug("beforeChildrenChange: parent = " + logPsi(event.getParent()));
        }
        fireEvent(event);
    }

    @RequiredWriteAction
    public void beforeChildMovement(PsiTreeChangeEventImpl event) {
        beforeChange(true);
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.BEFORE_CHILD_MOVEMENT);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "beforeChildMovement: child = " + logPsi(event.getChild()) +
                    ", oldParent = " + logPsi(event.getOldParent()) +
                    ", newParent = " + logPsi(event.getNewParent())
            );
        }
        fireEvent(event);
    }

    @RequiredWriteAction
    public void beforePropertyChange(PsiTreeChangeEventImpl event) {
        beforeChange(true);
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.BEFORE_PROPERTY_CHANGE);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "beforePropertyChange: element = " + logPsi(event.getElement()) +
                    ", propertyName = " + event.getPropertyName() +
                    ", oldValue = " + arrayToString(event.getOldValue())
            );
        }
        fireEvent(event);
    }

    private static Object arrayToString(Object value) {
        return value instanceof Object[] ? Arrays.deepToString((Object[])value) : value;
    }

    @RequiredWriteAction
    public void childAdded(PsiTreeChangeEventImpl event) {
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.CHILD_ADDED);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "childAdded: child = " + logPsi(event.getChild()) +
                    ", parent = " + logPsi(event.getParent())
            );
        }
        fireEvent(event);
        afterChange(true);
    }

    @RequiredWriteAction
    public void childRemoved(PsiTreeChangeEventImpl event) {
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.CHILD_REMOVED);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "childRemoved: child = " + logPsi(event.getChild()) +
                    ", parent = " + logPsi(event.getParent())
            );
        }
        fireEvent(event);
        afterChange(true);
    }

    @RequiredWriteAction
    public void childReplaced(PsiTreeChangeEventImpl event) {
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.CHILD_REPLACED);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "childReplaced: oldChild = " + logPsi(event.getOldChild()) +
                    ", newChild = " + logPsi(event.getNewChild()) +
                    ", parent = " + logPsi(event.getParent())
            );
        }
        fireEvent(event);
        afterChange(true);
    }

    @RequiredWriteAction
    public void childMoved(PsiTreeChangeEventImpl event) {
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.CHILD_MOVED);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "childMoved: child = " + logPsi(event.getChild()) +
                    ", oldParent = " + logPsi(event.getOldParent()) +
                    ", newParent = " + logPsi(event.getNewParent())
            );
        }
        fireEvent(event);
        afterChange(true);
    }

    @RequiredWriteAction
    public void childrenChanged(PsiTreeChangeEventImpl event) {
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.CHILDREN_CHANGED);
        if (LOG.isDebugEnabled()) {
            LOG.debug("childrenChanged: parent = " + logPsi(event.getParent()));
        }
        fireEvent(event);
        afterChange(true);
    }

    @RequiredWriteAction
    public void propertyChanged(PsiTreeChangeEventImpl event) {
        event.setCode(PsiTreeChangeEventImpl.PsiEventType.PROPERTY_CHANGED);
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "propertyChanged: element = " + logPsi(event.getElement()) +
                    ", propertyName = " + event.getPropertyName() +
                    ", oldValue = " + arrayToString(event.getOldValue()) +
                    ", newValue = " + arrayToString(event.getNewValue())
            );
        }
        fireEvent(event);
        afterChange(true);
    }

    public void addTreeChangePreprocessor(PsiTreeChangePreprocessor preprocessor) {
        myTreeChangePreprocessors.add(preprocessor);
    }

    public void removeTreeChangePreprocessor(PsiTreeChangePreprocessor preprocessor) {
        myTreeChangePreprocessors.remove(preprocessor);
    }

    public void addTreeChangePreprocessorBackgroundable(PsiTreeChangePreprocessor preprocessor, Disposable parentDisposable) {
        myTreeChangePreprocessorsBackgroundable.add(preprocessor);
        Disposer.register(parentDisposable, () -> myTreeChangePreprocessorsBackgroundable.remove(preprocessor));
    }

    @RequiredWriteAction
    private void fireEvent(PsiTreeChangeEventImpl event) {
        PsiTreeChangeEventImpl.PsiEventType code = event.getCode();
        boolean isRealTreeChange = code != PsiTreeChangeEventImpl.PsiEventType.PROPERTY_CHANGED
            && code != PsiTreeChangeEventImpl.PsiEventType.BEFORE_PROPERTY_CHANGE;

        PsiFile file = event.getFile();
        if (file == null || file.isPhysical()) {
            Application.get().assertWriteAccessAllowed();
        }
        if (isRealTreeChange) {
            LOG.assertTrue(!myTreeChangeEventIsFiring, "Changes to PSI are not allowed inside event processing");
            myTreeChangeEventIsFiring = true;
        }
        try {
            for (PsiTreeChangePreprocessor preprocessor : myTreeChangePreprocessorsBackgroundable) {
                try {
                    preprocessor.treeChanged(event);
                }
                catch (Throwable e) {
                    LOG.error(e);
                }
            }
            if (!myTreeChangePreprocessors.isEmpty() || !PsiTreeChangePreprocessor.EP_NAME.getExtensionList(myProject).isEmpty()) {
                runWriteActionOnEdtRegardlessOfCurrentThread(() -> {
                    for (PsiTreeChangePreprocessor preprocessor : myTreeChangePreprocessors) {
                        preprocessor.treeChanged(event);
                    }
                    for (PsiTreeChangePreprocessor preprocessor : PsiTreeChangePreprocessor.EP_NAME.getExtensionList(myProject)) {
                        try {
                            preprocessor.treeChanged(event);
                        }
                        catch (Throwable e) {
                            LOG.error(e);
                        }
                    }
                });
            }
            for (PsiTreeChangeListener listener : myTreeChangeListenersBackgroundable) {
                notifyPsiTreeChangeListener(event, listener);
            }
            if (!myTreeChangeListeners.isEmpty()) {
                runWriteActionOnEdtRegardlessOfCurrentThread(() -> {
                    for (PsiTreeChangeListener listener : myTreeChangeListeners) {
                        notifyPsiTreeChangeListener(event, listener);
                    }
                });
            }
        }
        finally {
            if (isRealTreeChange) {
                myTreeChangeEventIsFiring = false;
            }
        }
    }

    /**
     * Runs {@code action} on the UI thread with the write lock handed over to it, or right here when this thread is the UI
     * thread. Without the write lock (a non-physical change) nothing can move to the UI thread, so the action runs in place.
     */
    public static void runWriteActionOnEdtRegardlessOfCurrentThread(Runnable action) {
        Application application = Application.get();
        if (UIAccess.isUIThread() || !application.isWriteAccessAllowed()) {
            action.run();
        }
        else {
            application.getInstance(TransferredWriteActionService.class).runOnEdtWithTransferredWriteActionAndWait(action);
        }
    }

    private static void notifyPsiTreeChangeListener(PsiTreeChangeEventImpl event, PsiTreeChangeListener listener) {
        try {
            switch (event.getCode()) {
                case BEFORE_CHILD_ADDITION:
                    listener.beforeChildAddition(event);
                    break;

                case BEFORE_CHILD_REMOVAL:
                    listener.beforeChildRemoval(event);
                    break;

                case BEFORE_CHILD_REPLACEMENT:
                    listener.beforeChildReplacement(event);
                    break;

                case BEFORE_CHILD_MOVEMENT:
                    listener.beforeChildMovement(event);
                    break;

                case BEFORE_CHILDREN_CHANGE:
                    listener.beforeChildrenChange(event);
                    break;

                case BEFORE_PROPERTY_CHANGE:
                    listener.beforePropertyChange(event);
                    break;

                case CHILD_ADDED:
                    listener.childAdded(event);
                    break;

                case CHILD_REMOVED:
                    listener.childRemoved(event);
                    break;

                case CHILD_REPLACED:
                    listener.childReplaced(event);
                    break;

                case CHILD_MOVED:
                    listener.childMoved(event);
                    break;

                case CHILDREN_CHANGED:
                    listener.childrenChanged(event);
                    break;

                case PROPERTY_CHANGED:
                    listener.propertyChanged(event);
                    break;
            }
        }
        catch (Throwable e) {
            LOG.error(e);
        }
    }

    // The runnables below drop caches which are read from any thread: they run in place, on the thread which changes the PSI,
    // and that thread never waits for the UI thread to run them.

    @Override
    public void registerRunnableToRunOnChange(Runnable runnable) {
        myProject.getMessageBus().connect().subscribe(AnyPsiChangeListenerBackgroundable.class, new AnyPsiChangeListenerBackgroundable() {
            @Override
            public void beforePsiChanged(boolean isPhysical) {
                if (isPhysical) {
                    runnable.run();
                }
            }
        });
    }

    @Override
    public void registerRunnableToRunOnAnyChange(Runnable runnable) { // includes non-physical changes
        myProject.getMessageBus().connect().subscribe(AnyPsiChangeListenerBackgroundable.class, new AnyPsiChangeListenerBackgroundable() {
            @Override
            public void beforePsiChanged(boolean isPhysical) {
                runnable.run();
            }
        });
    }

    @Override
    public void registerRunnableToRunAfterAnyChange(Runnable runnable) { // includes non-physical changes
        myProject.getMessageBus().connect().subscribe(AnyPsiChangeListenerBackgroundable.class, new AnyPsiChangeListenerBackgroundable() {
            @Override
            public void afterPsiChanged(boolean isPhysical) {
                runnable.run();
            }
        });
    }

    @Override
    public void notifyAnyPsiChangeListener(boolean beforeOrAfter, boolean isPhysical) {
        if (beforeOrAfter) {
            beforeChange(isPhysical);
        }
        else {
            afterChange(isPhysical);
        }
    }

    @Override
    public void beforeChange(boolean isPhysical) {
        myProject.getMessageBus().syncPublisher(AnyPsiChangeListenerBackgroundable.class).beforePsiChanged(isPhysical);
        runLegacyAnyPsiChange(isPhysical, () -> myProject.getMessageBus().syncPublisher(AnyPsiChangeListener.class).beforePsiChanged(isPhysical));
    }

    @Override
    public void afterChange(boolean isPhysical) {
        runLegacyAnyPsiChange(isPhysical, () -> myProject.getMessageBus().syncPublisher(AnyPsiChangeListener.class).afterPsiChanged(isPhysical));
        myProject.getMessageBus().syncPublisher(AnyPsiChangeListenerBackgroundable.class).afterPsiChanged(isPhysical);
    }

    /**
     * A legacy subscriber gets a physical change on the UI thread - without one, there is nothing to wait for there. Without the
     * write lock, nothing can move to the UI thread, so the subscriber runs in place, as before the background write action.
     */
    private void runLegacyAnyPsiChange(boolean isPhysical, Runnable action) {
        if (isPhysical && Application.get().isWriteAccessAllowed()) {
            if (myProject.getMessageBus().hasSubscribers(AnyPsiChangeListener.class)) {
                runWriteActionOnEdtRegardlessOfCurrentThread(action);
            }
        }
        else {
            action.run();
        }
    }

    @Override
    public PsiModificationTracker getModificationTracker() {
        return myModificationTracker;
    }

    @Override
    public void startBatchFilesProcessingMode() {
        myBatchFilesProcessingModeCount.incrementAndGet();
    }

    @Override
    public void finishBatchFilesProcessingMode() {
        myBatchFilesProcessingModeCount.decrementAndGet();
        LOG.assertTrue(myBatchFilesProcessingModeCount.get() >= 0);
    }

    @Override
    public boolean isBatchFilesProcessingMode() {
        return myBatchFilesProcessingModeCount.get() > 0;
    }

    @TestOnly
    @RequiredUIAccess
    public void cleanupForNextTest() {
        assert myProject.getApplication().isUnitTestMode();
        myFileManager.cleanupForNextTest();
        WriteAction.run(this::dropPsiCaches);
    }
}
