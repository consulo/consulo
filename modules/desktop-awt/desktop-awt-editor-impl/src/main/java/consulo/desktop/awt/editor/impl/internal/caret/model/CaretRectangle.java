// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

import consulo.codeEditor.Caret;
import org.jspecify.annotations.Nullable;

import java.awt.geom.Point2D;

public final class CaretRectangle {
    /**
     * Narrower carets are hard to hit with the eye, so a thin one is padded out to this width.
     */
    private static final float MIN_WIDTH = 2f;

    public static final CaretRectangle PLACEHOLDER = new CaretRectangle(0, 0, 0f, null, false);

    private final double myX;
    private final double myY;
    private final float myWidth;
    private final @Nullable Caret myCaret;
    private final boolean myIsRtl;

    private CaretRectangle(double x, double y, float rawWidth, @Nullable Caret caret, boolean isRtl) {
        myX = x;
        myY = y;
        myWidth = Math.max(rawWidth, MIN_WIDTH);
        myCaret = caret;
        myIsRtl = isRtl;
    }

    public static CaretRectangle at(Point2D position, float width, @Nullable Caret caret, boolean isRtl) {
        return new CaretRectangle(position.getX(), position.getY(), width, caret, isRtl);
    }

    public double getX() {
        return myX;
    }

    public double getY() {
        return myY;
    }

    public float getWidth() {
        return myWidth;
    }

    public @Nullable Caret getCaret() {
        return myCaret;
    }

    public boolean isRtl() {
        return myIsRtl;
    }

    @Override
    public String toString() {
        return "CaretRectangle(x=" + myX + ", y=" + myY + ", width=" + myWidth + ", caret=" + myCaret + ", isRtl=" + myIsRtl + ")";
    }
}
