// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.blink;

import consulo.desktop.awt.editor.impl.internal.caret.model.CaretFrameInterval;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretTick;

sealed interface CaretBlinkPhase {
    CaretBlinkPhase DORMANT = new Dormant();
    CaretBlinkPhase AWAKE = new Awake();

    CaretBlinkPhase advance(CaretTick tick);

    CaretBlinkStep step(CaretTick tick);

    record Dormant() implements CaretBlinkPhase {
        @Override
        public CaretBlinkPhase advance(CaretTick tick) {
            return this;
        }

        @Override
        public CaretBlinkStep step(CaretTick tick) {
            return CaretBlinkStep.DORMANT;
        }
    }

    record Awake() implements CaretBlinkPhase {
        @Override
        public CaretBlinkPhase advance(CaretTick tick) {
            boolean staysAwake = !tick.settings().isBlinking() || tick.isWithinQuietPeriod();
            if (staysAwake) {
                return this;
            }
            if (tick.settings().blinksSmoothly()) {
                return new Fading(1.0, 0.0, tick.now());
            }
            return new Toggling(false, tick.now());
        }

        @Override
        public CaretBlinkStep step(CaretTick tick) {
            return new CaretBlinkStep(1.0f, tick.settings().isBlinking() ? tick.remainingQuietTime() : CaretFrameInterval.INFINITE);
        }
    }

    /**
     * Interpolates the opacity from {@code fromOpacity} to {@code toOpacity} over one fade duration.
     */
    record Fading(double fromOpacity, double toOpacity, long startedAt) implements CaretBlinkPhase {
        @Override
        public CaretBlinkPhase advance(CaretTick tick) {
            if (tick.isInterrupted()) {
                return AWAKE;
            }
            boolean isFading = tick.elapsedSince(startedAt) < tick.settings().fadeDuration();
            return isFading ? this : new Holding(toOpacity, tick.now());
        }

        @Override
        public CaretBlinkStep step(CaretTick tick) {
            return new CaretBlinkStep((float) opacityAt(tick), CaretFrameInterval.BLINK);
        }

        private double opacityAt(CaretTick tick) {
            double elapsed = tick.elapsedSince(startedAt);
            double fadeProgress = Math.clamp(elapsed / tick.settings().fadeDuration(), 0.0, 1.0);
            boolean isFadingOut = toOpacity < fromOpacity;
            double easedProgress = isFadingOut ? easeInOutCubic(fadeProgress) : easeOutQuint(fadeProgress);
            return fromOpacity + (toOpacity - fromOpacity) * easedProgress;
        }
    }

    /**
     * Rests at {@code opacity} between two fades.
     */
    record Holding(double opacity, long startedAt) implements CaretBlinkPhase {
        @Override
        public CaretBlinkPhase advance(CaretTick tick) {
            if (tick.isInterrupted()) {
                return AWAKE;
            }
            boolean isHolding = tick.elapsedSince(startedAt) < tick.settings().holdDuration();
            return isHolding ? this : new Fading(opacity, 1.0 - opacity, tick.now());
        }

        @Override
        public CaretBlinkStep step(CaretTick tick) {
            long remaining = tick.settings().holdDuration() - tick.elapsedSince(startedAt);
            return new CaretBlinkStep((float) opacity, Math.max(remaining, CaretFrameInterval.BLINK));
        }
    }

    /**
     * Flips the caret between fully opaque and fully transparent once per half blink period.
     */
    record Toggling(boolean visible, long since) implements CaretBlinkPhase {
        @Override
        public CaretBlinkPhase advance(CaretTick tick) {
            boolean wakesUp = tick.isWithinQuietPeriod() || !tick.settings().isBlinking() || tick.settings().blinksSmoothly();
            if (wakesUp) {
                return AWAKE;
            }
            boolean keepsCurrentHalf = tick.elapsedSince(since) < tick.settings().blinkPeriod();
            return keepsCurrentHalf ? this : new Toggling(!visible, tick.now());
        }

        @Override
        public CaretBlinkStep step(CaretTick tick) {
            long remaining = tick.settings().blinkPeriod() - tick.elapsedSince(since);
            return new CaretBlinkStep(visible ? 1.0f : 0.0f, Math.max(remaining, CaretFrameInterval.BLINK));
        }
    }

    private static double easeOutQuint(double progress) {
        double inverted = 1 - progress;
        return 1 - inverted * inverted * inverted * inverted * inverted;
    }

    private static double easeInOutCubic(double progress) {
        if (progress < 0.5) {
            return 4 * progress * progress * progress;
        }
        double inverted = -2 * progress + 2;
        return 1 - inverted * inverted * inverted / 2;
    }
}
