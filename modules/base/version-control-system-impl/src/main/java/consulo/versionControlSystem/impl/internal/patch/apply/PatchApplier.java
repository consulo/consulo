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
package consulo.versionControlSystem.impl.internal.patch.apply;

import consulo.application.Application;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.application.progress.ProgressManager;
import consulo.localHistory.ActivityId;
import consulo.localHistory.Label;
import consulo.localHistory.LocalHistory;
import consulo.localHistory.LocalHistoryAction;
import consulo.localHistory.LocalHistoryException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationService;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.ref.SimpleReference;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.VcsActivity;
import consulo.versionControlSystem.VcsConfiguration;
import consulo.versionControlSystem.VcsNotifier;
import consulo.versionControlSystem.VcsShowConfirmationOption;
import consulo.versionControlSystem.change.ChangesUtil;
import consulo.versionControlSystem.change.CommitContext;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.change.VcsDirtyScopeManager;
import consulo.versionControlSystem.change.patch.ApplyPatchStatus;
import consulo.versionControlSystem.change.patch.FilePatch;
import consulo.versionControlSystem.impl.internal.change.patch.ApplyPatchAction;
import consulo.versionControlSystem.impl.internal.patch.PathMerger;
import consulo.versionControlSystem.lineStatus.PartialChangesUtil;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.ui.VcsBalloonProblemNotifier;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.ReadonlyStatusHandler;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * for patches. for shelve.
 */
public final class PatchApplier<BinaryType extends FilePatch> {
    private static final Logger LOG = Logger.getInstance(PatchApplier.class);
    private final Project myProject;
    private final VirtualFile myBaseDirectory;
    private final List<FilePatch> myPatches;
    private final @Nullable CommitContext myCommitContext;
    private final @Nullable LocalChangeList myTargetChangeList;
    private final List<FilePatch> myRemainingPatches;
    private final List<FilePatch> myFailedPatches;
    private final PathsVerifier<BinaryType> myVerifier;

    private final boolean myReverseConflict;
    private final @Nullable String myLeftConflictPanelTitle;
    private final @Nullable String myRightConflictPanelTitle;
    private final LocalizeValue myActivityName;
    private final @Nullable ActivityId myActivityId;

    private @Nullable CustomBinaryPatchApplier<BinaryType> myCustomForBinaries;
    private boolean myUnattended;

    private final List<ApplyPatchAttempt> myPendingMerges = new ArrayList<>();
    private List<Pair<VirtualFile, ApplyTextFilePatch>> myInternalTextPatches = List.of();

    public PatchApplier(
        Project project,
        VirtualFile baseDirectory,
        List<FilePatch> patches,
        @Nullable LocalChangeList targetChangeList,
        @Nullable CommitContext commitContext,
        boolean reverseConflict,
        @Nullable String leftConflictPanelTitle,
        @Nullable String rightConflictPanelTitle,
        LocalizeValue activityName,
        @Nullable ActivityId activityId
    ) {
        myProject = project;
        myBaseDirectory = baseDirectory;
        myPatches = patches;
        myTargetChangeList = targetChangeList;
        myCommitContext = commitContext;
        myReverseConflict = reverseConflict;
        myLeftConflictPanelTitle = leftConflictPanelTitle;
        myRightConflictPanelTitle = rightConflictPanelTitle;
        myRemainingPatches = new ArrayList<>();
        myFailedPatches = new ArrayList<>();
        myVerifier = new PathsVerifier<>(myProject, myBaseDirectory, myPatches, new PathsVerifier.BaseMapper() {
            @Override
            public @Nullable VirtualFile getFile(FilePatch patch, String path) {
                return PathMerger.getFile(myBaseDirectory, path);
            }

            @Override
            public FilePath getPath(FilePatch patch, String path) {
                return PathMerger.getFile(VcsUtil.getFilePath(myBaseDirectory), path);
            }
        });
        myActivityName = activityName;
        myActivityId = activityId;
    }

