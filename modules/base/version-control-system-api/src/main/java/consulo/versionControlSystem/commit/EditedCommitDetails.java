// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.commit;

import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

public final class EditedCommitDetails implements EditedCommitPresentation {
    private final @Nullable String myCurrentUser;
    private final String myCommitter;
    private final String myAuthor;
    private final VcsRevisionNumber myCommitHash;
    private final String mySubject;
    private final String myFullMessage;
    private final Collection<Change> myChanges;

    public EditedCommitDetails(@Nullable String currentUser,
                               String committer,
                               String author,
                               VcsRevisionNumber commitHash,
                               String subject,
                               String fullMessage,
                               Collection<Change> changes) {
        myCurrentUser = currentUser;
        myCommitter = committer;
        myAuthor = author;
        myCommitHash = commitHash;
        mySubject = subject;
        myFullMessage = fullMessage;
        myChanges = changes;
    }

    public @Nullable String getCurrentUser() {
        return myCurrentUser;
    }

    public String getCommitter() {
        return myCommitter;
    }

    public String getAuthor() {
        return myAuthor;
    }

    public VcsRevisionNumber getCommitHash() {
        return myCommitHash;
    }

    public String getSubject() {
        return mySubject;
    }

    public String getFullMessage() {
        return myFullMessage;
    }

    public Collection<Change> getChanges() {
        return myChanges;
    }
}
