// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff;

import consulo.ui.annotation.RequiredUIAccess;

import java.util.EventListener;

public interface DiffEditorViewerListener extends EventListener {
    /**
     * Used to notify that tab name was changed
     */
    @RequiredUIAccess
    default void onActiveFileChanged() {
    }
}