    public void setIgnoreContentRootsCheck() {
        myVerifier.setIgnoreContentRootsCheck(true);
    }

    public PatchApplier(
        Project project,
        VirtualFile baseDirectory,
        List<FilePatch> patches,
        @Nullable LocalChangeList targetChangeList,
        @Nullable CommitContext commitContext
    ) {
        this(project, baseDirectory, patches, targetChangeList, commitContext, false, null, null,
            VcsLocalize.activityNameApplyPatch(), VcsActivity.ApplyPatch);
    }

    public void setCustomForBinaries(@Nullable CustomBinaryPatchApplier<BinaryType> customForBinaries) {
        myCustomForBinaries = customForBinaries;
    }

    public void setRequireVcsRoot(boolean requireVcsRoot) {
        myVerifier.setRequireVcsRoot(requireVcsRoot);
    }

    public void setUnattended(boolean unattended) {
        myUnattended = unattended;
    }

    public List<FilePatch> getRemainingPatches() {
        return myRemainingPatches;
    }

    public Collection<FilePatch> getFailedPatches() {
        return myFailedPatches;
    }

    private List<BinaryType> getBinaryPatches() {
        return ContainerUtil.mapNotNull(myVerifier.getBinaryPatches(), patchInfo -> patchInfo.getSecond().getPatch());
    }

    public void execute() {
        execute(true, false);
    }

    public ApplyPatchStatus execute(boolean showSuccessNotification, boolean silentAddDelete) {
        return executePatchGroup(Collections.singletonList(this), myTargetChangeList, showSuccessNotification, silentAddDelete,
            myActivityName, myActivityId);
    }

    @RequiredUIAccess
    private static <T> CompletableFuture<T> runWithDefaultConfirmations(
        Project project,
        boolean resetConfirmations,
        Supplier<CompletableFuture<T>> task
    ) {
        if (!resetConfirmations) {
            return task.get();
        }
        else {
            ProjectLevelVcsManager vcsManager = ProjectLevelVcsManager.getInstance(project);
            VcsShowConfirmationOption addConfirmation = vcsManager.getStandardConfirmation(VcsConfiguration.StandardConfirmation.ADD, null);
            VcsShowConfirmationOption deleteConfirmation =
                vcsManager.getStandardConfirmation(VcsConfiguration.StandardConfirmation.REMOVE, null);

            VcsShowConfirmationOption.Value addConfirmationValue = addConfirmation.getValue();
            VcsShowConfirmationOption.Value deleteConfirmationValue = deleteConfirmation.getValue();
            addConfirmation.setValue(VcsShowConfirmationOption.Value.DO_ACTION_SILENTLY);
            deleteConfirmation.setValue(VcsShowConfirmationOption.Value.DO_ACTION_SILENTLY);
            Runnable restore = () -> {
                addConfirmation.setValue(addConfirmationValue);
                deleteConfirmation.setValue(deleteConfirmationValue);
            };
            CompletableFuture<T> future;
            try {
                future = task.get();
            }
            catch (RuntimeException e) {
                restore.run();
                throw e;
            }
            return future.whenComplete((result, error) -> restore.run());
        }
    }

    public static ApplyPatchStatus executePatchGroup(
        Collection<? extends PatchApplier<?>> group,
        @Nullable LocalChangeList localChangeList
    ) {
        return executePatchGroup(group, localChangeList, true, false, VcsLocalize.activityNameApplyPatch(), VcsActivity.ApplyPatch);
    }

    public static ApplyPatchStatus executePatchGroup(
        Collection<? extends PatchApplier<?>> group,
        @Nullable LocalChangeList localChangeList,
        LocalizeValue activityName,
        ActivityId activityId
    ) {
        return executePatchGroup(group, localChangeList, true, false, activityName, activityId);
    }

