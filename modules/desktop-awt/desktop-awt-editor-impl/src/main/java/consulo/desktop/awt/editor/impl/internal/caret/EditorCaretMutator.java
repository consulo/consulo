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
package consulo.desktop.awt.editor.impl.internal.caret;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Caret;
import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.VisualPosition;
import consulo.desktop.awt.editor.impl.internal.DesktopEditorImpl;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretCursor;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretEasing;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretFrameInterval;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretPlacement;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretRepaintMetrics;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretSettings;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretTick;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.event.DocumentListener;
import consulo.logging.Logger;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.awt.geom.Point2D;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.UnaryOperator;

//   caretMoved() |> updateState { retarget } |> ensureLoop()
//                                                    v
//       loopStep() |> advanceStep() |> current.advance(tick) |> propagateStep() |> editor.repaintCarets()
//           ^
//           |
//           +--- wait for nextDelay, or for a state change, while !step.isIdle
//
//   A settled move has no motion left. It skips the loop:
//   caretMoved() |> updateState { retarget } |> advanceNow(tick) |> advanceStep() |> propagateStep() |> repaintCarets()
public class EditorCaretMutator implements Disposable {
    private static final Logger LOG = Logger.getInstance(EditorCaretMutator.class);

    /**
     * A blink faster than this is a strobe rather than a caret, so the configured period is floored here.
     */
    private static final int MIN_BLINK_PERIOD_MS = 10;

    private final DesktopEditorImpl myEditor;
    private final AtomicReference<CaretAnimationState> myState = new AtomicReference<>(CaretAnimationState.initial());
    private final AtomicBoolean myUpdateCursor = new AtomicBoolean();
    private final AtomicBoolean myMouseIsInDrag = new AtomicBoolean();
    private final AtomicBoolean myGainedFocus = new AtomicBoolean();
    private final Object myLoopLock = new Object();
    private volatile CaretSettings mySettings;
    private volatile boolean myDisposed;
    private @Nullable ScheduledFuture<?> myNextStep;

    public EditorCaretMutator(DesktopEditorImpl editor) {
        myEditor = editor;
        mySettings = caretAnimationSettings();
        editor.getDocument().addDocumentListener(new BulkUpdateListener(), this);
    }

    /**
     * Adopts the settings and the caret measurements of the editor. The view has to reinit its own settings first,
     * because it measures the caret from a font cache that only its own reinit drops.
     */
    @RequiredUIAccess
    public void reinitSettings() {
        mySettings = caretAnimationSettings();
        CaretRepaintMetrics repaintMetrics = myEditor.getCaretRepaintMetrics();
        updateState(state -> state.restartBlink().withRepaintMetrics(repaintMetrics));
        ensureLoop();
    }

    public boolean setEnabled(boolean enabled) {
        CaretCursor previous = updateState(state -> state.withEnabled(enabled)).caretCursor();
        if (previous.isEnabled() != enabled) {
            myEditor.repaintCarets(previous);
        }
        return previous.isEnabled();
    }

    public boolean setVisible(boolean visible) {
        if (visible) {
            myGainedFocus.set(true);
        }
        long now = System.nanoTime();
        CaretCursor previous = updateState(state -> state.withShown(visible, now)).caretCursor();
        boolean visibilityChanged = previous.isShown() != visible;
        boolean becomesFullyOpaque = visible && !previous.isFullyOpaque();
        if (visibilityChanged || becomesFullyOpaque) {
            myEditor.repaintCarets(previous);
        }
        ensureLoop();
        return previous.isShown();
    }

    public void setBlinking(boolean blinking) {
        updateState(blinking ? CaretAnimationState::startBlink : CaretAnimationState::stopBlink);
        ensureLoop();
    }

    public void setMouseIsInDrag(boolean value) {
        myMouseIsInDrag.set(value);
    }

    public void updateCaretCursor() {
        myUpdateCursor.set(true);
        long now = System.nanoTime();
        // a shown caret is marked as active now, which holds the blink off for one quiet period
        // a hidden one is shown at full opacity, without restarting the quiet period
        CaretCursor previous =
            updateState(state -> state.caretCursor().isShown() ? state.withActivityAt(now) : state.showFullyOpaque()).caretCursor();
        if (!previous.isShown()) {
            myEditor.repaintCarets(previous);
        }
    }

