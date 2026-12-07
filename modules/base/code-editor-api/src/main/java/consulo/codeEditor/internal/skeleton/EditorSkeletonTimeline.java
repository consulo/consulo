// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.skeleton;

/**
 * The skeleton timeline: the blocks fade in over {@code fadeInMs}, and then they pulse with the period {@code pulseDurationMs}.
 * <p>
 * The fade starts at the background and ends at full contrast with zero speed, so the pulse starts at its peak without a jump.
 * The pulse runs only when {@code pulseEnabled} is true and {@code pulseDurationMs} is positive.
 * A {@code fadeInMs} of zero or less gives full contrast at once.
 */
public final class EditorSkeletonTimeline {
    public static final long DEFAULT_FADE_IN_MS = 1000;
    public static final long DEFAULT_PULSE_DURATION_MS = 1500;

    private static final double PULSE_MIN_OPACITY = 0.3;
    private static final double PULSE_AMPLITUDE = 0.35;
    private static final double PULSE_PHASE_SHIFT = 0.75;

    private final long myFadeInMs;
    private final boolean myPulseEnabled;
    private final long myPulseDurationMs;

    public EditorSkeletonTimeline(long fadeInMs, boolean pulseEnabled, long pulseDurationMs) {
        myFadeInMs = fadeInMs;
        myPulseEnabled = pulseEnabled && pulseDurationMs > 0;
        myPulseDurationMs = pulseDurationMs;
    }

    /**
     * Returns the state of the blocks at {@code elapsedMs} after the start of the fade-in.
     * The result depends only on {@code elapsedMs}.
     */
    public EditorSkeletonFrameState stateAt(long elapsedMs) {
        double fadeProgress = fadeInProgress(elapsedMs);
        if (fadeProgress < 1.0 || !myPulseEnabled) {
            return new EditorSkeletonFrameState(fadeProgress, 1.0);
        }
        long pulseElapsedMs = elapsedMs - Math.max(myFadeInMs, 0);
        return new EditorSkeletonFrameState(1.0, pulseOpacity(pulseElapsedMs));
    }

    private double fadeInProgress(long elapsedMs) {
        if (myFadeInMs <= 0) {
            return 1.0;
        }
        return easeInOut((double) Math.clamp(elapsedMs, 0, myFadeInMs) / (double) myFadeInMs);
    }

    private double pulseOpacity(long pulseElapsedMs) {
        double phase = (double) (pulseElapsedMs % myPulseDurationMs) / (double) myPulseDurationMs;
        return PULSE_MIN_OPACITY + PULSE_AMPLITUDE * (Math.sin(2 * Math.PI * (phase - PULSE_PHASE_SHIFT)) + 1);
    }

    private static double easeInOut(double fraction) {
        if (fraction < 0.5) {
            return 4 * fraction * fraction * fraction;
        }
        double rest = -2 * fraction + 2;
        return 1 - rest * rest * rest / 2;
    }
}
