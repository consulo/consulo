/*
 * Copyright 2000-2024 JetBrains s.r.o. and contributors.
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
import consulo.application.ApplicationManager;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.event.EditorFactoryEvent;
import consulo.codeEditor.event.EditorFactoryListener;
import consulo.codeEditor.markup.EditorGutterArea;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.LineMarkerPresentation;
import consulo.codeEditor.markup.LineMarkerPresentationContext;
import consulo.codeEditor.markup.LineMarkerPresentationProvider;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.diff.internal.DiffImplUtil;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.action.AnAction;
import consulo.util.collection.PeekableIterator;
import consulo.util.collection.PeekableIteratorWrapper;
import consulo.versionControlSystem.internal.LineStatusMarkerPopupFactory;
import consulo.versionControlSystem.internal.VcsChangePresentation;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerListener;
import consulo.versionControlSystem.lineStatus.VcsRange;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manages a single document-level gutter highlighter describing all VCS changed-line markers.
 * Equivalent to JetBrains' {@code LineStatusMarkerRenderer} (outer highlighter lifecycle) combined
 * with its inner {@code LineStatusGutterMarkerRenderer}.
 *
 * <p>Presentations are contributed declaratively through {@link LineMarkerPresentationProvider}: the change
 * type and line range are stated here, and the look is decided per platform.
 *
 * <p>Error-stripe (scrollbar) markers are managed per-range here as well, and are reused across
 * updates whenever their offsets and change type still match.
 *
 * <p>Updates are debounced (100 ms) and run on the UI thread.
 */
public class LineStatusGutterMarkerRenderer {
    private static final Logger LOG = Logger.getInstance(LineStatusGutterMarkerRenderer.class);

    private final LocalLineStatusTrackerImpl myTracker;
    private final Document myDocument;
    private final @Nullable Project myProject;

    /** Controls the lifetime of the update queue, the EditorFactory listener and all highlighters. */
    private final Disposable myDisposable = Disposable.newDisposable();

    private final AtomicBoolean myUpdateScheduled = new AtomicBoolean();
    private final AtomicBoolean myValidateScheduled = new AtomicBoolean();

    /** Single document-wide gutter highlighter. Repainted on demand, recreated only on recovery. */
    private RangeHighlighter myGutterHighlighter;

    /** Error stripe markers, one per range. Owned here, rebuilt on the update queue. */
    private final List<RangeHighlighter> myErrorStripeHighlighters = new ArrayList<>();

    private volatile boolean myDisposed = false;

    // -------------------------------------------------------------------------

    public LineStatusGutterMarkerRenderer(LocalLineStatusTrackerImpl tracker) {
        myTracker = tracker;
        myDocument = tracker.getDocument();
        myProject = tracker.getProject();

        myGutterHighlighter = createGutterHighlighter();

        Disposer.register(myDisposable, () -> {
            myDisposed = true;
            destroyHighlighters();
        });

        // Revalidate existing editors so the gutter allocates the right free-painters area.
        // calcLineMarkerAreaWidth() detects our RIGHT renderer and sets myRightFreePaintersAreaShown=true.
        // Without this the paint area has 0 width and nothing is visible.
        revalidateAllEditors();

        // Also revalidate any editor opened AFTER we are created.
        EditorFactory.getInstance().addEditorFactoryListener(new MyEditorFactoryListener(), myDisposable);

        tracker.addListener(new LineStatusTrackerListener() {
            @Override
            public void onRangesChanged() {
                scheduleUpdate();
            }

            @Override
            public void onBecomingValid() {
                scheduleUpdate();
            }
        });

        scheduleUpdate();
    }

    // -------------------------------------------------------------------------
    // Highlighter lifecycle
    // -------------------------------------------------------------------------

    private RangeHighlighter createGutterHighlighter() {
        MarkupModel markupModel = DocumentMarkupModel.forDocument(myDocument, myProject, true);
        RangeHighlighter h = markupModel.addRangeHighlighter(
            0,
            myDocument.getTextLength(),
            HighlighterLayer.FIRST - 1,
            null,  // no text-attributes; this highlighter is for gutter painting only
            HighlighterTargetArea.LINES_IN_RANGE
        );
        h.setGreedyToLeft(true);
        h.setGreedyToRight(true);
        h.setLineMarkerPresentationProvider(new MyLineMarkerPresentationProvider());
        return h;
    }

