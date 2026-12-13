// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal;

import consulo.annotation.component.ServiceImpl;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListManagerImpl;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

@Singleton
@ServiceImpl
public class ActiveChangeListTrackerImpl implements ActiveChangeListTracker {
    private static final Logger LOG = Logger.getInstance(ActiveChangeListTracker.class);

    private final Project myProject;

    private @Nullable String myForcedChangeListId;

    @Inject
    public ActiveChangeListTrackerImpl(Project project) {
        myProject = project;
    }

    @Override
    public @Nullable String getActiveChangeListId() {
        return myForcedChangeListId;
    }

    @Override
    public boolean isActiveChangeList(LocalChangeList changeList) {
        String activeListId = getActiveChangeListId();
        if (activeListId != null) {
            return changeList.getId().equals(activeListId);
        }
        else {
            return changeList.isDefault();
        }
    }

    @Override
    public void runUnderChangeList(String changelistId, Runnable task) {
        if (!doRunUnderChangeList(changelistId, task)) {
            task.run();
        }
    }

    private boolean doRunUnderChangeList(String changelistId, Runnable task) {
        LineStatusTrackerManager lstManager = LineStatusTrackerManager.getInstanceImpl(myProject);
        if (!lstManager.arePartialChangelistsEnabled()) {
            return false;
        }

        if (myForcedChangeListId != null) {
            LOG.warn("Conflicting forced changelist request", new Throwable());
            return false;
        }

        boolean[] success = {false};
        ChangeListManagerImpl changeListManager = ChangeListManagerImpl.getInstanceImpl(myProject);
        changeListManager.executeUnderReadActionDataLock(() -> {
            if (changeListManager.getChangeList(changelistId) != null) {
                myForcedChangeListId = changelistId;
                try {
                    LOG.debug("running operation under changelist: " + changelistId);
                    success[0] = true;
                    task.run();
                }
                finally {
                    myForcedChangeListId = null;
                }
            }
        });
        return success[0];
    }
}
