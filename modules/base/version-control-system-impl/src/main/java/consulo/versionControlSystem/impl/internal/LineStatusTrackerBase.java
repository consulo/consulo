// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.versionControlSystem.impl.internal;

import consulo.application.Application;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.util.LineOffsetsUtil;
import consulo.diff.util.Side;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.internal.DocumentFactory;
import consulo.document.util.TextRange;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.UndoConfirmationPolicy;
import consulo.undoRedo.util.UndoUtil;
import consulo.util.dataholder.Key;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerI;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerListener;
import consulo.versionControlSystem.lineStatus.RangeExclusionState;
import consulo.versionControlSystem.lineStatus.VcsRange;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.util.RangesBuilder;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Base implementation of {@link LineStatusTrackerI}.
 *
 * <p>Uses {@link DocumentTracker} to manage the two-document diff (VCS vs. current)
 * and receive change notifications via {@link DocumentTracker.Handler}.
 *
 * <ul>
 *   <li>{@link DocumentTracker} owns document listening, dirty tracking, freeze/unfreeze,
 *       and diff computation.</li>
 *   <li>{@link VcsRange}s are derived from the tracker blocks on demand by
 *       {@link LineStatusTrackerBlockOperations} — there is no cached range list.</li>
 *   <li>This class fires {@link LineStatusTrackerListener} events. Highlighters are owned by the
 *       renderer, which reacts to those events on EDT.</li>
 * </ul>
 */
public abstract class LineStatusTrackerBase implements LineStatusTrackerI {
    protected static final Logger LOG = Logger.getInstance(LineStatusTrackerBase.class);

    private static final Key<Boolean> VCS_DOCUMENT_KEY = Key.create("LineStatusTrackerBase.VCS_DOCUMENT_KEY");
    public static final Key<Boolean> SEPARATE_UNDO_STACK = Key.create("LineStatusTrackerBase.SEPARATE_UNDO_STACK");

    protected final @Nullable Project myProject;
    protected final Document myDocument;     // current / working document
    protected final Document myVcsDocument;  // VCS / base document

    protected final Application myApplication;

    protected final Disposable myDisposable = Disposable.newDisposable("LineStatusTrackerBase");
    protected final DocumentTracker.Lock myLock = new DocumentTracker.Lock();

    protected final LineStatusTrackerBlockOperations<VcsRange, DocumentTracker.Block> blockOperations;

    /**
     * DocumentTracker manages: document listening, dirty-state, freeze, diff computation.
     * document1 = LEFT = VCS, document2 = RIGHT = current.
     */
    protected final DocumentTracker myDocumentTracker;

    private boolean myReleased;
    private boolean myInitialized;

    /**
     * Listeners notified when ranges are rebuilt or the tracker becomes valid.
     */
    protected final List<LineStatusTrackerListener> myListeners = new CopyOnWriteArrayList<>();

    public LineStatusTrackerBase(@Nullable Project project, Document document) {
        myProject = project;
        myDocument = document;
        myApplication = Application.get();

        myVcsDocument = createVcsDocument(document);

        blockOperations = new MyBlockOperations(myLock);
        // LEFT = VCS/base, RIGHT = current working document
        myDocumentTracker = new DocumentTracker(myVcsDocument, myDocument, myLock);

        Disposer.register(myDisposable, myDocumentTracker);

        myDocumentTracker.addHandler(new MyDocumentTrackerHandler());
    }

    public Disposable getDisposable() {
        return myDisposable;
    }

    public LineStatusTrackerBlockOperations<VcsRange, DocumentTracker.Block> getBlockOperations() {
        return blockOperations;
    }

    public DocumentTracker getDocumentTracker() {
        return myDocumentTracker;
    }

    public boolean isInitialized() {
        return myInitialized;
    }

    public List<DocumentTracker.Block> getBlocks() {
        return myDocumentTracker.getBlocks();
    }

    @RequiredUIAccess
    protected boolean isDetectWhitespaceChangedLines() {
        return false;
    }

    /**
     * Prevent "trim trailing spaces for modified lines on save" from re-applying just reverted changes.
     */
    protected boolean isClearLineModificationFlagOnRollback() {
        return false;
    }

    protected abstract VcsRange toRange(DocumentTracker.Block block);

