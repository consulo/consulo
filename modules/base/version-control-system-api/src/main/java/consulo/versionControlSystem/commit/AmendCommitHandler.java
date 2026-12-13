// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.commit;

import consulo.disposer.Disposable;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface AmendCommitHandler {
    Project getProject();

    CommitToAmend getCommitToAmend();

    @RequiredUIAccess
    void setCommitToAmend(CommitToAmend commitToAmend);

    default boolean isAmendCommitMode() {
        return !(getCommitToAmend() instanceof CommitToAmend.None);
    }

    boolean isAmendCommitModeTogglingEnabled();

    void setAmendCommitModeTogglingEnabled(boolean enabled);

    boolean isAmendCommitModeSupported();

    boolean isAmendSpecificCommitSupported();

    void addAmendCommitModeListener(AmendCommitModeListener listener, Disposable parent);

    default CompletableFuture<List<CommitToAmend.Resolved>> getAmendSpecificCommitTargets() {
        return CompletableFuture.completedFuture(List.of());
    }
}
