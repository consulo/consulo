// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.blink;

import consulo.desktop.awt.editor.impl.internal.caret.model.CaretFrameInterval;
import org.jspecify.annotations.Nullable;

public record CaretBlinkStep(@Nullable Float opacity, long nextDelay) {
    static final CaretBlinkStep DORMANT = new CaretBlinkStep(null, CaretFrameInterval.INFINITE);
}
