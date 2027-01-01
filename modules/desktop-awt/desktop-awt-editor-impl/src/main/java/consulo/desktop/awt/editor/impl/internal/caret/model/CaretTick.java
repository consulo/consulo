// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

/**
 * All times and durations are in nanoseconds.
 */
public record CaretTick(long now, long frameDuration, CaretSettings settings, long elapsedQuietTime) {
    /**
     * Fraction of the inherited velocity that survives one {@link CaretFrameInterval#MOVEMENT}.
     */
    private static final double VELOCITY_DAMPING_PER_FRAME = 0.75;

    public boolean isWithinQuietPeriod() {
        return elapsedQuietTime < settings.quietPeriod();
    }

    public long remainingQuietTime() {
        return Math.max(settings.quietPeriod() - elapsedQuietTime, CaretFrameInterval.MOVEMENT);
    }

    public long elapsedSince(long startTime) {
        return Math.max(now - startTime, 0);
    }

    /**
     * Fraction of the remaining distance to close during this tick, for an exponential approach with {@code timeConstant}.
     */
    public double approachFactor(long timeConstant) {
        long effectiveTimeConstant = Math.max(timeConstant, CaretFrameInterval.MOVEMENT);
        double elapsedTimeConstants = (double) frameDuration / effectiveTimeConstant;
        return Math.clamp(1.0 - Math.exp(-elapsedTimeConstants), 0.0, 1.0);
    }

    public double velocityDamping() {
        return Math.pow(VELOCITY_DAMPING_PER_FRAME, (double) frameDuration / CaretFrameInterval.MOVEMENT);
    }

    /**
     * Whether a smooth blink in progress must give way to a fully opaque caret.
     */
    public boolean isInterrupted() {
        return isWithinQuietPeriod() || !settings.isBlinking() || !settings.blinksSmoothly();
    }
}
