/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal.change.patch;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.application.Application;
import consulo.diff.DiffManager;
import consulo.diff.InvalidDiffRequestException;
import consulo.diff.internal.DiffUserDataKeysEx;
import consulo.diff.merge.MergeRequest;
import consulo.diff.merge.MergeResult;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.localize.ActionLocalize;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationService;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.util.collection.ContainerUtil;
import consulo.util.io.FileUtil;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ref.SimpleReference;
import consulo.versionControlSystem.VcsApplicationSettings;
import consulo.versionControlSystem.VcsNotifier;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.CommitContext;
import consulo.versionControlSystem.change.patch.ApplyPatchStatus;
import consulo.versionControlSystem.change.patch.FilePatch;
import consulo.versionControlSystem.change.patch.PatchEP;
import consulo.versionControlSystem.change.patch.TextFilePatch;
import consulo.versionControlSystem.impl.internal.patch.BaseRevisionTextPatchEP;
import consulo.versionControlSystem.impl.internal.patch.PatchDiffRequestFactory;
import consulo.versionControlSystem.impl.internal.patch.apply.AppliedTextPatch;
import consulo.versionControlSystem.impl.internal.patch.apply.ApplyFilePatch;
import consulo.versionControlSystem.impl.internal.patch.apply.ApplyFilePatchBase;
import consulo.versionControlSystem.impl.internal.patch.apply.ApplyPatchAttempt;
import consulo.versionControlSystem.impl.internal.patch.apply.ApplyPatchContext;
import consulo.versionControlSystem.impl.internal.patch.apply.ApplyPatchForBaseRevisionTexts;
import consulo.versionControlSystem.impl.internal.patch.apply.GenericPatchApplier;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static consulo.versionControlSystem.impl.internal.patch.PatchFileType.isPatchFile;

@ActionImpl(
    id = "ChangesView.ApplyPatch",
    parents = {
        @ActionParentRef(
            value = @ActionRef(id = IdeActions.GROUP_PROJECT_VIEW_POPUP),
            anchor = ActionRefAnchor.AFTER,
            relatedToAction = @ActionRef(id = "ProjectViewEditSource")
        ),
        @ActionParentRef(
            value = @ActionRef(id = IdeActions.GROUP_NAVBAR_POPUP),
            anchor = ActionRefAnchor.AFTER,
            relatedToAction = @ActionRef(id = IdeActions.ACTION_EDIT_SOURCE)
        ),
        @ActionParentRef(
            value = @ActionRef(id = "FavoritesViewPopupMenu"),
            anchor = ActionRefAnchor.AFTER,
            relatedToAction = @ActionRef(id = IdeActions.ACTION_EDIT_SOURCE)
        ),
    }
)
public class ApplyPatchAction extends LegacyDumbAwareAction {
    private static final Logger LOG = Logger.getInstance(ApplyPatchAction.class);

    public ApplyPatchAction() {
        super(ActionLocalize.actionChangesviewApplypatchText(), ActionLocalize.actionChangesviewApplypatchDescription());
    }

    @Override
    public void update(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        if (isProjectOrScopeView(e.getPlace())) {
            VirtualFile vFile = e.getData(VirtualFile.KEY);
            e.getPresentation().setEnabledAndVisible(project != null && isPatchFile(vFile));
        }
        else {
            e.getPresentation().setVisible(true);
            e.getPresentation().setEnabled(project != null);
        }
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        if (ChangeListManager.getInstance(project).isFreezedWithNotification("Can not apply patch now")) {
            return;
        }
        FileDocumentManager.getInstance().saveAllDocuments();

        VirtualFile vFile = null;
        String place = e.getPlace();
        if (isProjectOrScopeView(place) || ActionPlaces.MAIN_MENU.equals(place)) {
            vFile = e.getData(VirtualFile.KEY);
        }
        if (isPatchFile(vFile)) {
            showApplyPatch(project, vFile);
        }
        else {
            FileChooserDescriptor descriptor = ApplyPatchDifferentiatedDialog.createSelectPatchDescriptor();
            VcsApplicationSettings settings = VcsApplicationSettings.getInstance();
            VirtualFile toSelect = settings.getState().PATCH_STORAGE_LOCATION == null
                ? null
                : LocalFileSystem.getInstance().refreshAndFindFileByIoFile(new File(settings.getState().PATCH_STORAGE_LOCATION));

            FileChooser.chooseFile(descriptor, project, toSelect).whenComplete((file, error) -> {
                if (error != null) {
                    return;
                }

                VirtualFile parent = file.getParent();
                if (parent != null) {
                    settings.getState().PATCH_STORAGE_LOCATION = FileUtil.toSystemDependentName(parent.getPath());
                }
                showApplyPatch(project, file);
            });
        }
    }

