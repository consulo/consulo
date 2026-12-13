// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

public class EditName implements ChangeListCommand {
    private final String myFromName;
    private final String myToName;

    private boolean myResult;
    private @Nullable LocalChangeList myListCopy;

    public EditName(String fromName, String toName) {
        myFromName = fromName;
        myToName = toName;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        myResult = worker.editName(myFromName, myToName);

        myListCopy = worker.getChangeListByName(myToName);
    }

    @Override
    public void doNotify(ChangeListListener listener) {
        if (myListCopy != null && myResult) {
            listener.changeListRenamed(myListCopy, myFromName);
        }
    }

    public boolean isResult() {
        return myResult;
    }
}