    /**
     * Calls {@code revalidateMarkup()} on every editor showing {@link #myDocument}.
     * This triggers {@code calcLineMarkerAreaWidth()} in the gutter, which detects our
     * {@code RIGHT}-positioned renderer and allocates the free-painters area.
     */
    private void revalidateAllEditors() {
        for (Editor editor : EditorFactory.getInstance().getEditors(myDocument)) {
            if (editor instanceof EditorEx) {
                ((EditorEx) editor).getGutterComponentEx().revalidateMarkup();
            }
        }
    }

    /**
     * Schedules a gutter repaint and an error stripe marker rebuild via the merge queue
     * (100 ms debounce). Can be called from any thread; the actual work runs on EDT.
     */
    public void scheduleUpdate() {
        schedule(myUpdateScheduled, () -> ApplicationManager.getApplication().runReadAction(() -> updateHighlighters()));
    }

    /**
     * Recover from an evildoer destroying all the highlighters for the Editor/Project/IDE.
     * IDEA-331139 IDEA-246614
     */
    private void scheduleValidateHighlighter() {
        schedule(myValidateScheduled, () -> {
            if (myDisposed || myGutterHighlighter.isValid()) return;

            LOG.warn("Line marker highlighter was recovered. This incident will be reported.");
            disposeHighlighter(myGutterHighlighter);
            myGutterHighlighter = createGutterHighlighter();
            Application.get().runReadAction(this::updateHighlighters);
        });
    }

    private void schedule(AtomicBoolean scheduled, @RequiredUIAccess Runnable task) {
        if (myDisposed || !scheduled.compareAndSet(false, true)) {
            return;
        }
        AppExecutorUtil.getAppScheduledExecutorService().schedule(
            () -> Application.get().invokeLater(() -> {
                scheduled.set(false);
                if (!myDisposed) {
                    task.run();
                }
            }, ModalityState.any(), () -> myDisposed),
            100,
            TimeUnit.MILLISECONDS
        );
    }

    @RequiredUIAccess
    private void updateHighlighters() {
        if (myDisposed) return;

        if (!myGutterHighlighter.isValid()) {
            scheduleValidateHighlighter();
        }

        repaintGutter();
        updateErrorStripeHighlighters();
    }

    @RequiredUIAccess
    private void updateErrorStripeHighlighters() {
        List<VcsRange> ranges = myTracker.getRanges();
        if (!shouldPaintErrorStripeMarkers() || ranges == null || ranges.isEmpty()) {
            for (RangeHighlighter highlighter : myErrorStripeHighlighters) {
                disposeHighlighter(highlighter);
            }
            myErrorStripeHighlighters.clear();
            return;
        }

        MarkupModel markupModel = DocumentMarkupModel.forDocument(myDocument, myProject, true);
        PeekableIterator<RangeHighlighter> highlighterIt = new PeekableIteratorWrapper<>(myErrorStripeHighlighters.iterator());
        List<RangeHighlighter> newHighlighters = new ArrayList<>();
        List<RangeHighlighter> oldHighlighters = new ArrayList<>();
        for (VcsRange range : ranges) {
            TextRange textRange = DiffImplUtil.getLinesRange(myDocument, range.getLine1(), range.getLine2(), false);
            while (highlighterIt.hasNext() && highlighterIt.peek().getStartOffset() < textRange.getStartOffset()) {
                oldHighlighters.add(highlighterIt.next());
            }
            RangeHighlighter oldHighlighter = highlighterIt.hasNext() ? highlighterIt.peek() : null;
            LineStatusMarkerRenderer.MarkerData oldMarkerData =
                oldHighlighter != null ? oldHighlighter.getUserData(LineStatusMarkerRenderer.TOOLTIP_KEY) : null;
            if (oldHighlighter != null && oldHighlighter.isValid()
                && oldMarkerData != null && oldMarkerData.getType() == range.getType()
                && oldHighlighter.getStartOffset() == textRange.getStartOffset()
                && oldHighlighter.getEndOffset() == textRange.getEndOffset()) {
                // reuse existing highlighter if possible
                newHighlighters.add(oldHighlighter);
                highlighterIt.next();
            }
            else {
                newHighlighters.add(LineStatusMarkerRenderer.createRangeHighlighter(range, textRange, markupModel));
            }
        }

        while (highlighterIt.hasNext()) {
            oldHighlighters.add(highlighterIt.next());
        }

        for (RangeHighlighter highlighter : oldHighlighters) {
            disposeHighlighter(highlighter);
        }

        myErrorStripeHighlighters.clear();
        myErrorStripeHighlighters.addAll(newHighlighters);
    }

    /**
     * @return true if markers in the error stripe (near the scrollbar) should be painted, false otherwise
     */
    private boolean shouldPaintErrorStripeMarkers() {
        return !myTracker.isSilentMode();
    }

