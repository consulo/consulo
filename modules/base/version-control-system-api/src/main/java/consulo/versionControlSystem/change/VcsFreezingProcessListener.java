// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.change;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicAPI;
import consulo.ui.annotation.RequiredUIAccess;

@TopicAPI(ComponentScope.PROJECT)
public interface VcsFreezingProcessListener {
    @RequiredUIAccess
    default void onFreeze() {
    }

    @RequiredUIAccess
    default void onUnfreeze() {
    }
}
