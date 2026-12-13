// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public class EditComment implements ChangeListCommand {
    private final String myName;
    private final String myNewComment;

    private @Nullable String myOldComment;
    private @Nullable LocalChangeList myListCopy;

    public EditComment(String name, String newComment) {
        myNewComment = newComment;
        myName = name;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        myOldComment = worker.editComment(myName, myNewComment);

        if (myOldComment != null && !Objects.equals(myOldComment, myNewComment)) {
            myListCopy = worker.getChangeListByName(myName);
        }
        else {
            myListCopy = null; // nothing changed, no notify
        }
    }

    @Override
    public void doNotify(ChangeListListener listener) {
        if (myListCopy != null && myOldComment != null) {
            listener.changeListCommentChanged(myListCopy, myOldComment);
        }
    }

    public @Nullable String getOldComment() {
        return myOldComment;
    }
}