    public CaretCursor caretCursor() {
        return myState.get().caretCursor();
    }

    @Override
    public void dispose() {
        myDisposed = true;
        myState.updateAndGet(state -> state.withRunning(false));
        synchronized (myLoopLock) {
            if (myNextStep != null) {
                myNextStep.cancel(false);
                myNextStep = null;
            }
        }
    }

    @RequiredUIAccess
    public void caretMoved() {
        if (!myEditor.isPurePaintingMode() && myUpdateCursor.getAndSet(false)) {
            List<CaretPlacement> placements = myEditor.getCaretModel().getAllCarets().stream().map(this::caretPlacement).toList();
            CaretRepaintMetrics repaintMetrics = myEditor.getCaretRepaintMetrics();
            if (shouldSetCursorPositionImmediately()) {
                caretMovedImmediately(placements, repaintMetrics);
            }
            else {
                caretMovedAnimated(placements, repaintMetrics);
            }
        }
    }

    private void caretMovedAnimated(List<CaretPlacement> placements, CaretRepaintMetrics repaintMetrics) {
        boolean isCaretShown = caretCursor().wantsToBeShown() && myEditor.isCaretShown();
        CaretTick tick = movementTick();
        updateState(state -> state.retarget(placements, tick, isCaretShown, repaintMetrics));
        if (myState.get().isMotionSettled()) {
            advanceNow(tick);
        }
        else {
            ensureLoop();
        }
    }

    private void caretMovedImmediately(List<CaretPlacement> placements, CaretRepaintMetrics repaintMetrics) {
        CaretTick tick = movementTick();
        updateState(state -> state.snapTo(placements, tick, repaintMetrics));
        advanceNow(tick);
    }

    /**
     * Produces one step on the calling thread, so that a settled move appears without waiting for the loop.
     */
    private void advanceNow(CaretTick tick) {
        CaretStep step = advanceStep(false, state -> tick);
        if (!step.isIdle()) {
            ensureLoop();
        }
    }

    /**
     * Changes the state and wakes up a running loop, which may be waiting for a frame that is no longer the next one.
     *
     * @return the previous state
     */
    private CaretAnimationState updateState(UnaryOperator<CaretAnimationState> transition) {
        CaretAnimationState previous = myState.getAndUpdate(transition);
        if (previous.isRunning()) {
            scheduleStep(0);
        }
        return previous;
    }

    private void ensureLoop() {
        if (myDisposed) {
            return;
        }
        boolean wasRunning = myState.getAndUpdate(state -> state.withRunning(true)).isRunning();
        if (!wasRunning) {
            scheduleStep(0);
        }
    }

    private void scheduleStep(long delay) {
        synchronized (myLoopLock) {
            if (myNextStep != null) {
                myNextStep.cancel(false);
            }
            myNextStep = myDisposed
                ? null
                : AppExecutorUtil.getAppScheduledExecutorService().schedule(this::loopStep, delay, TimeUnit.NANOSECONDS);
        }
    }

    private void loopStep() {
        try {
            CaretStep step = advanceStep(true, this::loopTick);
            if (step.isIdle()) {
                return;
            }
            synchronized (myLoopLock) {
                // Wake up when the next frame is due, or right now if somebody else has changed the state meanwhile.
                scheduleStep(myState.get().version() == step.version() ? step.nextDelay() : 0);
            }
        }
        catch (Throwable e) {
            myState.updateAndGet(state -> state.withRunning(false));
            LOG.error("Caret animation failed", e);
        }
    }

    /**
     * Advances the state by one step and publishes the result. Retries until its own write wins, so that a concurrent
     * editor request is never lost.
     */
    private CaretStep advanceStep(boolean stopWhenIdle, Function<CaretAnimationState, CaretTick> computeTick) {
        while (true) {
            CaretAnimationState current = myState.get();
            CaretTick tick = computeTick.apply(current);
            boolean isFrozen = myDisposed || myEditor.getDocument().isInBulkUpdate();
            CaretAnimationState.Advance advance = isFrozen ? current.freeze(tick.now()) : current.advance(tick);
            CaretStep step = advance.step();
            CaretAnimationState next = stopWhenIdle && step.isIdle() ? advance.state().withRunning(false) : advance.state();
            if (myState.compareAndSet(current, next)) {
                propagateStep(current, next, step);
                return step;
            }
        }
    }