    private static boolean isProjectOrScopeView(String place) {
        return place.equals(ActionPlaces.PROJECT_VIEW_POPUP) || place.equals(ActionPlaces.SCOPE_VIEW_POPUP);
    }

    // used by TeamCity plugin
    @RequiredUIAccess
    public static void showApplyPatch(Project project, VirtualFile file) {
        new ApplyPatchDifferentiatedDialog(
            project,
            new ApplyPatchDefaultExecutor(project),
            List.of(new ImportToShelfExecutor(project)),
            ApplyPatchMode.APPLY,
            file
        ).showAsync();
    }

    @RequiredUIAccess
    public static Boolean showAndGetApplyPatch(Project project, File file) {
        VirtualFile vFile = VirtualFileUtil.findFileByIoFile(file, true);
        String patchPath = file.getPath();
        if (vFile == null) {
            NotificationService.getInstance()
                .newError(VcsNotifier.NOTIFICATION_GROUP_ID)
                .content(LocalizeValue.localizeTODO("Can't find patch file " + patchPath))
                .notify(project);
            return false;
        }
        if (!isPatchFile(file)) {
            NotificationService.getInstance()
                .newError(VcsNotifier.NOTIFICATION_GROUP_ID)
                .content(LocalizeValue.localizeTODO("Selected file " + patchPath + " is not patch type file "))
                .notify(project);
            return false;
        }

        ApplyPatchDifferentiatedDialog dialog = new ApplyPatchDifferentiatedDialog(
            project,
            new ApplyPatchDefaultExecutor(project),
            List.of(),
            ApplyPatchMode.APPLY_PATCH_IN_MEMORY,
            vFile
        );
        dialog.setModal(true);
        dialog.showAsync();
        return true;
    }

    public static void applySkipDirs(List<FilePatch> patches, int skipDirs) {
        if (skipDirs < 1) {
            return;
        }
        for (FilePatch patch : patches) {
            patch.setBeforeName(skipN(patch.getBeforeName(), skipDirs));
            patch.setAfterName(skipN(patch.getAfterName(), skipDirs));
        }
    }

