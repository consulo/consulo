// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.lineStatus;

import consulo.ui.annotation.RequiredUIAccess;

public abstract class PartialCommitHelper {
    private final String myContent;

    protected PartialCommitHelper(String content) {
        myContent = content;
    }

    public String getContent() {
        return myContent;
    }

    @RequiredUIAccess
    public abstract void applyChanges();
}