    private void disposeHighlighter(RangeHighlighter highlighter) {
        try {
            highlighter.dispose();
        }
        catch (Exception e) {
            LOG.error(e);
        }
    }

    @RequiredUIAccess
    private void repaintGutter() {
        for (Editor editor : EditorFactory.getInstance().getEditors(myDocument)) {
            if (editor instanceof EditorEx) {
                ((EditorEx) editor).getGutterComponentEx().repaint();
            }
        }
    }

    private void destroyHighlighters() {
        if (!myGutterHighlighter.isValid()
            || myGutterHighlighter.getStartOffset() != 0
            || myGutterHighlighter.getEndOffset() != myDocument.getTextLength()) {
            LOG.warn(String.format("Highlighter is damaged for %s, isValid: %s", this, myGutterHighlighter.isValid()));
        }
        disposeHighlighter(myGutterHighlighter);

        for (RangeHighlighter highlighter : myErrorStripeHighlighters) {
            disposeHighlighter(highlighter);
        }
        myErrorStripeHighlighters.clear();
    }

    public void dispose() {
        Disposer.dispose(myDisposable);
    }

    protected LocalLineStatusTrackerImpl getTracker() {
        return myTracker;
    }

    // -------------------------------------------------------------------------
    // -------------------------------------------------------------------------

    protected List<? extends LineMarkerPresentation> paintGutterMarkers(List<VcsRange> ranges, LineMarkerPresentationContext context) {
        return VcsLineMarkerBuilder.buildPresentations(ranges, DefaultFlagsProvider.DEFAULT, context);
    }

    @RequiredUIAccess
    public List<AnAction> createAdditionalToolbarActions(Editor editor,
                                                         VcsRange range,
                                                         @Nullable InputDetails details,
                                                         Disposable popupDisposable) {
        return List.of();
    }

    @RequiredUIAccess
    public @Nullable Component createAdditionalInfoPanel(Editor editor,
                                                         VcsRange range,
                                                         @Nullable InputDetails details,
                                                         Disposable disposable) {
        return null;
    }

    @RequiredUIAccess
    public final void reopenRange(Editor editor, VcsRange range, @Nullable InputDetails details) {
        VcsRange newRange = myTracker.findRange(range);
        if (newRange != null) {
            LineStatusMarkerPopupFactory.getInstance().create(myTracker, editor, newRange).showHintAt(details);
        }
        else {
            LineStatusMarkerPopupPanel.hide(editor);
        }
    }

    // -------------------------------------------------------------------------
    // Gutter marker renderer (inner class)
    // -------------------------------------------------------------------------

    /**
     * Describes every changed-line range as {@link VcsChangePresentation}s; the platform renders them.
     */
    private class MyLineMarkerPresentationProvider implements LineMarkerPresentationProvider {
        @Override
        public Set<EditorGutterArea> getUsedAreas() {
            return Set.of(EditorGutterArea.RIGHT_FREE_PAINTERS);
        }

        @Override
        public List<? extends LineMarkerPresentation> buildPresentations(LineMarkerPresentationContext context) {
            if (myDisposed) {
                return List.of();
            }
            List<VcsRange> ranges = myTracker.getRanges();
            if (ranges == null) {
                return List.of();
            }
            return paintGutterMarkers(ranges, context);
        }

        @Override
        public boolean canDoAction(LineMarkerPresentation presentation, InputDetails details) {
            return !myDisposed && myTracker.isValid() && rangeOf(presentation) != null;
        }

        @Override
        @RequiredUIAccess
        public void doAction(Editor editor, LineMarkerPresentation presentation, InputDetails details) {
            if (myDisposed) {
                return;
            }
            VcsRange range = rangeOf(presentation);
            if (range != null) {
                LineStatusMarkerPopupFactory.getInstance().create(myTracker, editor, range).showHintAt(details);
            }
        }

        private @Nullable VcsRange rangeOf(LineMarkerPresentation presentation) {
            return presentation instanceof VcsChangePresentation change && change.payload() instanceof VcsRange range
                ? range
                : null;
        }
    }

    // -------------------------------------------------------------------------
    // EditorFactory listener – revalidate newly opened editors
    // -------------------------------------------------------------------------

    private class MyEditorFactoryListener implements EditorFactoryListener {
        @Override
        public void editorCreated(EditorFactoryEvent event) {
            Editor editor = event.getEditor();
            if (editor.getDocument() == myDocument && editor instanceof EditorEx) {
                ((EditorEx) editor).getGutterComponentEx().revalidateMarkup();
            }
        }
    }
}
