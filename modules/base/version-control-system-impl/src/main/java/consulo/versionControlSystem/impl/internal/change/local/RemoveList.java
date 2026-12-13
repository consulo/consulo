// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class RemoveList implements ChangeListCommand {
    private final String myName;

    private @Nullable LocalChangeList myListCopy;
    private @Nullable LocalChangeList myDefaultListCopy;
    private @Nullable List<Change> myMovedChanges;

    public RemoveList(String name) {
        myName = name;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        myListCopy = worker.getChangeListByName(myName);

        myMovedChanges = worker.removeChangeList(myName);

        myDefaultListCopy = worker.getDefaultList();
    }

    @Override
    public void doNotify(ChangeListListener listener) {
        if (myListCopy != null && myMovedChanges != null) {
            if (!myMovedChanges.isEmpty()) {
                listener.changesMoved(myMovedChanges, myListCopy, myDefaultListCopy);
            }
            listener.changeListRemoved(myListCopy);
        }
    }
}
