// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.change;

import consulo.util.collection.HashingStrategy;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

public class ChangeListChange extends Change {
    public static final HashingStrategy<Object> HASHING_STRATEGY = new HashingStrategy<>() {
        @Override
        public int hashCode(@Nullable Object o) {
            return o != null ? o.hashCode() : 0;
        }

        @Override
        public boolean equals(@Nullable Object o1, @Nullable Object o2) {
            if (o1 instanceof ChangeListChange change1 && o2 instanceof ChangeListChange change2) {
                return change1.equals(change2) && change1.getChangeListId().equals(change2.getChangeListId());
            }
            if (o1 instanceof ChangeListChange || o2 instanceof ChangeListChange) {
                return false;
            }
            return o1 == null ? o2 == null : o1.equals(o2);
        }
    };

    private final Change myChange;
    private final String myChangeListName;
    private final String myChangeListId;

    public ChangeListChange(
        @Nullable ContentRevision beforeRevision,
        @Nullable ContentRevision afterRevision,
        FileStatus fileStatus,
        Change change,
        String changeListName,
        String changeListId
    ) {
        super(beforeRevision, afterRevision, fileStatus);
        myChange = change;
        myChangeListName = changeListName;
        myChangeListId = changeListId;

        // In practice, fields are only used by SVN, and SvnVcs.arePartialChangelistsSupported == false.
        copyFieldsFrom(change);
    }

    public ChangeListChange(Change change, String changeListName, String changeListId) {
        this(change.getBeforeRevision(), change.getAfterRevision(), change.getFileStatus(), change, changeListName, changeListId);
    }

    public Change getChange() {
        return myChange;
    }

    public String getChangeListName() {
        return myChangeListName;
    }

    public String getChangeListId() {
        return myChangeListId;
    }

    public static Change replaceChangeContents(Change change, @Nullable ContentRevision bRev, @Nullable ContentRevision aRev) {
        // do not rely on poorly supported 'ContentRevision.equals'
        if (change.getBeforeRevision() == bRev && change.getAfterRevision() == aRev) {
            return change;
        }

        if (change instanceof ChangeListChange changeListChange) {
            return new ChangeListChange(bRev, aRev,
                changeListChange.getFileStatus(),
                changeListChange,
                changeListChange.getChangeListName(),
                changeListChange.getChangeListId());
        }
        else {
            return new Change(bRev, aRev, change.getFileStatus(), change);
        }
    }
}
