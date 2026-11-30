// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.impl.internal.psi;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.application.ApplicationManager;
import consulo.application.ReadAction;
import consulo.application.concurrent.coroutine.ReadWriteLock;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.internal.StandardProgressIndicatorBase;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.component.ProcessCanceledException;
import consulo.component.util.PluginExceptionUtil;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.internal.DocumentEx;
import consulo.document.util.ProperTextRange;
import consulo.document.util.TextRange;
import consulo.language.ast.ASTNode;
import consulo.language.ast.FileASTNode;
import consulo.language.file.FileViewProvider;
import consulo.language.impl.DebugUtil;
import consulo.language.impl.ast.FileElement;
import consulo.language.impl.file.AbstractFileViewProvider;
import consulo.language.impl.internal.psi.diff.BlockSupport;
import consulo.language.impl.internal.psi.diff.BlockSupportImpl;
import consulo.language.impl.internal.psi.diff.DiffLog;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.SmartList;
import consulo.util.concurrent.coroutine.Continuation;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.BooleanSupplier;

@ServiceImpl(profiles = ComponentProfiles.PRODUCTION)
@Singleton
public final class DocumentCommitThread implements Disposable, DocumentCommitProcessor {
    private static final Logger LOG = Logger.getInstance(DocumentCommitThread.class);
    private static final String SYNC_COMMIT_REASON = "Sync commit";

    private static final boolean BACKGROUND_COMMIT = Boolean.parseBoolean(System.getProperty("consulo.document.commit.background", "true"));

    private final ExecutorService executor;
    private final Map<Document, Continuation<?>> myBackgroundCommits = new ConcurrentHashMap<>();
    private volatile boolean isDisposed;

    @Inject
    DocumentCommitThread(ApplicationConcurrency applicationConcurrency) {
        executor = applicationConcurrency.createBoundedApplicationPoolExecutor("Document Committing Pool", 1, this);
    }

    @Override
    public void dispose() {
        isDisposed = true;
    }

    @Override
    @RequiredUIAccess
    public void commitAsynchronously(Project project, Document document, Object reason, ModalityState modality) {
        assert !isDisposed : "already disposed";
        if (!project.isInitialized()) {
            return;
        }

        PsiDocumentManagerBase documentManager = (PsiDocumentManagerBase) PsiDocumentManager.getInstance(project);
        documentManager.assertFinishCommitThread(document);

        PsiFile psiFile = documentManager.getCachedPsiFile(document);
        if (psiFile == null || psiFile instanceof PsiCompiledElement) {
            return;
        }

        CommitTask task =
            new CommitTask(project, document, reason, modality, documentManager.getLastCommittedText(document));
        if (BACKGROUND_COMMIT && modality == ModalityState.nonModal()) {
            commitInBackgroundWriteAction(project, documentManager, document, task);
            return;
        }
        ReadAction
            .nonBlocking(() -> commitUnderProgress(task, false))
            .expireWhen(() -> project.isDisposed() || isDisposed || !documentManager.isInUncommittedSet(document) || !task.isStillValid())
            .coalesceBy(task)
            .finishOnUiThread(application -> modality, Runnable::run)
            .submit(executor);
    }

    /**
     * The document is reparsed in a read action which gives way to a pending write action, and the commit finishes in a
     * background write action. The reparse runs again when a write action ran before the commit could finish. Only the latest
     * request to commit a document is kept.
     */
    private void commitInBackgroundWriteAction(Project project, PsiDocumentManagerBase documentManager, Document document, CommitTask task) {
        BooleanSupplier expired =
            () -> project.isDisposed() || isDisposed || !documentManager.isInUncommittedSet(document) || !task.isStillValid();

        Continuation<?> continuation = Coroutine.first(ReadWriteLock.<Object, @Nullable Runnable, Object>nonBlocking(
                (input, c) -> {
                    if (expired.getAsBoolean()) {
                        c.finishEarly(null);
                        return null;
                    }
                    Runnable finish = commitUnderProgress(task, false);
                    if (expired.getAsBoolean()) {
                        c.finishEarly(null);
                        return null;
                    }
                    return finish;
                },
                (finish, c) -> {
                    // a document without events - a copy - is committed inside a read action, with no write action this commit
                    // would notice: the reparse made before it must not be applied over it
                    if (finish != null && !expired.getAsBoolean()) {
                        finish.run();
                    }
                    return null;
                }
            ).aheadOfInput())
            .runAsync(CoroutineScope.of(project.coroutineContext()), null);

        Continuation<?> previous = myBackgroundCommits.put(document, continuation);
        if (previous != null) {
            previous.cancel();
        }
        continuation.toFuture().whenComplete((result, error) -> {
            myBackgroundCommits.remove(document, continuation);
            if (error != null && !(error instanceof CancellationException) && !(error.getCause() instanceof CancellationException)
                && !(error instanceof ProcessCanceledException)) {
                LOG.error(error);
            }
        });
    }

