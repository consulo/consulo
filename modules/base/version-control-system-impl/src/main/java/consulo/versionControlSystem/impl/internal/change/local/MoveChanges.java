// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.util.collection.MultiMap;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;

public class MoveChanges implements ChangeListCommand {
    private final String myName;
    private final List<? extends Change> myChanges;

    private @Nullable MultiMap<LocalChangeList, Change> myMovedFrom;
    private @Nullable LocalChangeList myListCopy;

    public MoveChanges(String name, List<? extends Change> changes) {
        myName = name;
        myChanges = changes;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        myMovedFrom = worker.moveChangesTo(myName, myChanges);

        myListCopy = worker.getChangeListByName(myName);
    }

    @Override
    public void doNotify(ChangeListListener listener) {
        if (myMovedFrom != null && myListCopy != null) {
            for (LocalChangeList fromList : myMovedFrom.keySet()) {
                Collection<Change> changesInList = myMovedFrom.get(fromList);
                listener.changesMoved(changesInList, fromList, myListCopy);
            }
        }
    }
}
