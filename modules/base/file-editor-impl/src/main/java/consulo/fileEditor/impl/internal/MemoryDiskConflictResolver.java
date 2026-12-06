// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.fileEditor.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.progress.DumbProgressIndicator;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.registry.Registry;
import consulo.diff.DiffContentFactory;
import consulo.diff.DiffDialogHints;
import consulo.diff.DiffManager;
import consulo.diff.DiffUserDataKeys;
import consulo.diff.comparison.MergeResolveUtil;
import consulo.diff.content.DocumentContent;
import consulo.diff.request.DiffRequest;
import consulo.diff.request.SimpleDiffRequest;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.FileDocumentManager.ConflictResolution;
import consulo.fileEditor.impl.internal.MergeAttempt.AutomergeResult;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.localize.UILocalize;
import consulo.util.collection.ContainerUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.internal.LoadTextUtil;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * @author peter
 */
class MemoryDiskConflictResolver {
    private static final Logger LOG = Logger.getInstance(MemoryDiskConflictResolver.class);

    /**
     * The id of the question about a conflict, by which it can be answered without a user.
     */
    static final String CONFLICT_DIALOG_ID = "file.cache.conflict";

    /**
     * The default comes with the call, because the common text is collected as early as the first document load,
     * and the registry is not ready then.
     */
    static boolean isMergeEnabled() {
        return Registry.is("ide.merge.external.changes", true);
    }

    private final List<ConflictResolutionOverride> myConflictResolutionOverrides = new CopyOnWriteArrayList<>();

    /**
     * The files to ask about, each with the project it was guessed to belong to - the question is shown in the ui of that
     * project. A file stays here until it is answered; {@link #isInConflictQueue} reads from the thread that saves a document.
     * The insertion order is the dialog order.
     */
    private final Map<VirtualFile, @Nullable Project> myConflictQueue = Collections.synchronizedMap(new LinkedHashMap<>());

    /**
     * The UI thread alone touches this.
     */
    private @Nullable Throwable myConflictAppearedInUnitTest;

    boolean isInConflictQueue(VirtualFile file) {
        return myConflictQueue.containsKey(file);
    }

    void overrideConflictResolution(ConflictResolution resolution, Disposable parentDisposable) {
        ConflictResolutionOverride override = new ConflictResolutionOverride(resolution);
        myConflictResolutionOverrides.add(override);
        Disposer.register(parentDisposable, () -> myConflictResolutionOverrides.remove(override));
    }

    /**
     * How a conflict has to be resolved right now, honouring the precedence documented on
     * {@link FileDocumentManager#overrideConflictResolution}.
     */
    ConflictResolution getConflictResolution() {
        ConflictResolutionOverride override = ContainerUtil.getLastItem(myConflictResolutionOverrides);
        ConflictResolution resolution = override == null ? ConflictResolution.ASK : override.myResolution;
        if (resolution != ConflictResolution.MERGE) {
            return resolution;
        }
        if (!isMergeEnabled()) {
            return ConflictResolution.KEEP_MEMORY_CHANGES;
        }
        // MERGE is the only resolution that changes a document without asking, so anyone who opted out of that wins over it
        for (ConflictResolutionOverride other : myConflictResolutionOverrides) {
            if (other.myResolution == ConflictResolution.KEEP_MEMORY_CHANGES) {
                return ConflictResolution.KEEP_MEMORY_CHANGES;
            }
        }
        return ConflictResolution.MERGE;
    }

    /**
     * @return null when no client asked for a merge, or when the change makes no conflict
     */
    @RequiredReadAction
    @Nullable MergeAttempt tryMerge(VFileContentChangeEvent event, @Nullable PrefetchedContent prefetched) {
        if (getConflictResolution() != ConflictResolution.MERGE) {
            return null;
        }
        VirtualFile file = event.getFile();
        Document document = findConflictingDocument(event);
        if (document == null) {
            return null;
        }
        if (prefetched == null) {
            return new MergeAttempt.Failed(event.isFromRefresh() ? AutomergeResult.NOT_PREFETCHED : AutomergeResult.NOT_FROM_REFRESH);
        }
        CharSequence baseText = FileDocumentCommonText.getLastKnownCommonText(document);
        if (baseText == null) {
            // resolving the conflict without common base is too fragile
            return new MergeAttempt.Failed(AutomergeResult.NO_COMMON_TEXT);
        }
        CharSequence diskText = prefetched.decodeText(file);
        CharSequence memoryText = document.getImmutableCharSequence();
        ProgressIndicator indicator = ProgressManager.getInstance().getProgressIndicator();
        CharSequence mergedText =
            MergeResolveUtil.tryResolve(diskText, baseText, memoryText, indicator != null ? indicator : DumbProgressIndicator.INSTANCE);
        if (mergedText == null) {
            // the conflict is too complex
            return new MergeAttempt.Failed(AutomergeResult.CONFLICTING_CHANGES);
        }
        return new ResolvedConflict(mergedText, document.getModificationStamp());
    }

