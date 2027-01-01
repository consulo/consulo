// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.motion;

record Settling(int ticks) {
    /**
     * How many consecutive ticks a caret must stay within {@link #SETTLE_EPSILON} of its target before it counts as settled.
     */
    private static final int SETTLE_TICKS = 3;

    private static final double SETTLE_EPSILON = 0.25;

    static final Settling RESTLESS = new Settling(0);
    static final Settling COMPLETE = new Settling(SETTLE_TICKS);

    boolean isComplete() {
        return ticks >= SETTLE_TICKS;
    }

    Settling after(double distance) {
        return distance < SETTLE_EPSILON ? new Settling(ticks + 1) : RESTLESS;
    }
}
