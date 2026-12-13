// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.ui;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.diff.DiffEditorViewer;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.impl.internal.change.ChangeViewDiffRequestProcessor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class TreeHandlerChangesTreeTracker {
    private static final long UPDATE_DELAY_MS = 100;

    protected final UnifiedChangesTree myTree;
    protected final DiffEditorViewer myEditorViewer;
    protected final ChangesTreeDiffPreviewHandler myHandler;
    /**
     * If true, the viewer will be refreshed on attach and while showing on screen
     * If false, the viewer will be kept up to date at all times
     */
    protected final boolean myUpdateWhileShown;

    private final boolean myIsForceKeepCurrentFileWhileFocused;

    private final Object myQueueLock = new Object();
    private final List<UpdateType> myPendingUpdates = new ArrayList<>();
    private @Nullable ScheduledFuture<?> myPendingFuture;
    private @Nullable UIAccess myUIAccess;

    public TreeHandlerChangesTreeTracker(UnifiedChangesTree tree, DiffEditorViewer editorViewer, ChangesTreeDiffPreviewHandler handler) {
        this(tree, editorViewer, handler, false);
    }

    public TreeHandlerChangesTreeTracker(UnifiedChangesTree tree,
                                         DiffEditorViewer editorViewer,
                                         ChangesTreeDiffPreviewHandler handler,
                                         boolean updateWhileShown) {
        myTree = tree;
        myEditorViewer = editorViewer;
        myHandler = handler;
        myUpdateWhileShown = updateWhileShown;
        myIsForceKeepCurrentFileWhileFocused = editorViewer instanceof ChangeViewDiffRequestProcessor processor
            && processor.forceKeepCurrentFileWhileFocused();

        assert editorViewer instanceof ChangeViewDiffRequestProcessor;
    }

    private void processUpdateBatch(List<UpdateType> batch) {
        if (batch.isEmpty()) {
            return;
        }

        UpdateType mergedUpdate = mergeUpdates(batch);
        updatePreview(mergedUpdate);
    }

    private UpdateType mergeUpdates(List<UpdateType> updateTypes) {
        if (updateTypes.contains(UpdateType.FULL)) {
            return UpdateType.FULL;
        }

        if (myIsForceKeepCurrentFileWhileFocused) {
            if (updateTypes.contains(UpdateType.ON_SELECTION_CHANGE)) {
                return UpdateType.ON_SELECTION_CHANGE;
            }
        }

        return updateTypes.get(updateTypes.size() - 1);
    }

    @RequiredUIAccess
    public void track() {
        Disposable disposable = myEditorViewer;
        myUIAccess = UIAccess.current();

        myTree.addSelectionListener(() -> {
            if (myTree.isModelUpdateInProgress()) {
                updatePreviewLater(UpdateType.ON_MODEL_CHANGE);
            }
            else {
                updatePreviewLater(UpdateType.ON_SELECTION_CHANGE);
            }
        }, disposable);

        myTree.addTreeModelListener(() -> updatePreviewLater(UpdateType.ON_MODEL_CHANGE), disposable);

        if (myIsForceKeepCurrentFileWhileFocused) {
            myTree.addFocusListener(() -> updatePreviewLater(UpdateType.ON_SELECTION_CHANGE), disposable);
        }

        Disposer.register(disposable, this::cancelPending);

        if (myUpdateWhileShown) {
            myEditorViewer.getComponent().addAttachListener(event -> fullUpdatePreviewNow());
            myEditorViewer.getComponent().addDetachListener(event -> cancelPending());
        }
        else {
            fullUpdatePreviewNow();
        }
    }

    /**
     * We do not update in sync because diff might need to take a read lock.
     */
    private void fullUpdatePreviewNow() {
        cancelPending();
        UIAccess uiAccess = myUIAccess;
        if (uiAccess != null) {
            uiAccess.give(() -> updatePreview(UpdateType.FULL));
        }
    }

    public void updatePreviewLater(UpdateType updateType) {
        synchronized (myQueueLock) {
            myPendingUpdates.add(updateType);

            ScheduledFuture<?> future = myPendingFuture;
            if (future != null) {
                future.cancel(false);
            }
            myPendingFuture = AppExecutorUtil.getAppScheduledExecutorService()
                .schedule(this::flushPending, UPDATE_DELAY_MS, TimeUnit.MILLISECONDS);
        }
    }

    private void flushPending() {
        UIAccess uiAccess = myUIAccess;
        if (uiAccess == null || !uiAccess.isValid()) {
            return;
        }
        uiAccess.give(() -> {
            List<UpdateType> batch;
            synchronized (myQueueLock) {
                batch = new ArrayList<>(myPendingUpdates);
                myPendingUpdates.clear();
                myPendingFuture = null;
            }
            processUpdateBatch(batch);
        });
    }

    private void cancelPending() {
        synchronized (myQueueLock) {
            ScheduledFuture<?> future = myPendingFuture;
            if (future != null) {
                future.cancel(false);
            }
            myPendingFuture = null;
            myPendingUpdates.clear();
        }
    }

    @RequiredUIAccess
    private void updatePreview(UpdateType updateType) {
        boolean state = !myUpdateWhileShown || myEditorViewer.getComponent().isVisible();
        if (state) {
            refreshPreview(updateType);
        }
        else {
            clearPreview();
        }
    }

    @RequiredUIAccess
    private void refreshPreview(UpdateType updateType) {
        if (myEditorViewer.isDisposed()) {
            return;
        }
        if (myEditorViewer instanceof ChangeViewDiffRequestProcessor processor) {
            boolean fromModelRefresh = updateType == UpdateType.ON_MODEL_CHANGE;
            processor.refresh(fromModelRefresh);
        }
        else {
            throw new IllegalStateException(String.valueOf(myEditorViewer));
        }
    }

    @RequiredUIAccess
    private void clearPreview() {
        if (myEditorViewer.isDisposed()) {
            return;
        }
        if (myEditorViewer instanceof ChangeViewDiffRequestProcessor processor) {
            processor.clear();
        }
        else {
            throw new IllegalStateException(String.valueOf(myEditorViewer));
        }
    }

    public enum UpdateType {
        FULL,
        ON_SELECTION_CHANGE,
        ON_MODEL_CHANGE
    }
}