    @SuppressWarnings("unused")
    private void log(Project project, String msg, @Nullable CommitTask task, Object... args) {
        //System.out.println(msg + "; task: "+task + "; args: "+StringUtil.first(java.util.Arrays.toString(args), 80, true));
    }

    @Override
    @RequiredReadAction
    public void commitSynchronously(Document document, Project project, PsiFile psiFile) {
        assert !isDisposed;

        if (!project.isInitialized() && !project.isDefault()) {
            String s = project + "; Disposed: " + project.isDisposed() + "; Open: " + project.isOpen();
            try {
                Disposer.dispose(project);
            }
            catch (Throwable ignored) {
                // do not fill log with endless exceptions
            }
            throw new RuntimeException(s);
        }

        CommitTask task = new CommitTask(project, document, SYNC_COMMIT_REASON, project.getApplication().getDefaultModalityState(),
            PsiDocumentManager.getInstance(project).getLastCommittedText(document)
        );

        commitUnderProgress(task, true).run();
    }

    // returns finish commit Runnable (to be invoked later in EDT) or null on failure

    @RequiredReadAction
    private Runnable commitUnderProgress(CommitTask task, boolean synchronously) {
        Document document = task.getDocument();
        Project project = task.project;
        PsiDocumentManagerBase documentManager = (PsiDocumentManagerBase) PsiDocumentManager.getInstance(project);
        List<BooleanSupplier> finishProcessors = new SmartList<>();
        List<BooleanSupplier> reparseInjectedProcessors = new SmartList<>();

        FileViewProvider viewProvider = documentManager.getCachedViewProvider(document);
        if (viewProvider == null) {
            finishProcessors.add(handleCommitWithoutPsi(documentManager, task));
        }
        else {
            for (PsiFile file : viewProvider.getAllFiles()) {
                FileASTNode oldFileNode = file.getNode();
                ProperTextRange changedPsiRange = ChangedPsiRangeUtil
                    .getChangedPsiRange(file, task.document, task.myLastCommittedText, document.getImmutableCharSequence());
                if (changedPsiRange != null) {
                    BooleanSupplier finishProcessor = doCommit(task, file, oldFileNode, changedPsiRange, reparseInjectedProcessors);
                    finishProcessors.add(finishProcessor);
                }
            }
        }

        return createFinishCommitRunnable(task, synchronously, finishProcessors, reparseInjectedProcessors);
    }


    private Runnable createFinishCommitRunnable(
        CommitTask task,
        boolean synchronously,
        List<? extends BooleanSupplier> finishProcessors,
        List<? extends BooleanSupplier> reparseInjectedProcessors
    ) {
        return () -> {
            Document document = task.getDocument();
            Project project = task.project;
            if (project.isDisposed()) {
                return;
            }
            PsiDocumentManagerBase documentManager = (PsiDocumentManagerBase) PsiDocumentManager.getInstance(project);
            documentManager.assertFinishCommitThread(document);
            boolean success = documentManager.finishCommit(
                document,
                finishProcessors,
                reparseInjectedProcessors,
                synchronously,
                task.reason
            );
            if (synchronously) {
                assert success;
            }
            if (synchronously || success) {
                assert !documentManager.isInUncommittedSet(document);
            }
            if (success) {
                log(project, "Commit finished", task);
            }
            else {
                // add document back to the queue
                commitAsynchronously(project, document, "Re-added back", task.myCreationModality);
            }
        };
    }

    private BooleanSupplier handleCommitWithoutPsi(PsiDocumentManagerBase documentManager, CommitTask task) {
        return () -> {
            log(task.project, "Finishing without PSI", task);
            Document document = task.getDocument();
            if (!task.isStillValid() || documentManager.getCachedViewProvider(document) != null) {
                return false;
            }

            documentManager.handleCommitWithoutPsi(document);
            return true;
        };
    }

    @Override
    public String toString() {
        return "Document commit thread; application: " + ApplicationManager.getApplication() + "; isDisposed: " + isDisposed;
    }

    private static class CommitTask {
        private final Document document;

        final Project project;
        private final int modificationSequence;
        // store initial document modification sequence here to check if it changed later before commit in EDT

        final Object reason;

        final ModalityState myCreationModality;
        private final CharSequence myLastCommittedText;

        CommitTask(
            Project project,
            Document document,
            Object reason,
            ModalityState modality,
            CharSequence lastCommittedText
        ) {
            this.document = document;
            this.project = project;
            this.reason = reason;
            myCreationModality = modality;
            myLastCommittedText = lastCommittedText;
            modificationSequence = ((DocumentEx) document).getModificationSequence();
        }

        @Override
        public String toString() {
            Document document = getDocument();
            String reasonInfo = " task reason: " + StringUtil.first(String.valueOf(reason), 180, true) +
                (isStillValid() ? "" : "; changed: old seq=" + modificationSequence + ", new seq=" + ((DocumentEx) document).getModificationSequence());
            String contextInfo = " modality: " + myCreationModality;
            return System.identityHashCode(this) + "; " + contextInfo + reasonInfo;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return this == o
                || o instanceof CommitTask that && Objects.equals(getDocument(), that.getDocument()) && project.equals(that.project);
        }

