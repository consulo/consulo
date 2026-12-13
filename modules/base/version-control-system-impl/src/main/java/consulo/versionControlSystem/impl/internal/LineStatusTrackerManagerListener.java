// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicAPI;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerI;

@TopicAPI(ComponentScope.PROJECT)
public interface LineStatusTrackerManagerListener {
    default void onTrackerAdded(LocalLineStatusTrackerImpl tracker) {
    }

    default void onTrackerRemoved(LocalLineStatusTrackerImpl tracker) {
    }

    /**
     * See {@link LineStatusTrackerI#isValid}
     */
    default void onTrackerBecomeValid(LocalLineStatusTrackerImpl tracker) {
    }
}