    private void propagateStep(CaretAnimationState previousState, CaretAnimationState nextState, CaretStep step) {
        if (myDisposed) {
            return;
        }
        // Erasing the previous locations also erases the carets that were removed, because the caretCursor still holds them.
        if (step.moved()) {
            myEditor.repaintCarets(previousState.caretCursor());
        }
        if (step.moved() || step.opacityChanged()) {
            myEditor.repaintCarets(nextState.caretCursor());
        }
    }

    /**
     * The tick of a loop frame, whose duration is however long the previous frame actually took.
     */
    private CaretTick loopTick(CaretAnimationState state) {
        long now = System.nanoTime();
        return new CaretTick(now, state.frameDurationAt(now), mySettings, state.caretCursor().quietTimeAt(now));
    }

    private CaretTick movementTick() {
        long now = System.nanoTime();
        return new CaretTick(now, CaretFrameInterval.MOVEMENT, mySettings, caretCursor().quietTimeAt(now));
    }

    private boolean shouldSetCursorPositionImmediately() {
        return myGainedFocus.getAndSet(false) || myMouseIsInDrag.get() || !myEditor.getSettings().isAnimatedCaret();
    }

    private CaretSettings caretAnimationSettings() {
        EditorSettings settings = myEditor.getSettings();
        int blinkPeriod = Math.max(settings.getCaretBlinkPeriod(), MIN_BLINK_PERIOD_MS);
        int moveDuration = Math.max(Registry.intValue("editor.smooth.caret.duration"), 1);
        CaretEasing easing = switch (settings.getCaretEasing()) {
            case NINJA -> CaretEasing.SNAPPY;
            case EASE -> CaretEasing.GLIDING;
        };
        return new CaretSettings(
            TimeUnit.MILLISECONDS.toNanos(blinkPeriod),
            settings.isBlinkCaret(),
            settings.isSmoothCaretBlinking(),
            easing,
            TimeUnit.MILLISECONDS.toNanos(moveDuration)
        );
    }

    /**
     * Measures where the caret has to be painted right now.
     */
    private CaretPlacement caretPlacement(Caret caret) {
        boolean isRtl = caret.isAtRtlLocation();
        VisualPosition visualPosition = caret.getVisualPosition();
        Point2D origin = myEditor.visualPositionToPoint2D(visualPosition.leanRight(!isRtl));
        boolean isAtBoundary = !isRtl && myEditor.getInlayModel().hasInlineElementAt(visualPosition);
        return new CaretPlacement(
            caret,
            origin.getX(),
            origin.getY(),
            caret.getLogicalPosition(),
            visualColumnAdjustment(caret),
            isAtBoundary,
            caretWidth(visualPosition, origin.getX(), isRtl, isAtBoundary),
            isRtl
        );
    }

    /**
     * How wide the caret is: the distance to the neighbouring column, capped at one space where an inline inlay makes
     * that distance arbitrarily wide.
     */
    private float caretWidth(VisualPosition visualPosition, double originX, boolean isRtl, boolean isAtBoundary) {
        Point2D neighbour = myEditor.visualPositionToPoint2D(nextColumn(visualPosition, isRtl));
        float spanWidth = (float) Math.abs(neighbour.getX() - originX);
        return isAtBoundary ? Math.min(spanWidth, (float) Math.ceil(myEditor.myView.getPlainSpaceWidth())) : spanWidth;
    }

    /**
     * The column the caret spans towards, which is the previous one in right-to-left text.
     */
    private static VisualPosition nextColumn(VisualPosition position, boolean isRtl) {
        return new VisualPosition(position.line, Math.max(0, position.column + (isRtl ? -1 : 1)), isRtl);
    }

    /**
     * How far the caret sits from the start of the visual line its logical position maps to.
     */
    private int visualColumnAdjustment(Caret caret) {
        VisualPosition visualPosition = caret.getVisualPosition();
        VisualPosition anchor = myEditor.logicalToVisualPosition(caret.getLogicalPosition());
        boolean onAnchorLine = anchor.line == visualPosition.line;
        return onAnchorLine ? Math.max(0, visualPosition.column - anchor.column) : 0;
    }

    private class BulkUpdateListener implements DocumentListener {
        @Override
        public void bulkUpdateStarting(Document document) {
            CaretTick tick = movementTick();
            updateState(state -> state.settle(tick));
            advanceNow(tick);
        }
    }
}
