// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.versionControlSystem.change.ChangeList;

public final class ChangeListWrapper implements ChangesViewUserObjectTag {
    private final ChangeList myUserObject;

    public ChangeListWrapper(ChangeList userObject) {
        myUserObject = userObject;
    }

    @Override
    public ChangeList getUserObject() {
        return myUserObject;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || getClass() != other.getClass()) {
            return false;
        }

        ChangeListWrapper that = (ChangeListWrapper) other;
        return myUserObject.getName().equals(that.myUserObject.getName());
    }

    @Override
    public int hashCode() {
        return myUserObject.getName().hashCode();
    }

    @Override
    public String toString() {
        return myUserObject.getName();
    }
}
