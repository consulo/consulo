/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal.history;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.localHistory.LocalHistory;
import consulo.localHistory.LocalHistoryAction;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.MessageButtonRole;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.undoRedo.CommandProcessor;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.io.FileUtil;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.VcsDataKeys;
import consulo.versionControlSystem.VcsException;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.VcsDirtyScopeManager;
import consulo.versionControlSystem.history.VcsFileRevision;
import consulo.versionControlSystem.history.VcsHistorySession;
import consulo.versionControlSystem.history.VcsHistoryUtil;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.virtualFileSystem.ReadonlyStatusHandler;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatus;
import consulo.virtualFileSystem.status.FileStatusManager;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * Replaces the content of the file with the content of the selected revision.
 */
class GetVersionAction extends FileHistoryAction {
    private static final Logger LOG = Logger.getInstance(GetVersionAction.class);

    private static final int MAX_PATH_LENGTH = 40;

    private record LoadedContent(byte[] content, @Nullable LocalizeValue error) {
    }

    GetVersionAction() {
        super(
            VcsLocalize.actionNameGetFileContentFromRepository(),
            VcsLocalize.actionDescriptionGetFileContentFromRepository(),
            PlatformIconGroup.actionsDownload()
        );
    }

    @Override
    @RequiredReadAction
    protected boolean isEnabled(AnActionEvent e) {
        VcsFileRevision[] revisions = e.getData(VcsDataKeys.VCS_FILE_REVISIONS);
        FilePath filePath = e.getData(VcsDataKeys.FILE_PATH);
        VcsHistorySession session = e.getData(VcsDataKeys.HISTORY_SESSION);
        return revisions != null && revisions.length == 1
            && filePath != null && filePath.getVirtualFileParent() != null && !filePath.isDirectory()
            && session != null && session.isContentAvailable(revisions[0]);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        VcsFileRevision revision = e.getData(VcsDataKeys.VCS_FILE_REVISION);
        FilePath filePath = e.getData(VcsDataKeys.FILE_PATH);
        if (revision == null || filePath == null || ChangeListManager.getInstance(project).isFreezedWithNotification(null)) {
            return;
        }

        UIAccess uiAccess = UIAccess.current();
        confirmOverwrite(project, filePath.getVirtualFile()).thenAcceptAsync(
            confirmed -> {
                if (Boolean.TRUE.equals(confirmed)) {
                    load(project, uiAccess, filePath, revision);
                }
            },
            uiAccess
        );
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> confirmOverwrite(Project project, @Nullable VirtualFile file) {
        if (file == null || FileStatusManager.getInstance(project).getStatus(file) == FileStatus.NOT_CHANGED) {
            return CompletableFuture.completedFuture(true);
        }
        return MessageBoxBuilder.<Boolean>create()
            .asWarning()
            .title(VcsLocalize.actonNameGetRevision())
            .text(VcsLocalize.messageTextFileLocallyModified(
                StringUtil.shortenPathWithEllipsis(file.getPresentableUrl(), MAX_PATH_LENGTH)
            ))
            .button(MessageButtonRole.OK, VcsLocalize.buttonTextOverwriteModifiedFile(), true)
            .asDefaultButton()
            .button(MessageButtonRole.CANCEL, false)
            .asExitButton()
            .showAsync(project);
    }

    @RequiredUIAccess
    private static void load(Project project, UIAccess uiAccess, FilePath filePath, VcsFileRevision revision) {
        project.getApplication().getInstance(ProgressBuilderFactory.class)
            .newProgressBuilder(project, VcsLocalize.showDiffProgressTitle())
            .cancelable()
            .execute(uiAccess, () -> Coroutine.first(CodeExecution.<Object, LoadedContent>apply((input, continuation) -> load(revision))))
            .thenAcceptAsync(
                loaded -> {
                    if (loaded == null) {
                        return;
                    }
                    if (loaded.error() != null) {
                        showError(project, loaded.error());
                    }
                    else {
                        write(project, filePath, revision, loaded.content());
                    }
                },
                uiAccess
            );
    }

    private static LoadedContent load(VcsFileRevision revision) {
        try {
            return new LoadedContent(VcsHistoryUtil.loadRevisionContent(revision), null);
        }
        catch (IOException | VcsException e) {
            LOG.info(e);
            return new LoadedContent(new byte[0], VcsLocalize.messageTextCannotLoadRevision(e.getLocalizedMessage()));
        }
    }

    @RequiredUIAccess
    private static void write(Project project, FilePath filePath, VcsFileRevision revision, byte[] content) {
        VirtualFile file = filePath.getVirtualFile();
        if (file != null && !file.isWritable()
            && ReadonlyStatusHandler.getInstance(project).ensureFilesWritable(file).hasReadonlyFiles()) {
            return;
        }

        LocalizeValue name = VcsLocalize.actionNameForFileGetVersion(filePath.getPath(), revision.getRevisionNumber());
        LocalHistoryAction action = LocalHistory.getInstance().startAction(name.get());
        if (file == null) {
            createFile(project, filePath, content, action);
            return;
        }

        try {
            CommandProcessor.getInstance().newCommand()
                .project(project)
                .name(VcsLocalize.messageTitleGetVersion())
                .inWriteAction()
                .run(() -> {
                    try {
                        writeToFile(filePath, file, content);
                    }
                    catch (IOException e) {
                        showError(project, VcsLocalize.messageTextCannotSaveContent(e.getLocalizedMessage()));
                    }
                });
            VcsDirtyScopeManager.getInstance(project).fileDirty(file);
        }
        finally {
            action.finish();
        }
    }

    /**
     * The file is deleted now, so it is written past the file system of the ide, which then finds it.
     */
    private static void createFile(Project project, FilePath filePath, byte[] content, LocalHistoryAction action) {
        UIAccess uiAccess = project.getUIAccess();
        project.getApplication().executeOnPooledThread(() -> {
            try {
                FileUtil.writeToFile(filePath.getIOFile(), content);
            }
            catch (IOException e) {
                action.finish();
                uiAccess.give(() -> showError(project, VcsLocalize.messageTextCannotSaveContent(e.getLocalizedMessage())));
                return;
            }

            VirtualFile parent = filePath.getVirtualFileParent();
            if (parent == null) {
                action.finish();
            }
            else {
                parent.refresh(true, true, action::finish);
            }
        });
    }

    @RequiredUIAccess
    private static void writeToFile(FilePath filePath, VirtualFile file, byte[] content) throws IOException {
        Document document = file.getFileType().isBinary() ? null : FileDocumentManager.getInstance().getDocument(file);
        if (document == null) {
            file.setBinaryContent(content);
        }
        else {
            String text = StringUtil.convertLineSeparators(new String(content, filePath.getCharset()));
            document.replaceString(0, document.getTextLength(), text);
        }
    }

    @RequiredUIAccess
    private static void showError(Project project, LocalizeValue text) {
        MessageBoxes.okError(text).title(VcsLocalize.messageTitleGetRevisionContent()).showAsync(project);
    }
}