    /**
     * This phase cannot tell whether the merge will apply, so it queues every conflict.
     * A merge that applies calls {@link #cancelConflictDialog}.
     */
    void scheduleConflictDialog(VFileContentChangeEvent event) {
        if (getConflictResolution() == ConflictResolution.KEEP_MEMORY_CHANGES) {
            // do nothing, ignoring disk content
            return;
        }
        VirtualFile file = event.getFile();
        if (!file.isValid() || isInConflictQueue(file)) {
            return;
        }
        Document document = findConflictingDocument(event);
        if (document == null) {
            return;
        }
        queueConflictDialog(file, document, event);
    }

    void cancelConflictDialog(VirtualFile file) {
        myConflictQueue.remove(file);
    }

    private void queueConflictDialog(VirtualFile file, Document document, VFileContentChangeEvent event) {
        LOG.info("conflict queued for " + file.getName() + "; a merge can still resolve it before the dialog runs");
        LOG.info("  documentStamp:" + document.getModificationStamp());
        LOG.info("  oldFileStamp:" + event.getOldModificationStamp());
        Application application = Application.get();
        if (application.isUnitTestMode()) {
            LOG.info("  fileStamp:" + event.getModificationStamp());
            LOG.info("  document content:" + document.getText());
            // the trace of the last queued conflict, because an earlier one can still leave the queue through a merge
            myConflictAppearedInUnitTest = new Throwable();
        }
        boolean first;
        synchronized (myConflictQueue) {
            first = myConflictQueue.isEmpty();
            myConflictQueue.put(file, ProjectLocator.getInstance().guessProjectForFile(file));
        }
        if (first) {
            showNextConflictDialog();
        }
    }

    /**
     * Asks about the queued conflicts one at a time, each in the ui of its project. A file leaves the queue only once it
     * is answered, so its document is not saved over the change on disk while the question is open; a conflict queued
     * meanwhile is asked next.
     */
    private void showNextConflictDialog() {
        Map.Entry<VirtualFile, @Nullable Project> next;
        synchronized (myConflictQueue) {
            next = ContainerUtil.getFirstItem(myConflictQueue.entrySet());
        }
        if (next == null) {
            return;
        }

        VirtualFile file = next.getKey();
        Project project = next.getValue();
        UIAccess uiAccess = findUIAccess(project);
        if (uiAccess == null) {
            // there is nobody to ask - the document keeps its unsaved changes, as if they were chosen
            LOG.warn("No ui to ask about the conflict of " + file.getPath() + "; the memory changes are kept");
            myConflictQueue.remove(file);
            showNextConflictDialog();
            return;
        }
        uiAccess.give(() -> askAbout(file, project, uiAccess));
    }

    @RequiredUIAccess
    private void askAbout(VirtualFile file, @Nullable Project project, UIAccess uiAccess) {
        if (!myConflictQueue.containsKey(file)) {
            // a merge applied before the question could be shown
            showNextConflictDialog();
            return;
        }
        Document document = FileDocumentManager.getInstance().getCachedDocument(file);
        if (document == null || file.getModificationStamp() == document.getModificationStamp()) {
            myConflictQueue.remove(file);
            myConflictAppearedInUnitTest = null;
            showNextConflictDialog();
            return;
        }

        LOG.info("reload " + file.getName() + " from disk?");
        askReloadFromDisk(file, document, project).whenCompleteAsync((answer, error) -> {
            if (error != null) {
                LOG.error(error);
            }
            if (answer == DialogAnswer.SHOW_DIFFERENCE && error == null) {
                // the question comes back once the difference was looked at
                showDifference(project, file, document).whenCompleteAsync((closed, diffError) -> askAbout(file, project, uiAccess), uiAccess);
                return;
            }
            // a merge which applied meanwhile took the file out of the queue - there is nothing left to answer
            if (myConflictQueue.remove(file, project) && answer == DialogAnswer.LOAD_FS_CHANGES) {
                FileDocumentManager.getInstance().reloadFromDisk(document);
            }
            myConflictAppearedInUnitTest = null;
            showNextConflictDialog();
        }, uiAccess);
    }

