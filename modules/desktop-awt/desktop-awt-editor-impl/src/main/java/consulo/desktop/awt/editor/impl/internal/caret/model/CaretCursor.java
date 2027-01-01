// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Everything the painter needs to draw the carets, captured as one immutable value so that the locations and the
 * opacity it reads always belong to the same frame.
 */
public final class CaretCursor {
    private static final float FULL_OPACITY = 1.0f;
    private static final float OPACITY_LEVELS = 255f;

    public static final CaretCursor INITIAL =
        new CaretCursor(List.of(CaretRectangle.PLACEHOLDER), true, false, FULL_OPACITY, CaretRepaintMetrics.EMPTY, null);

    private final List<CaretRectangle> myLocations;
    private final boolean myIsEnabled;
    private final boolean myIsShown;
    private final float myBlinkOpacity;
    private final CaretRepaintMetrics myRepaintMetrics;
    /**
     * When the caret was last shown or moved, or {@code null} while it has never been shown.
     * The quiet period that holds the blink off is measured from this moment.
     */
    private final @Nullable Long myLastActivityAt;

    private CaretCursor(
        List<CaretRectangle> locations,
        boolean isEnabled,
        boolean isShown,
        float blinkOpacity,
        CaretRepaintMetrics repaintMetrics,
        @Nullable Long lastActivityAt
    ) {
        myLocations = locations;
        myIsEnabled = isEnabled;
        myIsShown = isShown;
        myBlinkOpacity = blinkOpacity;
        myRepaintMetrics = repaintMetrics;
        myLastActivityAt = lastActivityAt;
    }

    /**
     * Whether the caret asks to be painted. The editor still has to agree, because a caret in a renderer or in an
     * unfocused editor stays hidden whatever the snapshot says.
     */
    public boolean wantsToBeShown() {
        return myIsEnabled && myIsShown;
    }

    public boolean isFullyOpaque() {
        return myBlinkOpacity == FULL_OPACITY;
    }

    public List<CaretRectangle> locations() {
        return myLocations;
    }

    public boolean isEnabled() {
        return myIsEnabled;
    }

    public boolean isShown() {
        return myIsShown;
    }

    public float blinkOpacity() {
        return myBlinkOpacity;
    }

    public CaretRepaintMetrics repaintMetrics() {
        return myRepaintMetrics;
    }

    /**
     * How long the caret has been idle at {@code now}, or {@link CaretFrameInterval#INFINITE} while it has never been shown.
     */
    public long quietTimeAt(long now) {
        return myLastActivityAt == null ? CaretFrameInterval.INFINITE : now - myLastActivityAt;
    }

    /**
     * Whether {@code other} would be painted at a visibly different opacity than this snapshot.
     */
    public boolean opacityDiffersFrom(CaretCursor other) {
        return opacityLevelOf(myBlinkOpacity) != opacityLevelOf(other.myBlinkOpacity);
    }

    public CaretCursor withEnabled(boolean enabled) {
        if (enabled == myIsEnabled) {
            return this;
        }
        return new CaretCursor(myLocations, enabled, myIsShown, myBlinkOpacity, myRepaintMetrics, myLastActivityAt);
    }

    /**
     * Showing the caret counts as activity and makes it fully opaque; hiding it leaves both untouched.
     */
    public CaretCursor withShown(boolean shown, long now) {
        if (!shown) {
            return new CaretCursor(myLocations, myIsEnabled, false, myBlinkOpacity, myRepaintMetrics, myLastActivityAt);
        }
        return new CaretCursor(myLocations, myIsEnabled, true, FULL_OPACITY, myRepaintMetrics, now);
    }

    /**
     * Shows the caret at full opacity, which is how it looks while the user is busy typing.
     */
    public CaretCursor shownFullyOpaque() {
        return new CaretCursor(myLocations, myIsEnabled, true, FULL_OPACITY, myRepaintMetrics, myLastActivityAt);
    }

    public CaretCursor withActivityAt(long activityAt) {
        return new CaretCursor(myLocations, myIsEnabled, myIsShown, myBlinkOpacity, myRepaintMetrics, activityAt);
    }

    /**
     * Adopts the metrics the caret is repainted with, so that a repaint of this snapshot covers the caret it paints.
     */
    public CaretCursor withRepaintMetrics(CaretRepaintMetrics repaintMetrics) {
        if (repaintMetrics.equals(myRepaintMetrics)) {
            return this;
        }
        return new CaretCursor(myLocations, myIsEnabled, myIsShown, myBlinkOpacity, repaintMetrics, myLastActivityAt);
    }

    /**
     * Applies one animation step. A {@code null} argument means that part of the step did not change.
     * <p>
     * A caret that moved counts as activity, so the quiet period starts over and the blink stays awake.
     */
    public CaretCursor withStep(
        @Nullable List<CaretRectangle> locations,
        @Nullable Float blinkOpacity,
        long now,
        CaretRepaintMetrics repaintMetrics
    ) {
        return new CaretCursor(
            locations == null ? myLocations : locations,
            myIsEnabled,
            myIsShown,
            blinkOpacity == null ? myBlinkOpacity : blinkOpacity,
            repaintMetrics,
            locations == null ? myLastActivityAt : Long.valueOf(now)
        );
    }

    /**
     * Opacity quantised to what the painter can actually show, so that a change below one level requests no repaint.
     */
    private static int opacityLevelOf(float opacity) {
        return (int) (opacity * OPACITY_LEVELS);
    }
}
