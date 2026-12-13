// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.change.LocalChangeList;
import org.jspecify.annotations.Nullable;

@ServiceAPI(ComponentScope.PROJECT)
public interface ActiveChangeListTracker {
    static ActiveChangeListTracker getInstance(Project project) {
        return project.getInstance(ActiveChangeListTracker.class);
    }

    @RequiredUIAccess
    @Nullable String getActiveChangeListId();

    @RequiredUIAccess
    boolean isActiveChangeList(LocalChangeList changeList);

    @RequiredUIAccess
    void runUnderChangeList(String changelistId, Runnable task);
}
