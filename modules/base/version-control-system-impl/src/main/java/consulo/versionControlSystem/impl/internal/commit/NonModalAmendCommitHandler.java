// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal.commit;

import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.VcsMappingListener;
import consulo.versionControlSystem.change.CommitResultHandler;
import consulo.versionControlSystem.commit.AmendCommitAware;
import consulo.versionControlSystem.commit.CommitToAmend;
import consulo.versionControlSystem.commit.EditedCommitDetails;
import consulo.versionControlSystem.commit.EditedCommitPresentation;
import consulo.versionControlSystem.impl.internal.change.ChangesViewWorkflowManager;
import consulo.versionControlSystem.root.VcsRoot;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public class NonModalAmendCommitHandler extends AmendCommitHandlerImpl {
    private final UnifiedCommitWorkflowHandler myWorkflowHandler;

    private @Nullable VcsRoot myAmendRoot;
    private @Nullable CompletableFuture<EditedCommitDetails> myAmendDetailsGetter;
    private boolean myIsLoading;

    public NonModalAmendCommitHandler(UnifiedCommitWorkflowHandler workflowHandler) {
        super(workflowHandler);
        myWorkflowHandler = workflowHandler;

        workflowHandler.getWorkflow().addVcsCommitListener(new EditedCommitCleaner(), workflowHandler);

        setAmendRoot(getSingleRoot());
        getProject().getMessageBus().connect(workflowHandler).subscribe(
            VcsMappingListener.class,
            () -> getProject().getUIAccess().give(() -> setAmendRoot(getSingleRoot()))
        );
    }

    private void setAmendRoot(@Nullable VcsRoot amendRoot) {
        if (Objects.equals(myAmendRoot, amendRoot)) {
            return;
        }
        myAmendRoot = amendRoot;
        updateAmendCommitState();
    }

    @RequiredUIAccess
    private void setLoading(boolean isLoading) {
        if (myIsLoading == isLoading) {
            return;
        }
        myIsLoading = isLoading;
        myWorkflowHandler.updateDefaultCommitActionEnabled();
    }

    public boolean isLoading() {
        return myIsLoading;
    }

    public boolean isAmendWithoutChangesAllowed() {
        return !(getCommitToAmend() instanceof CommitToAmend.None) && myAmendRoot != null;
    }

    @RequiredUIAccess
    @Override
    protected void amendCommitModeToggled() {
        VcsRoot amendRoot = myAmendRoot;
        if (amendRoot == null) {
            super.amendCommitModeToggled();
            return;
        }
        VirtualFile root = amendRoot.getPath();
        AbstractVcs vcs = amendRoot.getVcs();
        if (vcs == null || !(vcs.getCheckinEnvironment() instanceof AmendCommitAware amendAware)) {
            super.amendCommitModeToggled();
            return;
        }

        fireAmendCommitModeToggled();
        myWorkflowHandler.updateDefaultCommitActionName();
        updateAmendCommitState();
        if (getCommitToAmend() instanceof CommitToAmend.None) {
            restoreAmendDetails();
        }
        else {
            loadAmendDetails(amendAware, root, getCommitToAmend());
        }
    }

    private void updateAmendCommitState() {
        VcsRoot amendRoot = myAmendRoot;
        getCommitContext().setCommitWithoutChangesRoots(
            !(getCommitToAmend() instanceof CommitToAmend.None) && amendRoot != null ? List.of(amendRoot) : List.of()
        );
    }

    @RequiredUIAccess
    private void loadAmendDetails(AmendCommitAware amendAware, VirtualFile root, CommitToAmend commitToAmend) {
        setLoading(true);
        setEditedCommit(EditedCommitPresentation.Loading.INSTANCE);
        CompletableFuture<EditedCommitDetails> amendDetailsGetter = amendAware.getAmendCommitDetails(root, commitToAmend);
        myAmendDetailsGetter = amendDetailsGetter;
        amendDetailsGetter.whenCompleteAsync((details, error) -> {
            if (error == null) {
                setAmendDetails(details);
            }
            else {
                setEditedCommit(null);
            }
            setLoading(false);
            myAmendDetailsGetter = null;
        }, UIAccess.current());
    }

    @RequiredUIAccess
    private void restoreAmendDetails() {
        CompletableFuture<EditedCommitDetails> amendDetailsGetter = myAmendDetailsGetter;
        if (amendDetailsGetter != null) {
            amendDetailsGetter.cancel(false);
        }
        myWorkflowHandler.updateDefaultCommitActionEnabled();

        restoreBeforeAmendMessage();
        setEditedCommit(null);
    }

    @RequiredUIAccess
    private void setAmendDetails(EditedCommitDetails amendDetails) {
        setAmendMessage(myWorkflowHandler.getCommitMessage(), amendDetails.getFullMessage());
        setEditedCommit(amendDetails);
    }

    private void setEditedCommit(@Nullable EditedCommitPresentation amendDetails) {
        ChangesViewWorkflowManager.getInstance(getProject()).setEditedCommit(amendDetails);
    }

    private class EditedCommitCleaner implements CommitResultHandler {
        @Override
        public void onSuccess(String commitMessage) {
            setEditedCommit(null);
        }

        @Override
        public void onFailure() {
            setEditedCommit(null);
        }
    }
}
