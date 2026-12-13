// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.versionControlSystem.commit.EditedCommitDetails;
import org.jspecify.annotations.Nullable;

public final class AmendChangeWrapper implements ChangesViewUserObjectTag {
    private final EditedCommitDetails myUserObject;

    public AmendChangeWrapper(EditedCommitDetails userObject) {
        myUserObject = userObject;
    }

    @Override
    public EditedCommitDetails getUserObject() {
        return myUserObject;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || getClass() != other.getClass()) {
            return false;
        }

        AmendChangeWrapper that = (AmendChangeWrapper) other;
        return myUserObject.getCommitHash().equals(that.myUserObject.getCommitHash());
    }

    @Override
    public String toString() {
        return myUserObject.getSubject();
    }

    @Override
    public int hashCode() {
        return myUserObject.getCommitHash().hashCode();
    }
}
