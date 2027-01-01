// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

public enum CaretEasing {
    SNAPPY {
        @Override
        public double apply(double progress) {
            double root = Math.cbrt(progress);
            return 3 * root - 3 * Math.pow(root, 2) + progress;
        }
    },

    GLIDING {
        @Override
        public double apply(double progress) {
            // Horner form of rounded Hermite + α, β approx of cubic-bezier(0.25,0.1,0.25,1.0); monotone on [0,1], max dev ≈ 0.0176.
            return progress * ((((-5.4 * progress + 17.6) * progress - 20.6) * progress + 9.0) * progress + 0.4);
        }
    };

    /**
     * Progress at which an exponential approach is considered to have matched the easing curve.
     */
    private static final double MATCHED_PROGRESS = 0.9;

    /**
     * How many time constants an exponential approach needs to reach {@link #MATCHED_PROGRESS}.
     */
    private static final double TIME_CONSTANTS_TO_MATCH = -Math.log(1.0 - MATCHED_PROGRESS);

    private static final int MIN_TIME_CONSTANT_STEPS = 8;

    /**
     * Maps linear {@code progress} in {@code [0, 1]} to eased progress in {@code [0, 1]}.
     */
    public abstract double apply(double progress);

    /**
     * Time constant of the exponential approach that reaches {@link #MATCHED_PROGRESS} at the same moment this curve does.
     */
    public long timeConstant(long duration) {
        double matchedDuration = duration * progressWhereMatched(duration);
        long timeConstant = (long) (matchedDuration / TIME_CONSTANTS_TO_MATCH);
        return Math.max(timeConstant, CaretFrameInterval.MOVEMENT);
    }

    /**
     * Progress at which this curve first reaches {@link #MATCHED_PROGRESS}, sampled once per animation frame.
     */
    private double progressWhereMatched(long duration) {
        int durationInFrames = (int) (duration / CaretFrameInterval.MOVEMENT);
        int steps = Math.max(MIN_TIME_CONSTANT_STEPS, durationInFrames);
        for (int step = 1; step <= steps; step++) {
            double progress = (double) step / steps;
            if (apply(progress) >= MATCHED_PROGRESS) {
                return progress;
            }
        }
        return 1.0;
    }
}
