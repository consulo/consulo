// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

import consulo.codeEditor.Caret;
import consulo.codeEditor.LogicalPosition;

import java.awt.geom.Point2D;

public record CaretPlacement(
    Caret caret,
    double x,
    double y,
    LogicalPosition logicalPosition,
    int visualColumnAdjustment,
    boolean isAtBoundary,
    float width,
    boolean isRtl
) {
    /**
     * Two placements this close together paint on the same pixel, so the caret need not move at all.
     */
    private static final double VISUAL_EPSILON = 0.1;

    public Point2D.Double toPoint() {
        return new Point2D.Double(x, y);
    }

    /**
     * How far {@code point} still is from where this caret belongs.
     */
    public double distanceTo(Point2D point) {
        return point.distance(x, y);
    }

    /**
     * Whether {@code other} lands on the same pixel, no matter which document position it came from.
     */
    public boolean isVisuallyAt(CaretPlacement other) {
        return Point2D.distance(x, y, other.x, other.y) <= VISUAL_EPSILON;
    }

    /**
     * Whether {@code other} denotes the same document position, no matter where that position is painted.
     */
    public boolean isSamePlace(CaretPlacement other) {
        return logicalPosition.equals(other.logicalPosition)
            && visualColumnAdjustment == other.visualColumnAdjustment
            && isAtBoundary == other.isAtBoundary;
    }

    /**
     * Whether {@code other} is the same caret in the same place with the same appearance.
     */
    public boolean matches(CaretPlacement other) {
        boolean samePoint = x == other.x && y == other.y;
        boolean sameShape = width == other.width && isRtl == other.isRtl;
        return caret.equals(other.caret) && samePoint && sameShape && isSamePlace(other);
    }

    public CaretRectangle rectangleAt(Point2D position) {
        return CaretRectangle.at(position, width, caret, isRtl);
    }
}
