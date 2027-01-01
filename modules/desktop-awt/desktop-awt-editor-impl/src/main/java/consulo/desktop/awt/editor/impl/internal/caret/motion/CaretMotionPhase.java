// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.motion;

import consulo.codeEditor.Caret;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretPlacement;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretRectangle;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretSettings;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretTick;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

sealed interface CaretMotionPhase {
    CaretMotionPhase DORMANT = new Easing(Map.of(), System.nanoTime(), Settling.COMPLETE);

    Map<Caret, CaretTrajectory> trajectories();

    Settling settling();

    CaretMotionPhase withTrajectories(Map<Caret, CaretTrajectory> trajectories);

    CaretMotionPhase advance(CaretTick tick, long timeConstant);

    /**
     * Whether every caret has come to rest, so no further frame is needed.
     */
    default boolean isSettled() {
        return settling().isComplete();
    }

    /**
     * Where every caret is painted right now.
     */
    default List<CaretRectangle> locations() {
        return trajectories().values().stream().map(CaretTrajectory::rectangle).toList();
    }

    /**
     * Where every caret is heading.
     */
    default List<CaretPlacement> targets() {
        return trajectories().values().stream().map(CaretTrajectory::target).toList();
    }

    /**
     * Interpolates every caret from its own fixed start towards its own target along one shared easing curve, and
     * finishes deterministically for all of them after the configured duration. Entered whenever a move starts from rest.
     */
    record Easing(Map<Caret, CaretTrajectory> trajectories, long startTime, Settling settling) implements CaretMotionPhase {
        @Override
        public CaretMotionPhase withTrajectories(Map<Caret, CaretTrajectory> trajectories) {
            return new Easing(trajectories, startTime, settling);
        }

        @Override
        public CaretMotionPhase advance(CaretTick tick, long timeConstant) {
            CaretSettings settings = tick.settings();
            long elapsed = tick.elapsedSince(startTime);
            double ease = settings.easing().apply(snappedEasingTime(elapsed, settings));
            Map<Caret, CaretTrajectory> eased = mapTrajectories(trajectories, trajectory -> trajectory.eased(ease));
            boolean finished = elapsed >= settings.moveDuration();
            Settling settled = finished ? Settling.COMPLETE : settling.after(residualDistance(eased));
            return new Easing(rested(eased, settled), startTime, settled);
        }
    }

    /**
     * Closes a constant fraction of the <em>remaining</em> distance of every caret each tick, plus the velocity each of them
     * inherited. Has no start, no duration and no fixed end, so the targets may move mid-flight and the group just bends
     * towards them.
     */
    record Pursuit(Map<Caret, CaretTrajectory> trajectories, Settling settling) implements CaretMotionPhase {
        @Override
        public CaretMotionPhase withTrajectories(Map<Caret, CaretTrajectory> trajectories) {
            return new Pursuit(trajectories, settling);
        }

        @Override
        public CaretMotionPhase advance(CaretTick tick, long timeConstant) {
            double approachFactor = tick.approachFactor(timeConstant);
            double damping = tick.velocityDamping();
            Map<Caret, CaretTrajectory> pursued =
                mapTrajectories(trajectories, trajectory -> trajectory.pursued(approachFactor, damping));
            Settling settled = settling.after(residualDistance(pursued));
            return new Pursuit(rested(pursued, settled), settled);
        }
    }

    /**
     * Easing progress quantised to whole frames.
     */
    private static double snappedEasingTime(long elapsed, CaretSettings settings) {
        int frameCount = settings.easingFrameCount();
        double progress = Math.clamp((double) elapsed / settings.moveDuration(), 0.0, 1.0);
        int elapsedFrames = (int) (progress * frameCount);
        return elapsedFrames / (double) frameCount;
    }

    private static double residualDistance(Map<Caret, CaretTrajectory> trajectories) {
        return trajectories.values().stream().mapToDouble(CaretTrajectory::distanceToTarget).max().orElse(0.0);
    }

    private static Map<Caret, CaretTrajectory> rested(Map<Caret, CaretTrajectory> trajectories, Settling settling) {
        return settling.isComplete() ? mapTrajectories(trajectories, CaretTrajectory::atTarget) : trajectories;
    }

    private static Map<Caret, CaretTrajectory> mapTrajectories(
        Map<Caret, CaretTrajectory> trajectories,
        UnaryOperator<CaretTrajectory> mapper
    ) {
        Map<Caret, CaretTrajectory> result = new LinkedHashMap<>();
        trajectories.forEach((caret, trajectory) -> result.put(caret, mapper.apply(trajectory)));
        return result;
    }
}
