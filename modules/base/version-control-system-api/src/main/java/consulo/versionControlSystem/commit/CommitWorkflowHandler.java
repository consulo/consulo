// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.commit;

import consulo.versionControlSystem.change.CommitExecutor;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

public interface CommitWorkflowHandler {
    AmendCommitHandler getAmendCommitHandler();

    /**
     * @see CommitExecutor#getId
     */
    @Nullable CommitExecutor getExecutor(String executorId);

    boolean isExecutorEnabled(CommitExecutor executor);

    @RequiredUIAccess
    void execute(CommitExecutor executor);

    default CommitWorkflowHandlerState getState() {
        return new CommitWorkflowHandlerState(!(getAmendCommitHandler().getCommitToAmend() instanceof CommitToAmend.None), false);
    }
}