        @Override
        public int hashCode() {
            return 31 * getDocument().hashCode() + project.hashCode();
        }

        boolean isStillValid() {
            Document document = getDocument();
            return ((DocumentEx) document).getModificationSequence() == modificationSequence;
        }

        Document getDocument() {
            return document;
        }
    }

    // returns runnable to execute under write action in AWT to finish the commit, updates "outChangedRange"

    private static BooleanSupplier doCommit(
        CommitTask task,
        PsiFile file,
        FileASTNode oldFileNode,
        ProperTextRange changedPsiRange,
        List<? super BooleanSupplier> outReparseInjectedProcessors
    ) {
        Document document = task.getDocument();
        CharSequence newDocumentText = document.getImmutableCharSequence();

        Boolean data = document.getUserData(BlockSupport.DO_NOT_REPARSE_INCREMENTALLY);
        if (data != null) {
            document.putUserData(BlockSupport.DO_NOT_REPARSE_INCREMENTALLY, null);
            file.putUserData(BlockSupport.DO_NOT_REPARSE_INCREMENTALLY, data);
        }

        PsiDocumentManagerBase documentManager = (PsiDocumentManagerBase) PsiDocumentManager.getInstance(task.project);

        DiffLog diffLog;
        ProgressIndicator indicator = ProgressIndicatorProvider.getGlobalProgressIndicator();
        if (indicator == null) {
            indicator = new EmptyProgressIndicator();
        }
        try (
            BlockSupportImpl.ReparseResult result =
                BlockSupportImpl.reparse(file, oldFileNode, changedPsiRange, newDocumentText, indicator, task.myLastCommittedText)) {
            diffLog = result.log;

            List<BooleanSupplier> injectedRunnables =
                documentManager.reparseChangedInjectedFragments(document, file, changedPsiRange, indicator, result.oldRoot, result.newRoot);
            outReparseInjectedProcessors.addAll(injectedRunnables);
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (Throwable e) {
            LOG.error(e);
            return () -> {
                documentManager.forceReload(file.getViewProvider().getVirtualFile(), file.getViewProvider());
                return true;
            };
        }

        return () -> {
            FileViewProvider viewProvider = file.getViewProvider();
            if (!task.isStillValid() || documentManager.getCachedViewProvider(document) != viewProvider) {
                return false; // optimistic locking failed
            }

            if (!ApplicationManager.getApplication().isWriteAccessAllowed() && documentManager.isEventSystemEnabled(document)) {
                VirtualFile vFile = viewProvider.getVirtualFile();
                LOG.error("Write action expected" +
                    "; document=" + document +
                    "; file=" + file + " of " + file.getClass() +
                    "; file.valid=" + file.isValid() +
                    "; file.eventSystemEnabled=" + viewProvider.isEventSystemEnabled() +
                    "; viewProvider=" + viewProvider + " of " + viewProvider.getClass() +
                    "; language=" + file.getLanguage() +
                    "; vFile=" + vFile + " of " + vFile.getClass() +
                    "; free-threaded=" + AbstractFileViewProvider.isFreeThreaded(viewProvider));
            }

            diffLog.doActualPsiChange(file);

            assertAfterCommit(document, file, (FileElement) oldFileNode);

            return true;
        };
    }

    @RequiredReadAction
    private static void assertAfterCommit(Document document, PsiFile file, ASTNode oldFileNode) {
        if (oldFileNode.getTextLength() != document.getTextLength()) {
            String documentText = document.getText();
            String fileText = file.getText();
            boolean sameText = Comparing.equal(fileText, documentText);
            String errorMessage = "commitDocument() left PSI inconsistent: " + DebugUtil.diagnosePsiDocumentInconsistency(file, document) +
                "; node.length=" + oldFileNode.getTextLength() +
                "; doc.text" + (sameText ? "==" : "!=") + "file.text" +
                "; file name:" + file.getName() +
                "; type:" + file.getFileType() +
                "; lang:" + file.getLanguage();
            PluginExceptionUtil.logPluginError(LOG, errorMessage, null, file.getLanguage().getClass());

            file.putUserData(BlockSupport.DO_NOT_REPARSE_INCREMENTALLY, Boolean.TRUE);
            try {
                BlockSupport blockSupport = BlockSupport.getInstance(file.getProject());
                DiffLog diffLog = blockSupport.reparseRange(
                    file,
                    file.getNode(),
                    new TextRange(0, documentText.length()),
                    documentText,
                    new StandardProgressIndicatorBase(),
                    oldFileNode.getText()
                );
                diffLog.doActualPsiChange(file);

                if (oldFileNode.getTextLength() != document.getTextLength()) {
                    PluginExceptionUtil.logPluginError(LOG, "PSI is broken beyond repair in: " + file, null, file.getLanguage().getClass());
                }
            }
            finally {
                file.putUserData(BlockSupport.DO_NOT_REPARSE_INCREMENTALLY, null);
            }
        }
    }
}