    /**
     * Subclasses that track a specific file should override this.
     * Returns {@code null} by default (e.g. for in-memory / diff-viewer trackers).
     */
    @Override
    public @Nullable VirtualFile getVirtualFile() {
        return null;
    }

    /**
     * Returns the current ranges, or {@code null} if not valid.
     * Calling this twice without holding a read-lock can return different results.
     */
    @Override
    public @Nullable List<VcsRange> getRanges() {
        return blockOperations.getRanges();
    }

    @RequiredUIAccess
    protected void setBaseRevisionContent(CharSequence vcsContent, @Nullable Runnable beforeUnfreeze) {
        UIAccess.assertIsUIThread();
        if (myReleased) {
            return;
        }

        myDocumentTracker.doFrozen(Side.LEFT, () -> {
            updateDocument(Side.LEFT, document -> document.setText(vcsContent));

            if (beforeUnfreeze != null) {
                beforeUnfreeze.run();
            }
        });

        if (!myInitialized) {
            myInitialized = true;
            updateHighlighters();
        }

        if (isValid()) {
            fireBecomingValid();
        }
    }

    @RequiredUIAccess
    public void dropBaseRevision() {
        UIAccess.assertIsUIThread();
        if (myReleased || !myInitialized) {
            return;
        }

        myInitialized = false;
        updateHighlighters();

        myDocumentTracker.doFrozen(() -> updateDocument(Side.LEFT, document -> {
            document.setText(myDocument.getImmutableCharSequence());
            myDocumentTracker.setFrozenState(Collections.emptyList());
        }));
    }

    public void release() {
        Runnable runnable = () -> {
            if (myReleased) {
                return;
            }
            myReleased = true;

            Disposer.dispose(myDisposable);
            myListeners.clear();
        };

        if (!myApplication.isDispatchThread() || myLock.isHeldByCurrentThread()) {
            myApplication.invokeLater(runnable);
        }
        else {
            runnable.run();
        }
    }

    @RequiredUIAccess
    protected boolean updateDocument(Side side, Consumer<Document> task) {
        return updateDocument(side, LocalizeValue.empty(), task);
    }

    @RequiredUIAccess
    protected boolean updateDocument(Side side, LocalizeValue commandName, Consumer<Document> task) {
        Document affectedDocument = side.isLeft() ? myVcsDocument : myDocument;
        return updateDocument(myProject, affectedDocument, commandName, task);
    }

    @RequiredUIAccess
    @Override
    public void doFrozen(Runnable task) {
        myDocumentTracker.doFrozen(task);
    }