    /**
     * Pass 'null' {@code targetChangeList} if changelist doesn't matter, changes will be applied as-it into default changelist.
     * If default changelist is changed before refresh, a race is possible that will put some of applied changes into the new
     * default changelist.
     * <p>
     * If {@code targetChangeList} is specified, method will need to synchronously await for CLM refresh.
     * In this case, current thread MUST NOT be EDT or hold ReadLock, to prevent deadlock with VFS refresh.
     */
    private static ApplyPatchStatus executePatchGroup(
        Collection<? extends PatchApplier<?>> group,
        @Nullable LocalChangeList targetChangeList,
        boolean showSuccessNotification,
        boolean silentAddDelete,
        LocalizeValue activityName,
        @Nullable ActivityId activityId
    ) {
        if (group.isEmpty()) {
            return ApplyPatchStatus.SUCCESS; //?
        }

        PatchApplier<?> firstApplier = group.iterator().next();
        Project project = firstApplier.myProject;
        return PartialChangesUtil.computeUnderChangeListSync(project, targetChangeList, () -> {
            @Nullable ApplyPatchStatus result = ApplyPatchStatus.SUCCESS;
            for (PatchApplier<?> patchApplier : group) {
                result = ApplyPatchStatus.and(result, patchApplier.nonWriteActionPreCheck());
            }

            Label beforeLabel = LocalHistory.getInstance().putSystemLabel(project, VcsLocalize.patchApplyBeforePatchLabelText());
            TriggerAdditionOrDeletion trigger = new TriggerAdditionOrDeletion(project);

            UIAccess uiAccess = project.getUIAccess();
            @Nullable ApplyPatchStatus preCheckStatus = result;
            Supplier<CompletableFuture<@Nullable ApplyPatchStatus>> applyTask = () -> applyUnderCommand(
                project,
                group,
                trigger,
                preCheckStatus,
                silentAddDelete,
                activityName,
                activityId,
                uiAccess
            );
            result = uiAccess.giveAsync(applyTask).thenCompose(Function.identity()).join();
            result = result == null ? ApplyPatchStatus.FAILURE : result;

            trigger.processIt();

            boolean rollback = false;
            if (result == ApplyPatchStatus.FAILURE) {
                rollback = askToRollback(project, group);
            }
            if (result == ApplyPatchStatus.ABORT || rollback) {
                rollbackUnderProgressIfNeeded(project, beforeLabel);
            }

            if (showSuccessNotification || !ApplyPatchStatus.SUCCESS.equals(result)) {
                showApplyStatus(project, result);
            }

            Set<FilePath> directlyAffected = new HashSet<>();
            Set<VirtualFile> indirectlyAffected = new HashSet<>();
            for (PatchApplier<?> applier : group) {
                directlyAffected.addAll(applier.getDirectlyAffected());
                indirectlyAffected.addAll(applier.getIndirectlyAffected());
            }
            directlyAffected.addAll(trigger.getAffected());
            refreshPassedFiles(project, directlyAffected, indirectlyAffected);

            return result;
        });
    }

