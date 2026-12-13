// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.lineStatus;

import java.util.List;

public class PartialCommitContent {
    private final CharSequence myVcsContent;
    private final CharSequence myCurrentContent;
    private final List<LocalRange> myRangesToCommit;

    public PartialCommitContent(CharSequence vcsContent, CharSequence currentContent, List<LocalRange> rangesToCommit) {
        myVcsContent = vcsContent;
        myCurrentContent = currentContent;
        myRangesToCommit = rangesToCommit;
    }

    public CharSequence getVcsContent() {
        return myVcsContent;
    }

    public CharSequence getCurrentContent() {
        return myCurrentContent;
    }

    public List<LocalRange> getRangesToCommit() {
        return myRangesToCommit;
    }
}