    @Override
    public <T> T readLock(Callable<T> task) {
        return myDocumentTracker.readLock(() -> {
            try {
                return task.call();
            }
            catch (RuntimeException e) {
                throw e;
            }
            catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private class MyBlockOperations extends LineStatusTrackerBlockOperations<VcsRange, DocumentTracker.Block> {
        MyBlockOperations(DocumentTracker.Lock lock) {
            super(lock);
        }

        @Override
        protected @Nullable List<DocumentTracker.Block> getBlocks() {
            return isValid() ? LineStatusTrackerBase.this.getBlocks() : null;
        }

        @Override
        protected VcsRange toRange(DocumentTracker.Block block) {
            return LineStatusTrackerBase.this.toRange(block);
        }
    }

    private class MyDocumentTrackerHandler implements DocumentTracker.Handler {
        @Override
        public void afterBulkRangeChange(boolean isDirty) {
            updateHighlighters();
        }

        @Override
        public void onUnfreeze(Side side) {
            updateHighlighters();

            if (isValid()) {
                fireBecomingValid();
            }
        }
    }

    protected abstract class InnerRangesDocumentTrackerHandler implements DocumentTracker.Handler {
        protected abstract @Nullable List<VcsRange.InnerRange> getInnerRanges(DocumentTracker.Block block);

        protected abstract void setInnerRanges(DocumentTracker.Block block, @Nullable List<VcsRange.InnerRange> innerRanges);

        protected abstract boolean isDetectWhitespaceChangedLines();

        @Override
        public void onRangeShifted(DocumentTracker.Block before, DocumentTracker.Block after) {
            setInnerRanges(after, getInnerRanges(before));
        }

        @Override
        public void afterBulkRangeChange(boolean isDirty) {
            if (!isDirty) {
                updateMissingInnerRanges();
            }
        }

        @Override
        public void onUnfreeze(Side side) {
            updateMissingInnerRanges();
        }

        private void updateMissingInnerRanges() {
            if (!isDetectWhitespaceChangedLines()) {
                return;
            }
            if (myDocumentTracker.isFrozen()) {
                return;
            }

            for (DocumentTracker.Block block : getBlocks()) {
                if (getInnerRanges(block) == null) {
                    setInnerRanges(block, calcInnerRanges(block));
                }
            }
        }

        @RequiredUIAccess
        public void resetInnerRanges() {
            myLock.write(() -> {
                if (isDetectWhitespaceChangedLines()) {
                    for (DocumentTracker.Block block : getBlocks()) {
                        setInnerRanges(block, calcInnerRanges(block));
                    }
                }
                else {
                    for (DocumentTracker.Block block : getBlocks()) {
                        setInnerRanges(block, null);
                    }
                }
            });
        }

        private @Nullable List<VcsRange.InnerRange> calcInnerRanges(DocumentTracker.Block block) {
            if (block.getStart() == block.getEnd() || block.getVcsStart() == block.getVcsEnd()) {
                return null;
            }
            return RangesBuilder.createInnerRanges(block.getRange(),
                myVcsDocument.getImmutableCharSequence(), myDocument.getImmutableCharSequence(),
                LineOffsetsUtil.create(myVcsDocument), LineOffsetsUtil.create(myDocument));
        }
    }

    protected void updateHighlighters() {
        for (LineStatusTrackerListener listener : myListeners) {
            listener.onRangesChanged();
        }
    }

    private void fireBecomingValid() {
        for (LineStatusTrackerListener listener : myListeners) {
            listener.onBecomingValid();
        }
    }

    @Override
    public boolean isOperational() {
        return myLock.read(() -> myInitialized && !myReleased);
    }

    @Override
    public boolean isValid() {
        return myLock.read(() -> isOperational() && !myDocumentTracker.isFrozen());
    }

    @Override
    public boolean isReleased() {
        return myReleased;
    }

    @Override
    public @Nullable Project getProject() {
        return myProject;
    }

    @Override
    public Document getDocument() {
        return myDocument;
    }

    @Override
    public Document getVcsDocument() {
        return myVcsDocument;
    }

    @Override
    public @Nullable VcsRange findRange(VcsRange range) {
        return blockOperations.findRange(range);
    }

    @Override
    public @Nullable VcsRange getNextRange(int line) {
        return blockOperations.getNextRange(line);
    }

    @Override
    public @Nullable VcsRange getPrevRange(int line) {
        return blockOperations.getPrevRange(line);
    }

    @Override
    public @Nullable VcsRange getNextRange(VcsRange range) {
        return blockOperations.getNextRange(range);
    }

    @Override
    public @Nullable VcsRange getPrevRange(VcsRange range) {
        return blockOperations.getPrevRange(range);
    }

    @Override
    public @Nullable List<VcsRange> getRangesForLines(BitSet lines) {
        return blockOperations.getRangesForLines(lines);
    }

    @Override
    public @Nullable VcsRange getRangeForLine(int line) {
        return blockOperations.getRangeForLine(line);
    }

    @Override
    public boolean isLineModified(int line) {
        return blockOperations.isLineModified(line);
    }

    @Override
    public boolean isRangeModified(int line1, int line2) {
        return blockOperations.isRangeModified(line1, line2);
    }

    @Override
    public int transferLineToFromVcs(int line, boolean approximate) {
        return blockOperations.transferLineFromVcs(line, approximate);
    }

    @Override
    public int transferLineToVcs(int line, boolean approximate) {
        return blockOperations.transferLineToVcs(line, approximate);
    }

    @RequiredUIAccess
    public void rollbackChanges(VcsRange range) {
        DocumentTracker.Block newRange = blockOperations.findBlock(range);
        if (newRange != null) {
            runBulkRollback(block -> block == newRange ? RangeExclusionState.Included.INSTANCE : RangeExclusionState.Excluded.INSTANCE);
        }
    }

    @RequiredUIAccess
    public void rollbackChanges(BitSet lines) {
        runBulkRollback(block -> LineStatusTrackerBlockOperations.isSelectedByLine(block, lines)
            ? RangeExclusionState.Included.INSTANCE
            : RangeExclusionState.Excluded.INSTANCE);
    }

    @RequiredUIAccess
    protected void runBulkRollback(Function<DocumentTracker.Block, RangeExclusionState> condition) {
        if (!isValid()) {
            return;
        }

        updateDocument(Side.RIGHT, VcsLocalize.commandNameRollbackChange(), document -> {
            myDocumentTracker.partiallyApplyBlocks(Side.RIGHT, condition, (appliedRange, shift) -> {
                int start = appliedRange.start2() + shift;
                int length = appliedRange.end1() - appliedRange.start1();
                fireLinesUnchanged(start, start + length);
            });
        });
    }

    private void fireLinesUnchanged(int startLine, int endLine) {
        if (isClearLineModificationFlagOnRollback()) {
            DiffImplUtil.clearLineModificationFlags(myDocument, startLine, endLine);
        }
    }

    @Override
    public void addListener(LineStatusTrackerListener listener) {
        myListeners.add(listener);
    }

    @Override
    public void removeListener(LineStatusTrackerListener listener) {
        myListeners.remove(listener);
    }

    protected abstract DocumentTracker.BlockData getOurData(DocumentTracker.Block block);

    public CharSequence getCurrentContent(VcsRange range) {
        TextRange textRange = getCurrentTextRange(range);
        return myDocument.getImmutableCharSequence()
            .subSequence(textRange.getStartOffset(), textRange.getEndOffset());
    }

    @Override
    public CharSequence getVcsContent(VcsRange range) {
        TextRange textRange = getVcsTextRange(range);
        return myVcsDocument.getImmutableCharSequence()
            .subSequence(textRange.getStartOffset(), textRange.getEndOffset());
    }

    @Override
    public TextRange getCurrentTextRange(VcsRange range) {
        return myLock.read(() -> {
            assert isValid();
            return DiffImplUtil.getLinesRange(myDocument, range.getLine1(), range.getLine2());
        });
    }

    @Override
    public TextRange getVcsTextRange(VcsRange range) {
        return myLock.read(() -> {
            assert isValid();
            return DiffImplUtil.getLinesRange(myVcsDocument, range.getVcsLine1(), range.getVcsLine2());
        });
    }

    public static Document createVcsDocument(Document originalDocument) {
        return createVcsDocument(originalDocument.getImmutableCharSequence());
    }

    public static Document createVcsDocument(CharSequence content) {
        Document result = DocumentFactory.getInstance().createDocument(content, true);
        UndoUtil.disableUndoFor(result);
        result.putUserData(VCS_DOCUMENT_KEY, true);
        result.setReadOnly(true);
        return result;
    }

    @RequiredUIAccess
    public static boolean updateDocument(@Nullable Project project,
                                         Document document,
                                         LocalizeValue commandName,
                                         Consumer<Document> task) {
        if (DiffImplUtil.isUserDataFlagSet(VCS_DOCUMENT_KEY, document)) {
            document.setReadOnly(false);
            try {
                task.accept(document);
                return true;
            }
            finally {
                document.setReadOnly(true);
            }
        }
        else {
            boolean isSeparateUndoStack = DiffImplUtil.isUserDataFlagSet(SEPARATE_UNDO_STACK, document);
            return DiffImplUtil.executeWriteCommand(project, document, commandName, null, UndoConfirmationPolicy.DEFAULT, false,
                !isSeparateUndoStack, () -> task.accept(document));
        }
    }

    @Override
    public String toString() {
        VirtualFile file = getVirtualFile();
        return getClass().getName() + "(" +
            "file=" +
            (file != null
                ? file.getPath() + (!file.isInLocalFileSystem() ? "@" + file : "") + "@" + Integer.toHexString(file.hashCode())
                : null) +
            ", document=" + myDocument + "@" + Integer.toHexString(myDocument.hashCode()) +
            ", isReleased=" + myReleased +
            ")" +
            "@" + Integer.toHexString(hashCode());
    }
}