    @RequiredUIAccess
    private static CompletableFuture<@Nullable ApplyPatchStatus> applyUnderCommand(
        Project project,
        Collection<? extends PatchApplier<?>> group,
        TriggerAdditionOrDeletion trigger,
        @Nullable ApplyPatchStatus preCheckStatus,
        boolean silentAddDelete,
        LocalizeValue activityName,
        @Nullable ActivityId activityId,
        UIAccess uiAccess
    ) {
        LocalHistoryAction action = activityId != null ? LocalHistory.getInstance().startAction(activityName, activityId) : null;
        CompletableFuture<@Nullable ApplyPatchStatus> future;
        try {
            future = runWithDefaultConfirmations(project, silentAddDelete, () -> {
                SimpleReference<@Nullable ApplyPatchStatus> refStatus = SimpleReference.create(preCheckStatus);
                List<PatchApplier<?>> executed = new ArrayList<>();
                CommandProcessor.getInstance().newCommand()
                    .project(project)
                    .name(VcsLocalize.patchApplyCommand())
                    .run(() -> {
                        for (PatchApplier<?> applier : group) {
                            refStatus.set(ApplyPatchStatus.and(refStatus.get(), applier.createFiles()));
                            applier.addSkippedItems(trigger);
                        }
                        trigger.prepare();
                        if (refStatus.get() == ApplyPatchStatus.SUCCESS) {
                            // all pre-check results are valuable only if not successful; actual status we can receive after executeWritable
                            refStatus.set(null);
                        }
                        for (PatchApplier<?> applier : group) {
                            refStatus.set(ApplyPatchStatus.and(refStatus.get(), applier.prepareWritable()));
                            executed.add(applier);
                            if (refStatus.get() == ApplyPatchStatus.ABORT) {
                                break;
                            }
                        }
                    });

                CompletableFuture<@Nullable ApplyPatchStatus> chain = CompletableFuture.completedFuture(refStatus.get());
                for (PatchApplier<?> applier : executed) {
                    chain = chain.thenComposeAsync(status -> applier.finishWritable(status, uiAccess), uiAccess);
                }
                return chain;
            });
        }
        catch (RuntimeException e) {
            future = CompletableFuture.failedFuture(e);
        }

        return future.whenCompleteAsync((status, error) -> {
            trigger.cleanup();
            if (action != null) {
                action.finish();
            }
        }, uiAccess);
    }

    private static boolean askToRollback(Project project, Collection<? extends PatchApplier<?>> group) {
        if (ContainerUtil.<PatchApplier<?>>exists(group, applier -> applier.myUnattended)) {
            return true;
        }

        Collection<FilePatch> allFailed = ContainerUtil.<FilePatch, PatchApplier<?>>concat(group, PatchApplier::getFailedPatches);
        boolean shouldInformAboutBinaries = ContainerUtil.<PatchApplier<?>>exists(group, applier -> !applier.getBinaryPatches().isEmpty());
        List<FilePath> filePaths = ContainerUtil.map(
            allFailed,
            filePatch -> VcsUtil.getFilePath(ObjectUtil.chooseNotNull(filePatch.getAfterName(), filePatch.getBeforeName()), false)
        );

        StringBuilder text = new StringBuilder();
        text.append(VcsLocalize.patchApplyRollbackPrompt(filePaths.size()).get()).append("<br>");
        for (FilePath filePath : filePaths) {
            text.append(XmlStringUtil.escapeString(filePath.getPresentableUrl())).append("<br>");
        }
        text.append(VcsLocalize.patchApplyRollbackPromptBottom().get());
        if (shouldInformAboutBinaries) {
            text.append("<br>").append(VcsLocalize.patchApplyRollbackWillNotAffectBinariesInfo().get());
        }

        Supplier<CompletableFuture<Boolean>> dialog = () -> MessageBoxes.yesNo()
            .asWarning()
            .title(VcsLocalize.patchApplyPartlyFailedTitle())
            .text(LocalizeValue.of(text.toString()))
            .showAsync(project);
        return Boolean.TRUE.equals(project.getUIAccess().giveAsync(dialog).thenCompose(Function.identity()).join());
    }

    private static void rollbackUnderProgressIfNeeded(Project project, Label labelToRevert) {
        Runnable rollback = () -> {
            NotificationService notificationService = NotificationService.getInstance();
            try {
                labelToRevert.revert(project, project.getBaseDir());
                notificationService.newWarn(VcsNotifier.IMPORTANT_ERROR_NOTIFICATION)
                    .title(VcsLocalize.patchApplyAbortedTitle())
                    .content(VcsLocalize.patchApplyAbortedMessage())
                    .notify(project);
            }
            catch (LocalHistoryException e) {
                LOG.warn("Failed to revert patch application changes to local history label", e);
                notificationService.newWarn(VcsNotifier.IMPORTANT_ERROR_NOTIFICATION)
                    .title(VcsLocalize.patchApplyRollbackFailedTitle())
                    .content(VcsLocalize.patchApplyRollbackFailedMessage())
                    .notify(project);
            }
        };
        if (UIAccess.isUIThread()) {
            Application.get().getInstance(ProgressBuilderFactory.class)
                .newProgressBuilder(project, VcsLocalize.patchApplyRollbackProgressTitle())
                .cancelable()
                .modal()
                .execute(UIAccess.current(), () -> Coroutine.first(CodeExecution.<Object, Object>apply((input, continuation) -> {
                    rollback.run();
                    return input;
                })));
        }
        else {
            ProgressManager.progress(VcsLocalize.patchApplyRollbackProgress());
            rollback.run();
        }
    }

