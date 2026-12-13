// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

public class EditData implements ChangeListCommand {
    private final String myName;
    private final @Nullable Object myNewData;

    private boolean myResult;
    private @Nullable LocalChangeList myListCopy;

    public EditData(String name, @Nullable Object newData) {
        myName = name;
        myNewData = newData;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        myResult = worker.editData(myName, myNewData);
        myListCopy = worker.getChangeListByName(myName);
    }

    @Override
    public void doNotify(ChangeListListener listener) {
        if (myListCopy != null) {
            listener.changeListDataChanged(myListCopy);
        }
    }

    public boolean isResult() {
        return myResult;
    }
}
