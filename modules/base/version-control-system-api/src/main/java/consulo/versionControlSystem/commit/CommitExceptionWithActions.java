// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.commit;

import consulo.project.ui.notification.Notification;
import consulo.ui.ex.action.AnAction;

import java.util.List;

public interface CommitExceptionWithActions {
    /**
     * Returns notification actions for this exception.
     * <p>
     * Notification instance can be used to expire the notification when certain conditions change (e.g., repository HEAD changes, making actions invalid)
     */
    List<AnAction> getActions(Notification notification);

    /**
     * Determines whether the notification should have a "Show details in console" action.
     * For some exceptions it doesn't make sense to show it.
     */
    default boolean shouldAddShowDetailsAction() {
        return true;
    }
}
