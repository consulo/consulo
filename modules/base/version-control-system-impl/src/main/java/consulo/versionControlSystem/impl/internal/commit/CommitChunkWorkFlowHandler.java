// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.versionControlSystem.impl.internal.commit;

import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.change.CommitExecutor;
import consulo.versionControlSystem.impl.internal.ChangelistsLocalLineStatusTracker;
import consulo.versionControlSystem.impl.internal.LineStatusMarkerPopupPanel;
import consulo.versionControlSystem.lineStatus.LocalRange;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public class CommitChunkWorkFlowHandler extends UnifiedCommitWorkflowHandler implements Disposable {
    private final ChangelistsLocalLineStatusTracker myTracker;
    private final Supplier<LocalRange> myRangeProvider;
    private final CommitChunkPanel myUi;
    private final ChunkCommitMessagePolicy myCommitMessagePolicy;

    @RequiredUIAccess
    public static CommitChunkWorkFlowHandler create(ChangelistsLocalLineStatusTracker tracker, Supplier<LocalRange> rangeProvider) {
        CommitChunkWorkflow workflow = new CommitChunkWorkflow(tracker.getProject());
        CommitChunkPanel ui = new CommitChunkPanel(tracker, rangeProvider);
        ChunkCommitMessagePolicy commitMessagePolicy = new ChunkCommitMessagePolicy(tracker.getProject());
        return new CommitChunkWorkFlowHandler(tracker, rangeProvider, workflow, ui, commitMessagePolicy);
    }

    private CommitChunkWorkFlowHandler(ChangelistsLocalLineStatusTracker tracker,
                                       Supplier<LocalRange> rangeProvider,
                                       CommitChunkWorkflow workflow,
                                       CommitChunkPanel ui,
                                       ChunkCommitMessagePolicy commitMessagePolicy) {
        super(workflow, ui, VcsLocalize.commitDialogDefaultCommitOperationName(), commitMessagePolicy);
        myTracker = tracker;
        myRangeProvider = rangeProvider;
        myUi = ui;
        myCommitMessagePolicy = commitMessagePolicy;

        ui.setAmendCommitHandler(getAmendCommitHandler());
        ui.addExecutorListener(this::executorCalled, this);
    }

    @Override
    public CommitChunkPanel getUi() {
        return myUi;
    }

    @RequiredUIAccess
    @Override
    public CompletableFuture<Boolean> executorCalled(@Nullable CommitExecutor executor) {
        myTracker.setExcludedFromCommit(true);
        myTracker.setExcludedFromCommit(myRangeProvider.get(), false);
        return super.executorCalled(executor);
    }

    @RequiredUIAccess
    public void setPopup(Editor editor, Disposable popupDisposable) {
        myUi.addExecutionStartedListener(() -> LineStatusMarkerPopupPanel.hide(editor), popupDisposable);

        Disposer.register(popupDisposable, () -> myCommitMessagePolicy.saveTempChunkCommitMessage(myUi.getCommitMessage()));

        activate();
        if (myUi.getCommitMessage().isBlank()) {
            myUi.resetSize();
        }
    }

    @Override
    public void dispose() {
    }
}