    private ApplyPatchStatus nonWriteActionPreCheck() {
        List<FilePatch> failedPreCheck = myVerifier.nonWriteActionPreCheck();
        List<FilePatch> skipped = myVerifier.getSkipped();

        myRemainingPatches.addAll(myPatches);
        myFailedPatches.addAll(failedPreCheck);
        myPatches.removeAll(failedPreCheck);
        myPatches.removeAll(skipped);

        if (!failedPreCheck.isEmpty()) {
            return ApplyPatchStatus.FAILURE;
        }
        else if (skipped.isEmpty()) {
            return ApplyPatchStatus.SUCCESS;
        }
        else if (skipped.size() == myPatches.size()) {
            return ApplyPatchStatus.ALREADY_APPLIED;
        }
        else {
            return ApplyPatchStatus.PARTIAL;
        }
    }

    @RequiredUIAccess
    private @Nullable ApplyPatchStatus prepareWritable() {
        myPendingMerges.clear();
        ReadonlyStatusHandler.OperationStatus readOnlyFilesStatus =
            ReadonlyStatusHandler.getInstance(myProject).ensureFilesWritable(myVerifier.getWritableFiles());
        if (readOnlyFilesStatus.hasReadonlyFiles()) {
            showError(myProject, readOnlyFilesStatus.getReadonlyFilesMessage(), true);
            return ApplyPatchStatus.ABORT;
        }

        myFailedPatches.addAll(myVerifier.filterBadFileTypePatches());
        ApplyPatchStatus initStatus = myFailedPatches.isEmpty() ? null : ApplyPatchStatus.FAILURE;

        myInternalTextPatches = myVerifier.getTextPatches();
        markInternalOperation(myInternalTextPatches, true);
        return ApplyPatchStatus.and(initStatus, actualApply(myInternalTextPatches, myVerifier.getBinaryPatches(), myCommitContext));
    }

    @RequiredUIAccess
    private CompletableFuture<@Nullable ApplyPatchStatus> finishWritable(@Nullable ApplyPatchStatus status, UIAccess uiAccess) {
        List<ApplyPatchAttempt> merges = new ArrayList<>(myPendingMerges);
        myPendingMerges.clear();

        List<Pair<VirtualFile, ApplyTextFilePatch>> textPatches = myInternalTextPatches;
        if (myUnattended && !merges.isEmpty()) {
            for (ApplyPatchAttempt merge : merges) {
                myFailedPatches.add(merge.getPatch().getPatch());
            }
            markInternalOperation(textPatches, false);
            return CompletableFuture.completedFuture(ApplyPatchStatus.and(status, ApplyPatchStatus.FAILURE));
        }

        CompletableFuture<@Nullable ApplyPatchStatus> chain = CompletableFuture.completedFuture(status);
        if (status != ApplyPatchStatus.ABORT) {
            for (ApplyPatchAttempt merge : merges) {
                chain = chain.thenComposeAsync(current -> {
                    if (current == ApplyPatchStatus.ABORT) {
                        return CompletableFuture.completedFuture(current);
                    }
                    return merge.runMerge().thenApplyAsync(mergeStatus -> onMerged(merge, current, mergeStatus), uiAccess);
                }, uiAccess);
            }
        }

        return chain.whenCompleteAsync((result, error) -> markInternalOperation(textPatches, false), uiAccess)
            .thenApply(result -> result == null ? ApplyPatchStatus.SUCCESS : result); // return SUCCESS if nothing was done
    }