    /**
     * @return the ui of the project, or for a file of no project the first ui shown at the moment
     */
    private static @Nullable UIAccess findUIAccess(@Nullable Project project) {
        if (project != null && !project.isDisposed()) {
            UIAccess uiAccess = project.getUIAccess();
            if (uiAccess.isValid()) {
                return uiAccess;
            }
        }
        List<UIAccess> all = UIAccess.listAll();
        return all.isEmpty() ? null : all.getFirst();
    }

    private static @Nullable Document findConflictingDocument(VFileContentChangeEvent event) {
        // a save writes the file while its document is still unsaved, so the stamps differ as in a conflict
        if (event.isFromSave()) {
            return null;
        }
        VirtualFile file = event.getFile();
        Document document = FileDocumentManager.getInstance().getCachedDocument(file);
        if (document == null || !FileDocumentManager.getInstance().isDocumentUnsaved(document)) {
            return null;
        }
        long documentStamp = document.getModificationStamp();
        long oldFileStamp = event.getOldModificationStamp();
        if (documentStamp != oldFileStamp) {
            return document;
        }
        return null;
    }

    /**
     * What the user chose in the question about a conflict.
     */
    enum DialogAnswer {
        LOAD_FS_CHANGES,
        KEEP_MEMORY_CHANGES,
        SHOW_DIFFERENCE
    }

    @RequiredUIAccess
    CompletableFuture<DialogAnswer> askReloadFromDisk(VirtualFile file, Document document, @Nullable Project project) {
        if (myConflictAppearedInUnitTest != null) {
            Throwable trace = myConflictAppearedInUnitTest;
            myConflictAppearedInUnitTest = null;
            throw new IllegalStateException(
                "Unexpected memory-disk conflict in tests for " + file.getPath() +
                    ", please use FileDocumentManager#reloadFromDisk or avoid VFS refresh",
                trace
            );
        }

        return MessageBoxBuilder.<DialogAnswer>create()
            .id(CONFLICT_DIALOG_ID)
            .title(UILocalize.fileCacheConflictDialogTitle())
            .text(UILocalize.fileCacheConflictMessageText(file.getPresentableUrl()))
            .asQuestion()
            .button(MessageButtonRole.YES, UILocalize.fileCacheConflictLoadFsChangesButton(), DialogAnswer.LOAD_FS_CHANGES)
            .asDefaultButton()
            .button(MessageButtonRole.NO, UILocalize.fileCacheConflictKeepMemoryChangesButton(), DialogAnswer.KEEP_MEMORY_CHANGES)
            .asExitButton()
            // no role means "look and ask again"; retry is the nearest - the question comes back after the difference
            .button(MessageButtonRole.RETRY, UILocalize.fileCacheConflictShowDifferenceButton(), DialogAnswer.SHOW_DIFFERENCE)
            .showAsync(project);
    }

    @RequiredUIAccess
    private static CompletableFuture<?> showDifference(@Nullable Project project, VirtualFile file, Document document) {
        String fsContent = LoadTextUtil.loadText(file).toString();
        DocumentContent content1 = DiffContentFactory.getInstance().create(project, fsContent, file.getFileType());
        DocumentContent content2 = DiffContentFactory.getInstance().create(project, document, file);
        LocalizeValue title = UILocalize.fileCacheConflictForFileDialogTitle(file.getPresentableUrl());
        LocalizeValue title1 = UILocalize.fileCacheConflictDiffContentFileSystemContent();
        LocalizeValue title2 = UILocalize.fileCacheConflictDiffContentMemoryContent();

        DiffRequest request = new SimpleDiffRequest(title.get(), content1, content2, title1.get(), title2.get());
        request.putUserData(DiffUserDataKeys.GO_TO_SOURCE_DISABLE, true);
        return DiffManager.getInstance().showDiffAsync(project, request, DiffDialogHints.MODAL);
    }

    /**
     * Deliberately not a record: the list unregisters by {@code equals}, so value equality would let one client's disposal
     * drop another client's entry whenever the two asked for the same resolution.
     */
    private static final class ConflictResolutionOverride {
        private final ConflictResolution myResolution;

        private ConflictResolutionOverride(ConflictResolution resolution) {
            myResolution = resolution;
        }
    }
}
