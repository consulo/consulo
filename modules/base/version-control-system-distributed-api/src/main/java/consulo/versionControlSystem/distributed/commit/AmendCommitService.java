// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.distributed.commit;

import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.versionControlSystem.VcsException;
import consulo.versionControlSystem.commit.AmendCommitAware;
import consulo.versionControlSystem.commit.CommitToAmend;
import consulo.versionControlSystem.commit.EditedCommitDetails;
import consulo.versionControlSystem.distributed.localize.DistributedVcsLocalize;
import consulo.versionControlSystem.distributed.repository.Repository;
import consulo.versionControlSystem.distributed.repository.VcsRepositoryManager;
import consulo.versionControlSystem.log.Hash;
import consulo.versionControlSystem.log.VcsFullCommitDetails;
import consulo.versionControlSystem.log.VcsLogData;
import consulo.versionControlSystem.log.VcsLogObjectsFactory;
import consulo.versionControlSystem.log.VcsProjectLog;
import consulo.versionControlSystem.log.VcsUser;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public abstract class AmendCommitService implements AmendCommitAware {
    private static final Logger LOG = Logger.getInstance(AmendCommitService.class);

    private static CompletableFuture<EditedCommitDetails> rejected(LocalizeValue message) {
        LOG.debug(message.get());
        return CompletableFuture.failedFuture(new VcsException(message));
    }

    protected final Project myProject;

    protected AmendCommitService(Project project) {
        myProject = project;
    }

    private VcsProjectLog getVcsLog() {
        return VcsProjectLog.getInstance(myProject);
    }

    private VcsLogObjectsFactory getVcsLogObjectsFactory() {
        return myProject.getInstance(VcsLogObjectsFactory.class);
    }

    @Override
    public CompletableFuture<EditedCommitDetails> getAmendCommitDetails(VirtualFile root, CommitToAmend commitToAmend) {
        Repository repository = VcsRepositoryManager.getInstance(myProject).getRepositoryForRootQuick(root);
        if (repository == null) {
            return rejected(DistributedVcsLocalize.errorMessageAmendNoRepositoryForRoot(root));
        }
        VcsLogData logData = getVcsLog().getDataManager();
        if (logData == null) {
            return rejected(DistributedVcsLocalize.errorMessageAmendNoVcsLogAvailable());
        }

        Hash commitHash;
        if (commitToAmend instanceof CommitToAmend.Resolved resolved) {
            commitHash = getVcsLogObjectsFactory().createHash(resolved.getHash().asString());
        }
        else if (commitToAmend instanceof CommitToAmend.Last.Unknown) {
            String lastCommitId = repository.getCurrentRevision();
            if (lastCommitId == null) {
                return rejected(DistributedVcsLocalize.errorMessageAmendRepositoryIsEmptyForRoot(root));
            }
            commitHash = getVcsLogObjectsFactory().createHash(lastCommitId);
        }
        else {
            throw new IllegalArgumentException("Cannot return commit details for CommitToAmend.None");
        }

        return getCommitDetails(logData, root, commitHash);
    }

    private CompletableFuture<EditedCommitDetails> getCommitDetails(VcsLogData logData, VirtualFile root, Hash hash) {
        CompletableFuture<EditedCommitDetails> promise = new CompletableFuture<>();

        promise.whenComplete((details, error) -> {
            if (error != null && !(error instanceof VcsException)) {
                LOG.error(error);
            }
        });
        logData.getCommitDetailsGetter().loadCommitsData(
            List.of(logData.getCommitIndex(hash, root)),
            commits -> setCommit(promise, hash, commits.isEmpty() ? null : commits.get(0), logData.getCurrentUser().get(root)),
            null
        );

        return promise;
    }

    private static void setCommit(CompletableFuture<EditedCommitDetails> promise,
                                  Hash hash,
                                  @Nullable VcsFullCommitDetails commit,
                                  @Nullable VcsUser currentUser) {
        if (commit == null) {
            LocalizeValue message = DistributedVcsLocalize.errorMessageAmendCommitCantGetDetailsForHash(hash);

            LOG.debug(message.get());
            promise.completeExceptionally(new VcsException(message));
        }
        else {
            promise.complete(EditedCommitDetailsExt.create(currentUser, commit));
        }
    }
}
