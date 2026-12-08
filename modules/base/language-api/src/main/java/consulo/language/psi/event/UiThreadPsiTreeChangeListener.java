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
package consulo.language.psi.event;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFileSystemItem;
import consulo.language.psi.PsiManager;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.ModalityState;
import consulo.ui.UIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Gives the changes of the PSI to a listener which works with the UI - a tree view which shows the PSI - without making the
 * thread which changes the PSI wait for the UI thread on every event.
 * <p>
 * A listener of {@link PsiManager#addPsiTreeChangeListener} is called on the UI thread, in the middle of the write action: a
 * commit of a document, which finishes on a background thread, hands its write action over to the UI thread and waits for
 * it, for each node it changes. Here the events which follow a change are collected on the thread of the change and given to
 * the listener on the UI thread later, all at once, in a read action. By then the PSI can have changed again: an event whose
 * elements are no longer valid is not delivered, a later event covers what replaced them.
 * <p>
 * The events which precede a change cannot wait. Those of the file system level - a file or a directory about to be removed,
 * moved or renamed - are given to the listener right away, on the UI thread, when the listener was registered for them; they
 * are rare. The ones which precede a change inside a file are never delivered.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
public final class UiThreadPsiTreeChangeListener implements PsiTreeChangeListener {
    private static final Logger LOG = Logger.getInstance(UiThreadPsiTreeChangeListener.class);

    /**
     * The listener gets the events which follow a change, on the UI thread, later.
     */
    public static void register(Project project, PsiTreeChangeListener listener, Disposable parentDisposable) {
        register(project, listener, false, parentDisposable);
    }

    /**
     * @param beforeFileSystemChanges the listener also gets the events which precede a change of a file or a directory, on the
     *                                UI thread, before the change is made
     */
    public static void register(
        Project project,
        PsiTreeChangeListener listener,
        boolean beforeFileSystemChanges,
        Disposable parentDisposable
    ) {
        UiThreadPsiTreeChangeListener adapter = new UiThreadPsiTreeChangeListener(project, listener, beforeFileSystemChanges);
        Disposer.register(parentDisposable, () -> adapter.myDisposed = true);
        PsiManager.getInstance(project).addPsiTreeChangeListenerBackgroundable(adapter, parentDisposable);
    }

    private final Project myProject;
    private final PsiTreeChangeListener myListener;
    private final boolean myBeforeFileSystemChanges;

    private final Queue<PendingEvent> myPending = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean myFlushScheduled = new AtomicBoolean();
    private volatile boolean myDisposed;

    private UiThreadPsiTreeChangeListener(Project project, PsiTreeChangeListener listener, boolean beforeFileSystemChanges) {
        myProject = project;
        myListener = listener;
        myBeforeFileSystemChanges = beforeFileSystemChanges;
    }

    private record PendingEvent(PsiTreeChangeEvent event, Consumer<PsiTreeChangeListener> delivery, boolean childMustBeValid) {
    }

    // region before the change

    @Override
    public void beforeChildAddition(PsiTreeChangeEvent event) {
        before(event, listener -> listener.beforeChildAddition(event));
    }

    @Override
    public void beforeChildRemoval(PsiTreeChangeEvent event) {
        before(event, listener -> listener.beforeChildRemoval(event));
    }

    @Override
    public void beforeChildReplacement(PsiTreeChangeEvent event) {
        before(event, listener -> listener.beforeChildReplacement(event));
    }

    @Override
    public void beforeChildMovement(PsiTreeChangeEvent event) {
        before(event, listener -> listener.beforeChildMovement(event));
    }

    @Override
    public void beforeChildrenChange(PsiTreeChangeEvent event) {
        before(event, listener -> listener.beforeChildrenChange(event));
    }

    @Override
    public void beforePropertyChange(PsiTreeChangeEvent event) {
        before(event, listener -> listener.beforePropertyChange(event));
    }

    private void before(PsiTreeChangeEvent event, Consumer<PsiTreeChangeListener> delivery) {
        if (!myBeforeFileSystemChanges || myDisposed || !isFileSystemChange(event)) {
            return;
        }

        Runnable deliver = () -> {
            // what happened earlier is seen first
            flush();
            deliver(delivery);
        };

        Application application = myProject.getApplication();
        if (UIAccess.isUIThread() || !application.isWriteAccessAllowed()) {
            deliver.run();
        }
        else {
            application.getInstance(TransferredWriteActionService.class).runOnEdtWithTransferredWriteActionAndWait(deliver);
        }
    }

    private static boolean isFileSystemChange(PsiTreeChangeEvent event) {
        return event.getFile() == null
            || event.getElement() instanceof PsiFileSystemItem
            || event.getChild() instanceof PsiFileSystemItem
            || event.getParent() instanceof PsiDirectory
            || event.getOldParent() instanceof PsiDirectory;
    }

    // endregion

    // region after the change

    @Override
    public void childAdded(PsiTreeChangeEvent event) {
        after(event, listener -> listener.childAdded(event), true);
    }

    @Override
    public void childRemoved(PsiTreeChangeEvent event) {
        after(event, listener -> listener.childRemoved(event), false);
    }

    @Override
    public void childReplaced(PsiTreeChangeEvent event) {
        after(event, listener -> listener.childReplaced(event), false);
    }

    @Override
    public void childMoved(PsiTreeChangeEvent event) {
        after(event, listener -> listener.childMoved(event), true);
    }

    @Override
    public void childrenChanged(PsiTreeChangeEvent event) {
        after(event, listener -> listener.childrenChanged(event), false);
    }

    @Override
    public void propertyChanged(PsiTreeChangeEvent event) {
        after(event, listener -> listener.propertyChanged(event), false);
    }

    private void after(PsiTreeChangeEvent event, Consumer<PsiTreeChangeListener> delivery, boolean childMustBeValid) {
        if (myDisposed) {
            return;
        }

        myPending.add(new PendingEvent(event, delivery, childMustBeValid));
        if (myFlushScheduled.compareAndSet(false, true)) {
            // as the listener called in the middle of a write action was: whatever the UI shows at the moment
            myProject.getApplication().invokeLater(this::flush, ModalityState.any(), myProject.getDisposed());
        }
    }

    private void flush() {
        myFlushScheduled.set(false);

        List<PendingEvent> events = new ArrayList<>();
        for (PendingEvent pending; (pending = myPending.poll()) != null; ) {
            events.add(pending);
        }
        if (events.isEmpty() || myDisposed || myProject.isDisposed()) {
            return;
        }

        ReadAction.run(() -> {
            for (PendingEvent pending : events) {
                if (myDisposed) {
                    return;
                }
                if (isStillValid(pending)) {
                    deliver(pending.delivery());
                }
            }
        });
    }

    private static boolean isStillValid(PendingEvent pending) {
        PsiTreeChangeEvent event = pending.event();
        return isValidOrAbsent(event.getFile())
            && isValidOrAbsent(event.getParent())
            && isValidOrAbsent(event.getNewParent())
            && isValidOrAbsent(event.getElement())
            && (!pending.childMustBeValid() || isValidOrAbsent(event.getChild()));
    }

    private static boolean isValidOrAbsent(@Nullable PsiElement element) {
        return element == null || element.isValid();
    }

    // endregion

    private void deliver(Consumer<PsiTreeChangeListener> delivery) {
        try {
            delivery.accept(myListener);
        }
        catch (Throwable e) {
            if (e instanceof ProcessCanceledException canceled) {
                throw canceled;
            }
            LOG.error(e);
        }
    }
}
