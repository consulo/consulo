// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.motion;

import java.awt.geom.Point2D;

record Velocity(double dx, double dy) {
    static final Velocity ZERO = new Velocity(0.0, 0.0);

    static Velocity between(Point2D from, Point2D to) {
        return new Velocity(to.getX() - from.getX(), to.getY() - from.getY());
    }

    Velocity damped(double factor) {
        return new Velocity(dx * factor, dy * factor);
    }

    Velocity stopped(boolean alongX, boolean alongY) {
        return new Velocity(alongX ? 0.0 : dx, alongY ? 0.0 : dy);
    }

    /**
     * Carries {@code point} one tick further along this velocity.
     */
    Point2D appliedTo(Point2D point) {
        return new Point2D.Double(point.getX() + dx, point.getY() + dy);
    }
}
