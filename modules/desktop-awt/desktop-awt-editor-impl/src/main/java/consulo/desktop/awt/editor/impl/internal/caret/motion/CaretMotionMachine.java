// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.motion;

import consulo.codeEditor.Caret;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretFrameInterval;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretPlacement;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretRectangle;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretTick;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Drives every caret towards its target.
 * <p>
 * Urgency shortens the move time constant, so that a caret retargeted mid-flight catches up faster than it started.
 * It decays with every interrupted move and resets once the motion settles.
 */
public final class CaretMotionMachine {
    /**
     * The most urgency an interrupted move can accumulate.
     */
    private static final double MIN_URGENCY = 0.2;

    private static final double URGENCY_DECAY = 0.8;

    private static final double FULL_URGENCY = 1.0;

    public static final CaretMotionMachine DORMANT = new CaretMotionMachine(CaretMotionPhase.DORMANT, FULL_URGENCY, false);

    private final CaretMotionPhase myPhase;
    private final double myUrgency;
    private final boolean myRetargeted;

    private CaretMotionMachine(CaretMotionPhase phase, double urgency, boolean retargeted) {
        myPhase = phase;
        myUrgency = urgency;
        myRetargeted = retargeted;
    }

    public record Advance(CaretMotionMachine machine, CaretMotionStep step) {
    }

    public boolean isSettled() {
        return myPhase.isSettled();
    }

    public List<CaretRectangle> locations() {
        return myPhase.locations();
    }

    public CaretMotionMachine retarget(List<CaretPlacement> placements, CaretTick tick, boolean isCaretShown) {
        boolean isAtRest = myPhase.isSettled();
        boolean snapping = isAtRest && (holdsSamePlaces(placements) || !isCaretShown);
        return new CaretMotionMachine(
            phaseAimedAt(placements, tick, snapping),
            urgencyAfterRetarget(placements, snapping),
            true
        );
    }

    public CaretMotionMachine snapTo(List<CaretPlacement> placements, CaretTick tick) {
        return new CaretMotionMachine(phaseAimedAt(placements, tick, true), FULL_URGENCY, true);
    }

    /**
     * Drops the motion in progress and puts every caret at its target, for example when a bulk document update starts.
     */
    public CaretMotionMachine settle(CaretTick tick) {
        return new CaretMotionMachine(restingPhase(myPhase.targets(), tick), FULL_URGENCY, true);
    }

    public Advance advance(CaretTick tick) {
        boolean wasMoving = !myPhase.isSettled();
        CaretMotionPhase advancedPhase = wasMoving ? myPhase.advance(tick, timeConstantFor(tick)) : myPhase;
        boolean moving = !advancedPhase.isSettled();
        CaretMotionStep step = new CaretMotionStep(
            myRetargeted || wasMoving,
            moving ? CaretFrameInterval.MOVEMENT : CaretFrameInterval.INFINITE
        );
        return new Advance(new CaretMotionMachine(advancedPhase, moving ? myUrgency : FULL_URGENCY, false), step);
    }

    private long timeConstantFor(CaretTick tick) {
        return Math.max((long) (tick.settings().moveTimeConstant() * myUrgency), CaretFrameInterval.MOVEMENT);
    }

    /**
     * A move that replaces one already in flight is more urgent than the move it interrupted.
     */
    private double urgencyAfterRetarget(List<CaretPlacement> placements, boolean snapping) {
        boolean keepsUrgency = snapping || holdsSameTargets(placements);
        return keepsUrgency ? myUrgency : Math.max(MIN_URGENCY, myUrgency * URGENCY_DECAY);
    }

    private CaretMotionPhase phaseAimedAt(List<CaretPlacement> placements, CaretTick tick, boolean snapping) {
        // The carets are already painted where they belong, so only the targets need rebasing.
        if (holdsSameSpots(placements)) {
            return myPhase.withTrajectories(trajectoriesFrom(placements, CaretTrajectory::aimedAt));
        }
        if (snapping || holdsSamePlaces(placements)) {
            return restingPhase(placements, tick);
        }
        if (myPhase.isSettled()) {
            // A move that starts from rest follows one shared easing curve from here.
            return new CaretMotionPhase.Easing(
                trajectoriesFrom(placements, CaretTrajectory::restartedAt),
                tick.now(),
                Settling.RESTLESS
            );
        }
        // A move interrupted mid-flight keeps its velocity and bends towards the new targets.
        return new CaretMotionPhase.Pursuit(trajectoriesFrom(placements, CaretTrajectory::aimedAt), myPhase.settling());
    }

    private Map<Caret, CaretTrajectory> trajectoriesFrom(
        List<CaretPlacement> placements,
        BiFunction<CaretTrajectory, CaretPlacement, CaretTrajectory> rebase
    ) {
        Map<Caret, CaretTrajectory> previous = myPhase.trajectories();
        Map<Caret, CaretTrajectory> result = new LinkedHashMap<>();
        for (CaretPlacement placement : placements) {
            CaretTrajectory existing = previous.get(placement.caret());
            result.put(
                placement.caret(),
                existing == null ? CaretTrajectory.restingAt(placement) : rebase.apply(existing, placement)
            );
        }
        return result;
    }

    private static CaretMotionPhase restingPhase(List<CaretPlacement> placements, CaretTick tick) {
        Map<Caret, CaretTrajectory> trajectories = new LinkedHashMap<>();
        for (CaretPlacement placement : placements) {
            trajectories.put(placement.caret(), CaretTrajectory.restingAt(placement));
        }
        return new CaretMotionPhase.Easing(trajectories, tick.now(), Settling.COMPLETE);
    }

    private @Nullable CaretPlacement targetFor(CaretPlacement placement) {
        CaretTrajectory trajectory = myPhase.trajectories().get(placement.caret());
        return trajectory == null ? null : trajectory.target();
    }

    /**
     * Whether every placement is already painted where it belongs, whatever document position it now denotes.
     */
    private boolean holdsSameSpots(List<CaretPlacement> placements) {
        if (placements.isEmpty()) {
            return false;
        }
        return placements.stream().allMatch(placement -> {
            CaretPlacement target = targetFor(placement);
            return target != null && target.isVisuallyAt(placement);
        });
    }

    /**
     * Whether every placement denotes the document position it already targeted, whatever pixel that is now.
     */
    private boolean holdsSamePlaces(List<CaretPlacement> placements) {
        if (myPhase.trajectories().isEmpty()) {
            return false;
        }
        return placements.stream().allMatch(placement -> {
            CaretPlacement target = targetFor(placement);
            return target != null && target.isSamePlace(placement);
        });
    }

    /**
     * Whether no caret was added, removed or retargeted, so the move in progress needs no adjustment at all.
     */
    private boolean holdsSameTargets(List<CaretPlacement> placements) {
        if (myPhase.trajectories().size() != placements.size()) {
            return false;
        }
        return placements.stream().allMatch(placement -> {
            CaretPlacement target = targetFor(placement);
            return target != null && target.matches(placement);
        });
    }
}
