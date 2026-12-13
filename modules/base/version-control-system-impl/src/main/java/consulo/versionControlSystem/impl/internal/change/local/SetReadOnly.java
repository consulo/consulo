// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

public class SetReadOnly implements ChangeListCommand {
    private final String myName;
    private final boolean myValue;

    private boolean myResult;
    private @Nullable LocalChangeList myListCopy;

    public SetReadOnly(String name, boolean value) {
        myName = name;
        myValue = value;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        myResult = worker.setReadOnly(myName, myValue);

        myListCopy = worker.getChangeListByName(myName);
    }

    @Override
    public void doNotify(ChangeListListener listener) {
        if (myListCopy != null && myResult) {
            listener.changeListChanged(myListCopy);
        }
    }

    public boolean isResult() {
        return myResult;
    }
}
