// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

/**
 * All durations are in nanoseconds.
 */
public final class CaretSettings {
    /**
     * A fade reads as slower than a hard toggle of the same length, so the visual half period is stretched by this.
     */
    private static final double VISUAL_BLINK_PERIOD_FACTOR = 1.2;

    private final long myBlinkPeriod;
    private final boolean myIsBlinking;
    private final boolean myBlinksSmoothly;
    private final CaretEasing myEasing;
    private final long myMoveDuration;
    private final long myFadeDuration;
    private final long myMoveTimeConstant;
    private final int myEasingFrameCount;

    public CaretSettings(long blinkPeriod, boolean isBlinking, boolean blinksSmoothly, CaretEasing easing, long moveDuration) {
        myBlinkPeriod = blinkPeriod;
        myIsBlinking = isBlinking;
        myBlinksSmoothly = blinksSmoothly;
        myEasing = easing;
        myMoveDuration = moveDuration;
        myFadeDuration = (long) (blinkPeriod * VISUAL_BLINK_PERIOD_FACTOR / 2);
        myMoveTimeConstant = easing.timeConstant(moveDuration);
        myEasingFrameCount = Math.max((int) Math.ceil((double) moveDuration / CaretFrameInterval.MOVEMENT), 1);
    }

    public long blinkPeriod() {
        return myBlinkPeriod;
    }

    public boolean isBlinking() {
        return myIsBlinking;
    }

    public boolean blinksSmoothly() {
        return myBlinksSmoothly;
    }

    public CaretEasing easing() {
        return myEasing;
    }

    public long moveDuration() {
        return myMoveDuration;
    }

    /**
     * How many frames a whole move takes.
     */
    public int easingFrameCount() {
        return myEasingFrameCount;
    }

    public long fadeDuration() {
        return myFadeDuration;
    }

    public long moveTimeConstant() {
        return myMoveTimeConstant;
    }

    public long quietPeriod() {
        return myBlinkPeriod;
    }

    public long holdDuration() {
        return myFadeDuration;
    }
}