    @RequiredUIAccess
    private @Nullable ApplyPatchStatus onMerged(
        ApplyPatchAttempt merge,
        @Nullable ApplyPatchStatus status,
        @Nullable ApplyPatchStatus mergeStatus
    ) {
        if (mergeStatus == ApplyPatchStatus.ABORT) {
            return mergeStatus;
        }
        ApplyPatchStatus result = ApplyPatchStatus.and(status, mergeStatus);
        if (mergeStatus == ApplyPatchStatus.FAILURE) {
            myFailedPatches.add(merge.getPatch().getPatch());
            return result;
        }
        if (mergeStatus != ApplyPatchStatus.SKIP) {
            try {
                myVerifier.doMoveIfNeeded(merge.getFile());
            }
            catch (IOException e) {
                showError(myProject, e.getMessage(), true);
                return ApplyPatchStatus.ABORT;
            }
            myRemainingPatches.remove(merge.getPatch().getPatch());
        }
        return result;
    }

    @RequiredUIAccess
    private ApplyPatchStatus createFiles() {
        Boolean isSuccess = myProject.getApplication().runWriteAction((Supplier<Boolean>) () -> {
            List<FilePatch> filePatches = myVerifier.execute();
            myFailedPatches.addAll(filePatches);
            myPatches.removeAll(filePatches);
            return myFailedPatches.isEmpty();
        });
        return isSuccess ? ApplyPatchStatus.SUCCESS : ApplyPatchStatus.FAILURE;
    }

    private void addSkippedItems(TriggerAdditionOrDeletion trigger) {
        trigger.addExisting(myVerifier.getToBeAdded());
        trigger.addDeleted(myVerifier.getToBeDeleted());
    }

    private static void markInternalOperation(List<Pair<VirtualFile, ApplyTextFilePatch>> textPatches, boolean set) {
        for (Pair<VirtualFile, ApplyTextFilePatch> patch : textPatches) {
            ChangesUtil.markInternalOperation(patch.getFirst(), set);
        }
    }

    private List<FilePath> getDirectlyAffected() {
        return myVerifier.getDirectlyAffected();
    }

    private List<VirtualFile> getIndirectlyAffected() {
        return myVerifier.getAllAffected();
    }

    private static void refreshPassedFiles(
        Project project,
        Collection<? extends FilePath> directlyAffected,
        Collection<? extends VirtualFile> indirectlyAffected
    ) {
        LocalFileSystem lfs = LocalFileSystem.getInstance();
        for (FilePath filePath : directlyAffected) {
            lfs.refreshAndFindFileByIoFile(filePath.getIOFile());
        }
        if (project.isDisposed()) {
            return;
        }

        VcsDirtyScopeManager vcsDirtyScopeManager = VcsDirtyScopeManager.getInstance(project);
        vcsDirtyScopeManager.filePathsDirty(directlyAffected, null);
        vcsDirtyScopeManager.filesDirty(indirectlyAffected, null);
    }

    @RequiredUIAccess
    private @Nullable ApplyPatchStatus actualApply(
        List<Pair<VirtualFile, ApplyTextFilePatch>> textPatches,
        List<Pair<VirtualFile, ApplyFilePatchBase<BinaryType>>> binaryPatches,
        @Nullable CommitContext commitContext
    ) {
        ApplyPatchContext context = new ApplyPatchContext(myBaseDirectory, 0, true, true);
        ApplyPatchStatus status;

        try {
            status = applyList(textPatches, context, null, commitContext);

            if (status == ApplyPatchStatus.ABORT) {
                return status;
            }

            CustomBinaryPatchApplier<BinaryType> customForBinaries = myCustomForBinaries;
            if (customForBinaries == null) {
                status = applyList(binaryPatches, context, status, commitContext);
            }
            else {
                ApplyPatchStatus patchStatus = customForBinaries.apply(binaryPatches);
                List<FilePatch> appliedPatches = customForBinaries.getAppliedPatches();
                moveForCustomBinaries(binaryPatches, appliedPatches);

                status = ApplyPatchStatus.and(status, patchStatus);
                myRemainingPatches.removeAll(appliedPatches);
            }
        }
        catch (IOException e) {
            showError(myProject, e.getMessage(), true);
            return ApplyPatchStatus.ABORT;
        }
        return status;
    }

