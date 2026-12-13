// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.commit;

public sealed interface EditedCommitPresentation permits EditedCommitDetails, EditedCommitPresentation.Loading {
    final class Loading implements EditedCommitPresentation {
        public static final Loading INSTANCE = new Loading();

        private Loading() {
        }
    }
}
