// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

public class AddList implements ChangeListCommand {
    private final String myName;
    private final @Nullable String myComment;
    private final @Nullable Object myData;

    private boolean myWasListCreated;
    private @Nullable LocalChangeList myNewListCopy;
    private @Nullable String myOldComment;

    public AddList(String name, @Nullable String comment, @Nullable Object data) {
        myName = name;
        myComment = comment;
        myData = data;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        LocalChangeList list = worker.getChangeListByName(myName);
        if (list == null) {
            // Create list with the same id, if we were invoked before (on "temp" worker during CLM update).
            String id = myNewListCopy != null ? myNewListCopy.getId() : null;

            myWasListCreated = true;
            myOldComment = null;
            myNewListCopy = worker.addChangeList(myName, myComment, id, myData);
        }
        else if (StringUtil.isNotEmpty(myComment)) {
            myWasListCreated = false;
            myOldComment = worker.editComment(myName, myComment);
            myNewListCopy = worker.getChangeListByName(myName);
        }
        else {
            myWasListCreated = false;
            myOldComment = null;
            myNewListCopy = list;
        }
    }

    @Override
    public void doNotify(ChangeListListener listener) {
        if (myWasListCreated) {
            listener.changeListAdded(myNewListCopy);
        }
        else if (myNewListCopy != null && myOldComment != null) {
            listener.changeListCommentChanged(myNewListCopy, myOldComment);
        }
    }

    public @Nullable LocalChangeList getNewListCopy() {
        return myNewListCopy;
    }
}
