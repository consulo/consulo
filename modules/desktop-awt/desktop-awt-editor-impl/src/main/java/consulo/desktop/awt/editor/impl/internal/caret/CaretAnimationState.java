// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret;

import consulo.desktop.awt.editor.impl.internal.caret.blink.CaretBlinkMachine;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretCursor;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretFrameInterval;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretPlacement;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretRectangle;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretRepaintMetrics;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretTick;
import consulo.desktop.awt.editor.impl.internal.caret.motion.CaretMotionMachine;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The whole animation state of one editor: where the carets are heading, how they blink, and the caretCursor the painter
 * reads. Every transition returns a new instance with a higher {@link #version}, so a concurrent writer is always detectable.
 */
record CaretAnimationState(
    CaretMotionMachine motion,
    CaretBlinkMachine blink,
    CaretRepaintMetrics repaintMetrics,
    CaretCursor caretCursor,
    long lastFrameAt,
    boolean isRunning,
    long version
) {
    record Advance(CaretAnimationState state, CaretStep step) {
    }

    static CaretAnimationState initial() {
        return new CaretAnimationState(
            CaretMotionMachine.DORMANT,
            CaretBlinkMachine.DORMANT,
            CaretRepaintMetrics.EMPTY,
            CaretCursor.INITIAL,
            System.nanoTime(),
            false,
            0
        );
    }

    boolean isMotionSettled() {
        return motion.isSettled();
    }

    /**
     * How long the previous frame actually took, floored at one frame interval so that a long pause does not make the
     * next frame jump.
     */
    long frameDurationAt(long now) {
        return Math.max(now - lastFrameAt, CaretFrameInterval.MOVEMENT);
    }

    CaretAnimationState retarget(
        List<CaretPlacement> placements,
        CaretTick tick,
        boolean isCaretShown,
        CaretRepaintMetrics repaintMetrics
    ) {
        return next(motion.retarget(placements, tick, isCaretShown), blink, repaintMetrics, caretCursor);
    }

    CaretAnimationState snapTo(List<CaretPlacement> placements, CaretTick tick, CaretRepaintMetrics repaintMetrics) {
        return next(motion.snapTo(placements, tick), blink, repaintMetrics, caretCursor);
    }

    CaretAnimationState settle(CaretTick tick) {
        return next(motion.settle(tick), blink, repaintMetrics, caretCursor);
    }

    CaretAnimationState startBlink() {
        return withBlink(blink.start());
    }

    CaretAnimationState stopBlink() {
        return withBlink(blink.stop());
    }

    CaretAnimationState restartBlink() {
        return withBlink(blink.restart());
    }

    CaretAnimationState withRepaintMetrics(CaretRepaintMetrics repaintMetrics) {
        if (repaintMetrics.equals(this.repaintMetrics)) {
            return this;
        }
        return next(motion, blink, repaintMetrics, caretCursor.withRepaintMetrics(repaintMetrics));
    }

    CaretAnimationState withEnabled(boolean enabled) {
        CaretCursor nextCaretCursor = caretCursor.withEnabled(enabled);
        return nextCaretCursor == caretCursor ? this : withCaretCursor(nextCaretCursor);
    }

    CaretAnimationState withShown(boolean shown, long now) {
        return next(motion, shown ? blink.start() : blink.stop(), repaintMetrics, caretCursor.withShown(shown, now));
    }

    CaretAnimationState showFullyOpaque() {
        return withCaretCursor(caretCursor.shownFullyOpaque());
    }

    CaretAnimationState withActivityAt(long activityAt) {
        return withCaretCursor(caretCursor.withActivityAt(activityAt));
    }

    CaretAnimationState withRunning(boolean running) {
        if (running == isRunning) {
            return this;
        }
        return new CaretAnimationState(motion, blink, repaintMetrics, caretCursor, lastFrameAt, running, version + 1);
    }

    /**
     * Holds the animation where it is, for example while a bulk document update runs.
     */
    Advance freeze(long now) {
        CaretAnimationState frozen =
            new CaretAnimationState(motion, blink, repaintMetrics, caretCursor, now, isRunning, version + 1);
        return new Advance(frozen, new CaretStep(false, false, CaretFrameInterval.INFINITE, frozen.version));
    }

    Advance advance(CaretTick tick) {
        CaretMotionMachine.Advance nextMotion = motion.advance(tick);
        CaretBlinkMachine.Advance nextBlink = blink.advance(tick);
        boolean moved = nextMotion.step().moved();
        @Nullable List<CaretRectangle> movedLocations = moved ? nextMotion.machine().locations() : null;
        CaretCursor nextCaretCursor =
            caretCursor.withStep(movedLocations, nextBlink.step().opacity(), tick.now(), repaintMetrics);
        CaretAnimationState nextState = new CaretAnimationState(
            nextMotion.machine(),
            nextBlink.machine(),
            repaintMetrics,
            nextCaretCursor,
            tick.now(),
            isRunning,
            version + 1
        );
        CaretStep step = new CaretStep(
            moved,
            nextCaretCursor.opacityDiffersFrom(caretCursor),
            Math.min(nextMotion.step().nextDelay(), nextBlink.step().nextDelay()),
            nextState.version
        );
        return new Advance(nextState, step);
    }

    private CaretAnimationState withBlink(CaretBlinkMachine blink) {
        return next(motion, blink, repaintMetrics, caretCursor);
    }

    private CaretAnimationState withCaretCursor(CaretCursor caretCursor) {
        return next(motion, blink, repaintMetrics, caretCursor);
    }

    private CaretAnimationState next(
        CaretMotionMachine motion,
        CaretBlinkMachine blink,
        CaretRepaintMetrics repaintMetrics,
        CaretCursor caretCursor
    ) {
        return new CaretAnimationState(motion, blink, repaintMetrics, caretCursor, lastFrameAt, isRunning, version + 1);
    }
}
