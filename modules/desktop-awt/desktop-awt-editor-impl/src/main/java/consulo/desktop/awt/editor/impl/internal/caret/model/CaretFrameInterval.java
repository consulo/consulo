// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

import java.util.concurrent.TimeUnit;

/**
 * How long the animation waits between two frames, in nanoseconds.
 * <p>
 * A move needs a short interval to look smooth on a high refresh rate monitor. A blink can be slower, because
 * neighbouring opacity levels are hard to tell apart.
 */
public final class CaretFrameInterval {
    public static final long MOVEMENT = TimeUnit.MILLISECONDS.toNanos(4);

    public static final long BLINK = TimeUnit.MILLISECONDS.toNanos(16);

    /**
     * The delay of an animation which needs no further frame.
     */
    public static final long INFINITE = Long.MAX_VALUE;

    private CaretFrameInterval() {
    }
}
