// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.change;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import org.jspecify.annotations.Nullable;

@ExtensionAPI(ComponentScope.PROJECT)
public interface ChangeListChangeAssigner {
    @Nullable String getChangeListIdFor(Change change, ChangeListManagerGate gate);

    void beforeChangesProcessing(@Nullable VcsDirtyScope dirtyScope);

    void markChangesProcessed(@Nullable VcsDirtyScope dirtyScope);
}
