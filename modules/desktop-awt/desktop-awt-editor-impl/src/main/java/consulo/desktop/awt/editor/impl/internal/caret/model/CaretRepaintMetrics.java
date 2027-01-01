// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.model;

public record CaretRepaintMetrics(int caretHeight, int caretTopOverhang) {
    public static final CaretRepaintMetrics EMPTY = new CaretRepaintMetrics(0, 0);
}
