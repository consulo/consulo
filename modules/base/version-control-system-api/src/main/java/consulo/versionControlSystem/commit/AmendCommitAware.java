// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.commit;

import consulo.versionControlSystem.VcsException;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface AmendCommitAware {
    boolean isAmendCommitSupported();

    boolean isAmendSpecificCommitSupported();

    @Nullable String getLastCommitMessage(VirtualFile root) throws VcsException;

    CompletableFuture<EditedCommitDetails> getAmendCommitDetails(VirtualFile root, CommitToAmend commitToAmend);

    default CompletableFuture<List<CommitToAmend.Resolved>> getAmendSpecificCommitTargets(VirtualFile root) {
        return CompletableFuture.completedFuture(List.of());
    }
}