    @RequiredUIAccess
    private void moveForCustomBinaries(
        List<Pair<VirtualFile, ApplyFilePatchBase<BinaryType>>> patches,
        List<FilePatch> appliedPatches
    ) throws IOException {
        for (Pair<VirtualFile, ApplyFilePatchBase<BinaryType>> patch : patches) {
            if (appliedPatches.contains(patch.getSecond().getPatch())) {
                myVerifier.doMoveIfNeeded(patch.getFirst());
            }
        }
    }

    @RequiredUIAccess
    private <V extends FilePatch, T extends ApplyFilePatchBase<V>> @Nullable ApplyPatchStatus applyList(
        List<Pair<VirtualFile, T>> patches,
        ApplyPatchContext context,
        @Nullable ApplyPatchStatus status,
        @Nullable CommitContext commitContext
    ) throws IOException {
        ApplyPatchStatus result = status;
        for (Pair<VirtualFile, T> patch : patches) {
            ApplyPatchAttempt attempt = ApplyPatchAction.applyOnly(
                myProject,
                patch.getSecond(),
                context,
                patch.getFirst(),
                commitContext,
                myReverseConflict,
                myLeftConflictPanelTitle,
                myRightConflictPanelTitle
            );
            if (attempt.isMergeNeeded()) {
                myPendingMerges.add(attempt);
                continue;
            }

            ApplyPatchStatus patchStatus = attempt.getStatus();
            if (patchStatus == ApplyPatchStatus.ABORT) {
                return patchStatus;
            }

            result = ApplyPatchStatus.and(result, patchStatus);
            if (patchStatus == ApplyPatchStatus.FAILURE) {
                myFailedPatches.add(patch.getSecond().getPatch());
                continue;
            }
            if (patchStatus != ApplyPatchStatus.SKIP) {
                myVerifier.doMoveIfNeeded(patch.getFirst());
                myRemainingPatches.remove(patch.getSecond().getPatch());
            }
        }
        return result;
    }

    private static void showApplyStatus(Project project, ApplyPatchStatus status) {
        NotificationService notificationService = NotificationService.getInstance();
        if (status == ApplyPatchStatus.ALREADY_APPLIED) {
            notificationService.newInfo(VcsNotifier.STANDARD_NOTIFICATION)
                .title(VcsLocalize.patchApplyNotificationTitle())
                .content(VcsLocalize.patchApplyAlreadyApplied())
                .notify(project);
        }
        else if (status == ApplyPatchStatus.PARTIAL) {
            notificationService.newInfo(VcsNotifier.STANDARD_NOTIFICATION)
                .title(VcsLocalize.patchApplyNotificationTitle())
                .content(VcsLocalize.patchApplyPartiallyApplied())
                .notify(project);
        }
        else if (status == ApplyPatchStatus.SUCCESS) {
            notificationService.newSuccess(VcsBalloonProblemNotifier.NOTIFICATION_GROUP)
                .content(VcsLocalize.patchApplySuccessAppliedText())
                .notify(project);
        }
    }

    public static void showError(Project project, LocalizeValue message, boolean error) {
        showError(project, message.get(), error);
    }

    public static void showError(Project project, @Nullable String message, boolean error) {
        Application application = Application.get();
        if (application.isUnitTestMode()) {
            return;
        }
        LocalizeValue title = VcsLocalize.patchApplyDialogTitle();
        LocalizeValue text = LocalizeValue.ofNullable(message);
        project.getUIAccess().give(() -> {
            if (error) {
                MessageBoxes.okError(text).title(title).showAsync(project);
            }
            else {
                MessageBoxes.okInfo(text).title(title).showAsync(project);
            }
        });
    }
}
