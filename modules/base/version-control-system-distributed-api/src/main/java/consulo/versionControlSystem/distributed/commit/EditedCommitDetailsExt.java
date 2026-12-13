// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.distributed.commit;

import consulo.versionControlSystem.commit.EditedCommitDetails;
import consulo.versionControlSystem.history.TextRevisionNumber;
import consulo.versionControlSystem.log.VcsFullCommitDetails;
import consulo.versionControlSystem.log.VcsUser;
import consulo.versionControlSystem.log.util.VcsUserUtil;
import org.jspecify.annotations.Nullable;

public final class EditedCommitDetailsExt {
    private EditedCommitDetailsExt() {
    }

    public static EditedCommitDetails create(@Nullable VcsUser currentUser, VcsFullCommitDetails commit) {
        return new EditedCommitDetails(
            currentUser == null ? null : VcsUserUtil.toExactString(currentUser),
            VcsUserUtil.toExactString(commit.getCommitter()),
            VcsUserUtil.toExactString(commit.getAuthor()),
            new TextRevisionNumber(commit.getId().asString()),
            commit.getSubject(),
            commit.getFullMessage(),
            commit.getChanges()
        );
    }
}
