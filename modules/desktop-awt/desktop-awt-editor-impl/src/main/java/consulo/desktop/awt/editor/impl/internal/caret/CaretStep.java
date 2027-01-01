// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret;

import consulo.desktop.awt.editor.impl.internal.caret.model.CaretFrameInterval;

/**
 * What one advance of the animation produced: what has to be repainted, and when the next advance is due.
 *
 * @param version version of the state this step produced, so the loop can tell its own write from a concurrent one
 */
record CaretStep(boolean moved, boolean opacityChanged, long nextDelay, long version) {
    /**
     * Whether nothing is animating, so the loop has no reason to run until the state changes again.
     */
    boolean isIdle() {
        return nextDelay == CaretFrameInterval.INFINITE;
    }
}