    private static String skipN(String path, int num) {
        String[] pieces = path.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = num; i < pieces.length; i++) {
            String piece = pieces[i];
            sb.append('/').append(piece);
        }
        return sb.toString();
    }

    @RequiredUIAccess
    public static ApplyPatchAttempt applyOnly(
        @Nullable Project project,
        ApplyFilePatchBase patch,
        @Nullable ApplyPatchContext context,
        VirtualFile file,
        @Nullable CommitContext commitContext,
        boolean reverse,
        @Nullable String leftPanelTitle,
        @Nullable String rightPanelTitle
    ) {
        ApplyFilePatch.Result result = tryApplyPatch(project, patch, context, file, commitContext);

        ApplyPatchStatus status = result.getStatus();
        if (ApplyPatchStatus.ALREADY_APPLIED.equals(status) || ApplyPatchStatus.SUCCESS.equals(status)) {
            return ApplyPatchAttempt.done(file, patch, status);
        }

        ApplyPatchForBaseRevisionTexts mergeData = result.getMergeData();
        if (mergeData == null) {
            return ApplyPatchAttempt.done(file, patch, status);
        }

        Document document = FileDocumentManager.getInstance().getDocument(file);
        if (document == null) {
            return ApplyPatchAttempt.done(file, patch, ApplyPatchStatus.FAILURE);
        }

        String baseContent = toString(mergeData.getBase());
        String localContent = toString(mergeData.getLocal());
        String patchedContent = mergeData.getPatched();

        if (localContent == null) {
            return ApplyPatchAttempt.done(file, patch, ApplyPatchStatus.FAILURE);
        }

        return ApplyPatchAttempt.merge(
            file,
            patch,
            () -> showMerge(
                project,
                patch,
                file,
                document,
                baseContent,
                localContent,
                patchedContent,
                reverse,
                leftPanelTitle,
                rightPanelTitle
            )
        );
    }

    @RequiredUIAccess
    private static CompletableFuture<ApplyPatchStatus> showMerge(
        @Nullable Project project,
        ApplyFilePatchBase patch,
        VirtualFile file,
        Document document,
        @Nullable String baseContent,
        String localContent,
        String patchedContent,
        boolean reverse,
        @Nullable String leftPanelTitle,
        @Nullable String rightPanelTitle
    ) {
        CompletableFuture<ApplyPatchStatus> future = new CompletableFuture<>();
        SimpleReference<ApplyPatchStatus> cancelStatusReference = SimpleReference.create();
        Consumer<MergeResult> callback = mergeResult -> {
            FileDocumentManager.getInstance().saveDocument(document);
            ApplyPatchStatus cancelStatus = cancelStatusReference.get();
            if (cancelStatus != null) {
                future.complete(cancelStatus);
            }
            else {
                future.complete(mergeResult != MergeResult.CANCEL ? ApplyPatchStatus.SUCCESS : ApplyPatchStatus.FAILURE);
            }
        };

        try {
            MergeRequest request;
            if (baseContent != null) {
                if (reverse) {
                    String leftTitle = leftPanelTitle != null ? leftPanelTitle : VcsLocalize.patchApplyConflictPatchedVersion().get();
                    String rightTitle = rightPanelTitle != null ? rightPanelTitle : VcsLocalize.patchApplyConflictLocalVersion().get();

                    List<String> contents = ContainerUtil.list(patchedContent, baseContent, localContent);
                    List<String> titles = ContainerUtil.list(leftTitle, null, rightTitle);

                    request = PatchDiffRequestFactory
                        .createMergeRequest(project, document, file, contents, null, titles, callback);
                }
                else {
                    request = PatchDiffRequestFactory
                        .createMergeRequest(project, document, file, baseContent, localContent, patchedContent, callback);
                }
            }
            else {
                TextFilePatch textPatch = (TextFilePatch) patch.getPatch();
                GenericPatchApplier applier = new GenericPatchApplier(localContent, textPatch.getHunks());
                applier.execute();

                AppliedTextPatch appliedTextPatch = AppliedTextPatch.create(applier.getAppliedInfo());
                request = PatchDiffRequestFactory.createBadMergeRequest(
                    project,
                    document,
                    file,
                    localContent,
                    appliedTextPatch,
                    callback
                );
            }
            request.putUserData(
                DiffUserDataKeysEx.MERGE_ACTION_CAPTIONS,
                result12 -> result12.equals(MergeResult.CANCEL) ? "Abort..." : null
            );
            request.putUserData(
                DiffUserDataKeysEx.MERGE_CANCEL_HANDLER,
                viewer -> MessageBoxBuilder.<@Nullable ApplyPatchStatus>create()
                    .asQuestion()
                    .title(LocalizeValue.localizeTODO("Close Merge"))
                    .text(LocalizeValue.localizeTODO("Would you like to (A)bort&Rollback applying patch action or (S)kip this file?"))
                    .button(MessageButtonRole.YES, LocalizeValue.localizeTODO("_Abort"), ApplyPatchStatus.ABORT)
                    .asDefaultButton()
                    .button(MessageButtonRole.NO, LocalizeValue.localizeTODO("_Skip"), ApplyPatchStatus.SKIP)
                    .button(MessageButtonRole.CANCEL, CommonLocalize.buttonCancel(), (ApplyPatchStatus) null)
                    .asExitButton()
                    .showAsync(viewer.getComponent())
                    .thenApply(choice -> {
                        if (choice == null) {
                            return Boolean.FALSE;
                        }
                        cancelStatusReference.set(choice);
                        return Boolean.TRUE;
                    })
            );
            DiffManager.getInstance().showMerge(project, request);
        }
        catch (InvalidDiffRequestException e) {
            LOG.warn(e);
            future.complete(ApplyPatchStatus.FAILURE);
        }
        return future;
    }

    
    @RequiredUIAccess
    private static ApplyFilePatch.Result tryApplyPatch(
        @Nullable Project project,
        ApplyFilePatchBase patch,
        @Nullable ApplyPatchContext context,
        VirtualFile file,
        @Nullable CommitContext commitContext
    ) {
        FilePatch patchBase = patch.getPatch();
        return Application.get().runWriteAction(() -> {
            try {
                return patch.apply(
                    file,
                    context,
                    project,
                    VcsUtil.getFilePath(file),
                    () -> {
                        BaseRevisionTextPatchEP baseRevisionTextPatchEP =
                            PatchEP.EP_NAME.findExtensionOrFail(project, BaseRevisionTextPatchEP.class);
                        String path = ObjectUtil.chooseNotNull(patchBase.getBeforeName(), patchBase.getAfterName());
                        return baseRevisionTextPatchEP.provideContent(path, commitContext);
                    },
                    commitContext
                );
            }
            catch (IOException e) {
                LOG.error(e);
                return ApplyFilePatch.Result.createThrow(e);
            }
        });
    }

    private static @Nullable String toString(@Nullable CharSequence charSequence) {
        return charSequence != null ? StringUtil.convertLineSeparators(charSequence.toString()) : null;
    }
}
