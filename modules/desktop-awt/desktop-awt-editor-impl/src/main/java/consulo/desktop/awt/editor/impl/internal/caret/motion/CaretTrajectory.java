// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.motion;

import consulo.desktop.awt.editor.impl.internal.caret.model.CaretPlacement;
import consulo.desktop.awt.editor.impl.internal.caret.model.CaretRectangle;

import java.awt.geom.Point2D;

record CaretTrajectory(CaretPlacement target, Point2D position, Point2D startPos, Velocity velocity) {
    static CaretTrajectory restingAt(CaretPlacement placement) {
        Point2D position = placement.toPoint();
        return new CaretTrajectory(placement, position, position, Velocity.ZERO);
    }

    double distanceToTarget() {
        return target.distanceTo(position);
    }

    CaretRectangle rectangle() {
        return target.rectangleAt(position);
    }

    /**
     * Interpolates towards the target along the shared easing curve, at progress {@code ease}.
     */
    CaretTrajectory eased(double ease) {
        Point2D easedPosition = positionAt(ease);
        return new CaretTrajectory(target, easedPosition, startPos, Velocity.between(position, easedPosition));
    }

    /**
     * Closes {@code approachFactor} of the remaining distance and adds the inherited velocity, without passing the target.
     */
    CaretTrajectory pursued(double approachFactor, double damping) {
        Velocity dampedVelocity = velocity.damped(damping);
        Point2D raw = rawPositionAfter(approachFactor, dampedVelocity);
        boolean overshotX = didOvershoot(target.x(), position.getX(), raw.getX());
        boolean overshotY = didOvershoot(target.y(), position.getY(), raw.getY());
        double nextX = overshotX ? target.x() : raw.getX();
        double nextY = overshotY ? target.y() : raw.getY();
        return new CaretTrajectory(
            target,
            new Point2D.Double(nextX, nextY),
            startPos,
            dampedVelocity.stopped(overshotX, overshotY)
        );
    }

    CaretTrajectory atTarget() {
        return new CaretTrajectory(target, target.toPoint(), startPos, velocity);
    }

    /**
     * Keeps the current position and velocity, and aims at a new target mid-flight.
     */
    CaretTrajectory aimedAt(CaretPlacement next) {
        return new CaretTrajectory(next, position, startPos, velocity);
    }

    /**
     * Treats the current position as a fresh start, so a new easing curve begins from here.
     */
    CaretTrajectory restartedAt(CaretPlacement next) {
        return new CaretTrajectory(next, position, position, Velocity.ZERO);
    }

    /**
     * Where one pursuit step lands before the result is clamped to the target.
     */
    private Point2D rawPositionAfter(double approachFactor, Velocity dampedVelocity) {
        double remainingX = target.x() - position.getX();
        double remainingY = target.y() - position.getY();
        Point2D approached = new Point2D.Double(
            position.getX() + remainingX * approachFactor,
            position.getY() + remainingY * approachFactor
        );
        return dampedVelocity.appliedTo(approached);
    }

    private Point2D positionAt(double ease) {
        if (ease >= 1.0) {
            return target.toPoint();
        }
        double travelX = target.x() - startPos.getX();
        double travelY = target.y() - startPos.getY();
        return new Point2D.Double(startPos.getX() + travelX * ease, startPos.getY() + travelY * ease);
    }

    /**
     * Whether a step from {@code from} towards {@code target} ended up on the far side of it.
     */
    private static boolean didOvershoot(double target, double from, double reached) {
        return (target - from) * (target - reached) < 0.0;
    }
}
