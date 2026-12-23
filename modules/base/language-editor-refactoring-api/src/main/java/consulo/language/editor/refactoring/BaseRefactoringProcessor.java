// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.refactoring;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.internal.ApplicationEx;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.Editor;
import consulo.component.ProcessCanceledException;
import consulo.content.scope.SearchScope;
import consulo.dataContext.DataManager;
import consulo.language.Language;
import consulo.language.editor.refactoring.event.RefactoringEventData;
import consulo.language.editor.refactoring.event.RefactoringEventListener;
import consulo.language.editor.refactoring.event.RefactoringListenerManager;
import consulo.language.editor.refactoring.internal.RefactoringListenerManagerEx;
import consulo.language.editor.refactoring.internal.RefactoringPreview;
import consulo.language.editor.refactoring.internal.RefactoringPreviewHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.localHistory.LocalHistory;
import consulo.localHistory.LocalHistoryAction;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.ModuleManager;
import consulo.module.UnloadedModuleDescription;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.*;
import consulo.usage.*;
import consulo.usage.internal.UsageViewEx;
import consulo.usage.rule.PsiElementUsage;
import consulo.util.collection.MultiMap;
import consulo.util.collection.Sets;
import consulo.util.concurrent.coroutine.Continuation;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;
import consulo.util.lang.ControlFlowException;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.event.ActionEvent;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

public abstract class BaseRefactoringProcessor implements Runnable {
    private static final Logger LOG = Logger.getInstance(BaseRefactoringProcessor.class);

    protected final Project myProject;
    protected final SearchScope myRefactoringScope;

    private RefactoringTransaction myTransaction;
    private boolean myIsPreviewUsages;
    protected Runnable myPrepareSuccessfulSwingThreadCallback;
    private UsageView myUsageView = null;
    private @Nullable UIAccess myUIAccess;
    private final Queue<Runnable> myAfterRefactoring = new ConcurrentLinkedQueue<>();
    private volatile @Nullable Throwable myLoggedFailure;

    protected BaseRefactoringProcessor(Project project) {
        this(project, null);
    }

    protected BaseRefactoringProcessor(Project project, @Nullable Runnable prepareSuccessfulCallback) {
        this(project, GlobalSearchScope.projectScope(project), prepareSuccessfulCallback);
    }

    protected BaseRefactoringProcessor(
        Project project,
        SearchScope refactoringScope,
        @Nullable Runnable prepareSuccessfulCallback
    ) {
        myProject = project;
        myPrepareSuccessfulSwingThreadCallback = prepareSuccessfulCallback;
        myRefactoringScope = refactoringScope;
    }

    protected abstract UsageViewDescriptor createUsageViewDescriptor(UsageInfo[] usages);

    /**
     * Is called inside atomic action.
     */
    protected abstract UsageInfo[] findUsages();

    /**
     * is called when usage search is re-run.
     *
     * @param elements - refreshed elements that are returned by UsageViewDescriptor.getElements()
     */
    protected void refreshElements(PsiElement[] elements) {
    }

    /**
     * Collects what can go wrong, in the background read action right after {@link #findUsages()} and under the same
     * progress. Shows nothing: the user is asked afterwards, in {@link #preprocessUsagesAsync}. The read action can be
     * run again, so this changes nothing but {@code refUsages} and {@code conflicts}.
     *
     * @param refUsages the usages {@link #findUsages()} found - may be replaced, e.g. by a filtered array
     * @param conflicts where to put the conflicts, keyed by the element they are about
     */
    @RequiredReadAction
    protected void collectConflicts(SimpleReference<UsageInfo[]> refUsages, MultiMap<PsiElement, LocalizeValue> conflicts) {
    }

    /**
     * Asks the user, on the UI thread, before the refactoring is done: by default about the
     * {@link #collectConflicts collected conflicts}. A processor with more questions chains them - and reads PSI between
     * them with {@link #computeInReadAction}, never here. Calls {@link #prepareSuccessful()} once everything is answered.
     *
     * @param refUsages the usages to refactor - may be replaced
     * @param conflicts what {@link #collectConflicts} found
     * @return completes with whether the refactoring is to go on
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> preprocessUsagesAsync(
        SimpleReference<UsageInfo[]> refUsages,
        MultiMap<PsiElement, LocalizeValue> conflicts
    ) {
        return showConflictsAsync(conflicts, refUsages.get());
    }

    /**
     * Runs {@code computation} in a background read action under a progress, for a question which needs PSI read first,
     * and goes on with its result on the UI thread.
     *
     * @return completes on the UI thread with the result, or with {@code null} when the user cancelled or the computation
     * failed (the failure is logged)
     */
    @RequiredUIAccess
    protected final <T> CompletableFuture<@Nullable T> computeInReadAction(
        LocalizeValue progressTitle,
        @RequiredReadAction Supplier<T> computation
    ) {
        SimpleReference<T> result = new SimpleReference<>();
        return CommonRefactoringUtil.runWithProgress(myProject, progressTitle, () -> result.set(ReadAction.compute(computation::get)))
            .thenApply(completed -> Boolean.TRUE.equals(completed) ? result.get() : null);
    }

    /**
     * Goes on with {@code next} on the UI thread once {@code future} completes: at once when it is already done, so a
     * refactoring whose steps answer at once runs in one go.
     */
    @RequiredUIAccess
    protected final <T, R> CompletableFuture<R> continueOnUI(
        CompletableFuture<T> future,
        @RequiredUIAccess Function<? super T, ? extends CompletionStage<R>> next
    ) {
        if (future.isDone()) {
            return future.thenCompose(next);
        }
        return future.thenComposeAsync(next, getUIAccess());
    }

    /**
     * Runs {@code task} on the UI thread once the refactoring is done and its command is finished - for what does not
     * belong into the write: messages, opening editors, moving the caret, callbacks of the caller. Can be called from
     * {@link #performRefactoring} and {@link #performPsiSpoilingRefactoring()}.
     */
    protected final void runAfterRefactoring(@RequiredUIAccess Runnable task) {
        myAfterRefactoring.add(task);
    }

    /**
     * @return the UI the refactoring was started from, {@link #runAsync()} takes it
     */
    protected final UIAccess getUIAccess() {
        UIAccess uiAccess = myUIAccess;
        if (uiAccess == null) {
            throw new IllegalStateException("The refactoring is not started: " + this);
        }
        return uiAccess;
    }

    /**
     * Whether the usages are shown to the user before the refactoring is done. Called in a background read action, after
     * {@link #preprocessUsagesAsync}.
     */
    @RequiredReadAction
    protected boolean isPreviewUsages(UsageInfo[] usages) {
        return myIsPreviewUsages;
    }

    protected boolean isPreviewUsages() {
        return myIsPreviewUsages;
    }

    private Set<UnloadedModuleDescription> computeUnloadedModulesFromUseScope(UsageViewDescriptor descriptor) {
        if (ModuleManager.getInstance(myProject).getUnloadedModuleDescriptions().isEmpty()) {
            //optimization
            return Collections.emptySet();
        }

        Set<UnloadedModuleDescription> unloadedModulesInUseScope = new LinkedHashSet<>();
        for (PsiElement element : descriptor.getElements()) {
            SearchScope useScope = element.getUseScope();
            if (useScope instanceof GlobalSearchScope globalSearchScope) {
                unloadedModulesInUseScope.addAll(globalSearchScope.getUnloadedModulesBelongingToScope());
            }
        }
        return unloadedModulesInUseScope;
    }

    public void setPreviewUsages(boolean isPreviewUsages) {
        myIsPreviewUsages = isPreviewUsages;
    }

    public void setPrepareSuccessfulSwingThreadCallback(Runnable prepareSuccessfulSwingThreadCallback) {
        myPrepareSuccessfulSwingThreadCallback = prepareSuccessfulSwingThreadCallback;
    }

    protected RefactoringTransaction getTransaction() {
        return myTransaction;
    }

    /**
     * Is called in a command and inside atomic action.
     */
    protected abstract void performRefactoring(UsageInfo[] usages);

    protected abstract LocalizeValue getCommandName();

    /**
     * The refactoring after {@link #runAsync()} took the UI, as one coroutine: commits the documents, finds the usages and
     * {@link #collectConflicts collects the conflicts} in a background read action under a progress, asks the user, decides in
     * a background read action whether to show the preview, then shows it or refactors. Overridden for a step before the
     * search, such as a question.
     *
     * @return see {@link #runAsync()}
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> doRunAsync() {
        UsageSearch search = new UsageSearch();
        return launch(
            Coroutine
                .first(UIAction.<@Nullable Object, Boolean>await(ignored -> callHook(() -> findUsagesAsync(search))))
                .then(UIAction.<Boolean, Boolean>await((found, continuation) -> {
                    if (!found || !checkSearch(search)) {
                        return finish(continuation);
                    }
                    return callHook(() -> preprocessUsagesAsync(search.myUsages, search.myConflicts));
                }))
                .then(ReadLock.<Boolean, Boolean>apply((proceed, continuation) -> {
                    if (!proceed) {
                        finish(continuation);
                        return Boolean.FALSE;
                    }
                    return needsPreview(search.usages());
                }))
                .then(UIAction.<Boolean, Boolean>await((preview, continuation) -> {
                    UsageInfo[] usages = search.usages();
                    if (preview || !ensureElementsWritable(usages, createUsageViewDescriptor(usages))) {
                        return callHook(() -> {
                            previewRefactoring(usages);
                            return finish(continuation);
                        });
                    }
                    return CompletableFuture.completedFuture(Boolean.TRUE);
                }))
                // what is still read-only after the user was asked to make it writable is shown in the preview
                .then(ReadLock.<Boolean, Boolean>apply(writable -> UsageViewUtil.hasReadOnlyUsages(search.usages())))
                .then(UIAction.<Boolean, Boolean>await(readOnly -> callHook(() -> {
                    UsageInfo[] usages = search.usages();
                    if (readOnly) {
                        previewRefactoring(usages);
                        return CompletableFuture.completedFuture(Boolean.FALSE);
                    }
                    return execute(usages);
                })))
        );
    }

    /**
     * What the usage search of {@link #doRunAsync()} found, and how it ended.
     */
    private static final class UsageSearch {
        private final SimpleReference<UsageInfo[]> myUsages = new SimpleReference<>();
        private final MultiMap<PsiElement, LocalizeValue> myConflicts = new MultiMap<>();
        private @Nullable Language myUnknownReferenceLanguage;
        private boolean myCancelled;
        private boolean myFailed;

        private UsageInfo[] usages() {
            UsageInfo[] usages = myUsages.get();
            assert usages != null;
            return usages;
        }
    }

    @RequiredUIAccess
    private CompletableFuture<Boolean> findUsagesAsync(UsageSearch search) {
        if (!commitAllDocuments()) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        DumbService.getInstance(myProject).completeJustSubmittedTasks();

        return CommonRefactoringUtil.runWithProgress(myProject, RefactoringLocalize.progressText(), () -> {
            try {
                ReadAction.run(() -> {
                    // a search restarted by a write starts from scratch
                    search.myConflicts.clear();
                    search.myUsages.set(findUsages());
                    collectConflicts(search.myUsages, search.myConflicts);
                });
            }
            catch (UnknownReferenceTypeException e) {
                search.myUnknownReferenceLanguage = e.getElementLanguage();
            }
            catch (ProcessCanceledException e) {
                search.myCancelled = true;
            }
            catch (Throwable e) {
                search.myFailed = true;
                LOG.error(e);
            }
        });
    }

    @RequiredUIAccess
    private boolean commitAllDocuments() {
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(myProject);
        if (myProject.getApplication().isUnifiedApplication()) {
            documentManager.commitAllDocuments();
            return true;
        }
        return documentManager.commitAllDocumentsUnderProgress();
    }

    /**
     * @return whether the refactoring can go on with what the search found, tells the user why not
     */
    @RequiredUIAccess
    private boolean checkSearch(UsageSearch search) {
        Language unknownReferenceLanguage = search.myUnknownReferenceLanguage;
        if (unknownReferenceLanguage != null) {
            MessageBoxes.okError(RefactoringLocalize.unsupportedRefsFound(unknownReferenceLanguage.getDisplayName()))
                .title(RefactoringLocalize.errorTitle())
                .showAsync(myProject);
            return false;
        }
        if (DumbService.isDumb(myProject)) {
            DumbService.getInstance(myProject).showDumbModeNotification("Refactoring is not available until indices are ready");
            return false;
        }
        if (search.myCancelled) {
            MessageBoxes.okError(
                    LocalizeValue.localizeTODO("Index corruption detected. Please retry the refactoring - indexes will be rebuilt automatically")
                )
                .title(RefactoringLocalize.errorTitle())
                .showAsync(myProject);
            return false;
        }
        // do not proceed if find usages fails
        if (search.myFailed) {
            return false;
        }
        assert !search.myUsages.isNull() : "Null usages from processor " + this;
        return true;
    }

    @RequiredReadAction
    private boolean needsPreview(UsageInfo[] usages) {
        for (UsageInfo usage : usages) {
            LOG.assertTrue(usage != null, getClass());
        }
        return isPreviewUsages(usages) || !computeUnloadedModulesFromUseScope(createUsageViewDescriptor(usages)).isEmpty();
    }

    /**
     * Runs the coroutine of the refactoring on the UI it was started from. A failure of a step is logged by the coroutine,
     * {@link #runAsync()} does not log it again.
     *
     * @return completes on the UI thread - the coroutine itself ends on one of its own threads
     */
    private CompletableFuture<Boolean> launch(Coroutine<?, Boolean> coroutine) {
        UIAccess uiAccess = getUIAccess();
        CoroutineScope scope = CoroutineScope.of(myProject.coroutineContext());
        scope.putCopyableUserData(UIAccess.KEY, uiAccess);
        CompletableFuture<Boolean> future = coroutine.runAsync(scope, null).toFuture();
        return future.whenCompleteAsync((value, error) -> {
            if (error != null) {
                myLoggedFailure = unwrap(error);
            }
        }, uiAccess);
    }

    /**
     * Calls a hook of a subclass inside a {@link UIAction} step: what it throws fails the step instead of escaping into the
     * UI queue, where it would be logged a second time.
     */
    private static <T> CompletableFuture<T> callHook(Supplier<CompletableFuture<T>> hook) {
        try {
            return hook.get();
        }
        catch (Throwable e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static CompletableFuture<Boolean> finish(Continuation<?> continuation) {
        ((Continuation<Boolean>) continuation).finishEarly(Boolean.FALSE);
        return CompletableFuture.completedFuture(Boolean.FALSE);
    }

    protected static <T> @Nullable T joinRethrowing(CompletableFuture<T> future) {
        try {
            return future.join();
        }
        catch (CompletionException | CancellationException e) {
            Throwable cause = unwrap(e);
            if (cause instanceof CancellationException) {
                return null;
            }
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw e;
        }
    }

    private static Throwable unwrap(Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    @RequiredUIAccess
    protected void previewRefactoring(UsageInfo[] usages) {
        UsageViewDescriptor viewDescriptor = createUsageViewDescriptor(usages);
        RefactoringPreview preview = new RefactoringPreview() {
            @Override
            public Project getProject() {
                return myProject;
            }

            @Override
            public LocalizeValue getCommandName() {
                return BaseRefactoringProcessor.this.getCommandName();
            }

            @Override
            public UsageInfo[] getUsages() {
                return usages;
            }

            @Override
            @RequiredUIAccess
            public CompletableFuture<Boolean> refactor(UsageInfo[] infos) {
                if (!ensureElementsWritable(infos, viewDescriptor)) {
                    return CompletableFuture.completedFuture(Boolean.FALSE);
                }
                return execute(infos);
            }

            @Override
            @RequiredUIAccess
            public void showUsageView() {
                showUsageViewPreview(viewDescriptor, usages);
            }
        };
        Boolean shown = myProject.getApplication().getExtensionPoint(RefactoringPreviewHandler.class).computeSafeIfAny(handler -> {
            handler.preview(preview);
            return Boolean.TRUE;
        });
        if (shown == null) {
            preview.showUsageView();
        }
    }

    @RequiredUIAccess
    private void showUsageViewPreview(UsageViewDescriptor viewDescriptor, UsageInfo[] usages) {
        PsiElement[] elements = viewDescriptor.getElements();
        PsiElementUsageTarget[] targets = PsiElementUsageTargetFactory.getInstance().create(elements);
        Supplier<UsageSearcher> factory = () -> new UsageInfoSearcherAdapter() {
            @Override
            public void generate(Predicate<Usage> processor) {
                myProject.getApplication().runReadAction(() -> {
                    for (int i = 0; i < elements.length; i++) {
                        elements[i] = targets[i].getElement();
                    }
                    refreshElements(elements);
                });
                processUsages(processor, myProject);
            }

            @Override
            protected UsageInfo[] findUsages() {
                return BaseRefactoringProcessor.this.findUsages();
            }
        };

        showUsageView(viewDescriptor, factory, usages);
    }

    protected boolean skipNonCodeUsages() {
        return false;
    }

    @RequiredUIAccess
    private boolean ensureElementsWritable(UsageInfo[] usages, UsageViewDescriptor descriptor) {
        Set<PsiElement> elements = Sets.newIdentityHashSet(); // protect against poorly implemented equality
        for (UsageInfo usage : usages) {
            assert usage != null : "Found null element in usages array";
            if (skipNonCodeUsages() && usage.isNonCodeUsage()) {
                continue;
            }
            PsiElement element = usage.getElement();
            if (element != null) {
                elements.add(element);
            }
        }
        elements.addAll(getElementsToWrite(descriptor));
        return ensureFilesWritable(myProject, elements);
    }

    @RequiredUIAccess
    private static boolean ensureFilesWritable(Project project, Collection<? extends PsiElement> elements) {
        PsiElement[] psiElements = PsiUtilCore.toPsiElementArray(elements);
        return CommonRefactoringUtil.checkReadOnlyStatus(project, psiElements);
    }

    /**
     * Runs the refactoring command. Everything the user decides is decided by now, so while a background write action runs the
     * command waits for it in the input queue of the ui instead of blocking the ui thread. What the refactoring left for
     * {@link #runAfterRefactoring} runs after the command.
     *
     * @return completes on the UI thread once the command and what runs after it ran: {@code true} when the refactoring was
     * done, {@code false} when the project was closed meanwhile or the command failed (the failure is logged)
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> execute(UsageInfo[] usages) {
        if (myUIAccess == null) {
            // started without runAsync, e.g. from the refactoring API
            myUIAccess = UIAccess.current();
        }
        boolean globalUndoAction = isGlobalUndoAction();
        boolean[] done = new boolean[1];
        Runnable command = () -> {
            if (myProject.isDisposed()) {
                return;
            }
            CommandProcessor.getInstance().newCommand()
                .project(myProject)
                .name(getCommandName())
                .undoConfirmationPolicy(getUndoConfirmationPolicy())
                .inGlobalUndoActionIf(globalUndoAction)
                .run(() -> doRefactoring(new LinkedHashSet<>(Arrays.asList(usages))));
            done[0] = true;
        };
        ApplicationEx application = (ApplicationEx) myProject.getApplication();
        // runInput logs a failure of the command itself
        CompletableFuture<?> ran = application.isInsideInput() ? runInsideInput(command) : application.runInput(getUIAccess(), command);
        return launch(
            Coroutine
                .first(CompletableFutureStep.<@Nullable Object, @Nullable Throwable>await(ignored -> ran.handle((result, error) -> error)))
                .then(UIAction.<@Nullable Throwable, Boolean>apply(error -> {
                    runAfterRefactoringTasks();
                    return error == null && done[0];
                }))
        );
    }

    @RequiredUIAccess
    private static CompletableFuture<?> runInsideInput(Runnable command) {
        try {
            command.run();
            return CompletableFuture.completedFuture(null);
        }
        catch (Throwable e) {
            if (!ControlFlowException.isControlFlow(e)) {
                LOG.error(e);
            }
            return CompletableFuture.failedFuture(e);
        }
    }

    @RequiredUIAccess
    private void runAfterRefactoringTasks() {
        Runnable task;
        while ((task = myAfterRefactoring.poll()) != null) {
            if (myProject.isDisposed()) {
                myAfterRefactoring.clear();
                return;
            }
            try {
                task.run();
            }
            catch (ProcessCanceledException ignored) {
            }
            catch (Throwable e) {
                LOG.error(e);
            }
        }
    }

    protected boolean isGlobalUndoAction() {
        return !DataManager.getInstance().getDataContext().hasData(Editor.KEY);
    }

    protected UndoConfirmationPolicy getUndoConfirmationPolicy() {
        return UndoConfirmationPolicy.DEFAULT;
    }

    private static UsageViewPresentation createPresentation(UsageViewDescriptor descriptor, Usage[] usages) {
        UsageViewPresentation presentation = new UsageViewPresentation();
        presentation.setTabText(RefactoringLocalize.usageviewTabtext());
        presentation.setTargetsNodeText(descriptor.getProcessedElementsHeader());
        presentation.setShowReadOnlyStatusAsRed(true);
        presentation.setShowCancelButton(true);
        presentation.setUsagesString(RefactoringLocalize.usageviewUsagestext());
        int codeUsageCount = 0;
        int nonCodeUsageCount = 0;
        int dynamicUsagesCount = 0;
        Set<PsiFile> codeFiles = new HashSet<>();
        Set<PsiFile> nonCodeFiles = new HashSet<>();
        Set<PsiFile> dynamicUsagesCodeFiles = new HashSet<>();

        for (Usage usage : usages) {
            if (usage instanceof PsiElementUsage elementUsage) {
                PsiElement element = elementUsage.getElement();
                if (element == null) {
                    continue;
                }
                PsiFile containingFile = element.getContainingFile();
                if (elementUsage instanceof UsageInfo2UsageAdapter usageAdapter && usageAdapter.getUsageInfo().isDynamicUsage()) {
                    dynamicUsagesCount++;
                    dynamicUsagesCodeFiles.add(containingFile);
                }
                else if (elementUsage.isNonCodeUsage()) {
                    nonCodeUsageCount++;
                    nonCodeFiles.add(containingFile);
                }
                else {
                    codeUsageCount++;
                    codeFiles.add(containingFile);
                }
            }
        }
        codeFiles.remove(null);
        nonCodeFiles.remove(null);
        dynamicUsagesCodeFiles.remove(null);

        String codeReferencesText = descriptor.getCodeReferencesText(codeUsageCount, codeFiles.size());
        presentation.setCodeUsagesString(codeReferencesText);
        String commentReferencesText = descriptor.getCommentReferencesText(nonCodeUsageCount, nonCodeFiles.size());
        if (commentReferencesText != null) {
            presentation.setNonCodeUsagesString(commentReferencesText);
        }
        presentation.setDynamicUsagesString(
            "Dynamic " + StringUtil.decapitalize(descriptor.getCodeReferencesText(dynamicUsagesCount, dynamicUsagesCodeFiles.size()))
        );
        String generatedCodeString;
        if (codeReferencesText.contains("in code")) {
            generatedCodeString = StringUtil.replace(codeReferencesText, "in code", "in generated code");
        }
        else {
            generatedCodeString = codeReferencesText + " in generated code";
        }
        presentation.setUsagesInGeneratedCodeString(generatedCodeString);
        return presentation;
    }

    /**
     * Asks whether to go on despite the conflicts, if there are any.
     *
     * @return completes with whether the refactoring is to go on
     */
    @RequiredUIAccess
    public static CompletableFuture<Boolean> processConflictsAsync(Project project, MultiMap<PsiElement, LocalizeValue> conflicts) {
        if (conflicts.isEmpty()) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }

        return new ConflictsDialogDescriptor(project, conflicts).showAsync();
    }

    @RequiredUIAccess
    private void showUsageView(
        UsageViewDescriptor viewDescriptor,
        Supplier<UsageSearcher> factory,
        UsageInfo[] usageInfos
    ) {
        PsiElement[] initialElements = viewDescriptor.getElements();
        UsageTarget[] targets = PsiElementUsageTargetFactory.getInstance().create(initialElements);
        SimpleReference<Usage[]> convertUsagesRef = new SimpleReference<>();
        Coroutine.first(UIAction.<@Nullable Object, Boolean>await(ignored -> CommonRefactoringUtil.runWithProgress(
                myProject,
                LocalizeValue.localizeTODO("Preprocess Usages"),
                () -> myProject.getApplication().runReadAction(() -> convertUsagesRef.set(UsageInfo2UsageAdapter.convert(usageInfos)))
            )))
            .then(UIAction.apply(completed -> {
                if (completed && !convertUsagesRef.isNull()) {
                    showUsageView(viewDescriptor, factory, targets, convertUsagesRef.get());
                }
                return null;
            }))
            .runAsync(CoroutineScope.of(myProject.coroutineContext()), null);
    }

    @RequiredUIAccess
    private void showUsageView(
        UsageViewDescriptor viewDescriptor,
        Supplier<UsageSearcher> factory,
        UsageTarget[] targets,
        Usage[] usages
    ) {
        UsageViewManager viewManager = UsageViewManager.getInstance(myProject);
        UsageViewPresentation presentation = createPresentation(viewDescriptor, usages);
        if (myUsageView == null) {
            myUsageView = viewManager.showUsages(targets, usages, presentation, factory);
            customizeUsagesView(viewDescriptor, myUsageView);
        }
        else {
            myUsageView.removeUsagesBulk(myUsageView.getUsages());
            ((UsageViewEx) myUsageView).appendUsagesInBulk(Arrays.asList(usages));
        }
        Set<UnloadedModuleDescription> unloadedModules = computeUnloadedModulesFromUseScope(viewDescriptor);
        if (!unloadedModules.isEmpty()) {
            myUsageView.appendUsage(new UnknownUsagesInUnloadedModules(unloadedModules));
        }
    }

    protected void customizeUsagesView(UsageViewDescriptor viewDescriptor, UsageView usageView) {
        @RequiredUIAccess
        Runnable refactoringRunnable = () -> {
            Set<UsageInfo> usagesToRefactor = UsageViewUtil.getNotExcludedUsageInfos(usageView);
            UsageInfo[] infos = usagesToRefactor.toArray(UsageInfo.EMPTY_ARRAY);
            if (ensureElementsWritable(infos, viewDescriptor)) {
                execute(infos);
            }
        };

        LocalizeValue canNotMakeString = RefactoringLocalize.usageviewNeedRerun();

        addDoRefactoringAction(usageView, refactoringRunnable, canNotMakeString);
        usageView.setRerunAction(new AbstractAction() {
            @Override
            @RequiredUIAccess
            public void actionPerformed(ActionEvent e) {
                run();
            }
        });
    }

    private void addDoRefactoringAction(
        UsageView usageView,
        Runnable refactoringRunnable,
        LocalizeValue canNotMakeString
    ) {
        usageView.addPerformOperationAction(
            refactoringRunnable,
            getCommandName(),
            canNotMakeString,
            RefactoringLocalize.usageviewDoaction(),
            false
        );
    }

    @RequiredUIAccess
    private void doRefactoring(Collection<UsageInfo> usageInfoSet) {
        for (Iterator<UsageInfo> iterator = usageInfoSet.iterator(); iterator.hasNext(); ) {
            UsageInfo usageInfo = iterator.next();
            PsiElement element = usageInfo.getElement();
            if (element == null || !isToBeChanged(usageInfo)) {
                iterator.remove();
            }
        }

        LocalizeValue commandName = getCommandName();
        LocalHistoryAction action = LocalHistory.getInstance().startAction(commandName);

        UsageInfo[] writableUsageInfos = usageInfoSet.toArray(UsageInfo.EMPTY_ARRAY);
        String refactoringId = getRefactoringId();
        try {
            if (refactoringId != null) {
                RefactoringEventData data = getBeforeData();
                if (data != null) {
                    data.addUsages(usageInfoSet);
                }
                myProject.getMessageBus().syncPublisher(RefactoringEventListener.class).refactoringStarted(refactoringId, data);
            }

            PsiDocumentManager.getInstance(myProject).commitAllDocuments();
            ApplicationEx app = (ApplicationEx) myProject.getApplication();
            RefactoringListenerManagerEx listenerManager = (RefactoringListenerManagerEx) RefactoringListenerManager.getInstance(myProject);
            myTransaction = listenerManager.startTransaction();
            Map<RefactoringHelper, Object> preparedData = new LinkedHashMap<>();
            Runnable prepareHelpersRunnable = () -> app.getExtensionPoint(RefactoringHelper.class).forEach(helper -> {
                Object operation = ReadAction.compute(() -> helper.prepareOperation(writableUsageInfos));
                preparedData.put(helper, operation);
            });

            if (app.isUnifiedApplication()) {
                prepareHelpersRunnable.run();
            }
            else {
                ProgressManager.getInstance().runProcessWithProgressSynchronously(
                    prepareHelpersRunnable,
                    LocalizeValue.localizeTODO("Prepare …"),
                    false,
                    myProject
                );
            }

            if (refactoringId != null) {
                ProjectUndoManager.getInstance(myProject).undoableActionPerformed(new UndoRefactoringAction(myProject, refactoringId));
            }
            app.runWriteAction(() -> performRefactoring(writableUsageInfos));

            DumbService.getInstance(myProject).completeJustSubmittedTasks();

            for (Map.Entry<RefactoringHelper, Object> e : preparedData.entrySet()) {
                //noinspection unchecked
                e.getKey().performOperation(myProject, e.getValue());
            }
            myTransaction.commit();
            app.runWriteAction(this::performPsiSpoilingRefactoring);
        }
        finally {
            // after the helpers and the non-code step, as the listeners see the whole change
            if (refactoringId != null) {
                myProject.getMessageBus()
                    .syncPublisher(RefactoringEventListener.class)
                    .refactoringDone(refactoringId, getAfterData(writableUsageInfos));
            }
            action.finish();
            myUsageView = null;
        }
    }

    @RequiredReadAction
    protected boolean isToBeChanged(UsageInfo usageInfo) {
        return usageInfo.isWritable();
    }

    /**
     * Refactorings that spoil PSI (write something directly to documents etc.) should
     * do that in this method.<br>
     * This method is called immediately after
     * <code>{@link #performRefactoring(UsageInfo[])}</code>.
     */
    protected void performPsiSpoilingRefactoring() {
    }

    /**
     * Tells the caller, mostly a dialog, that everything is answered and the refactoring goes on.
     */
    @RequiredUIAccess
    protected void prepareSuccessful() {
        Runnable callback = myPrepareSuccessfulSwingThreadCallback;
        if (callback != null) {
            callback.run();
        }
    }

    /**
     * Starts the refactoring and does not wait for it, see {@link #runAsync()}.
     */
    @Override
    @RequiredUIAccess
    public final void run() {
        runAsync();
    }

    /**
     * Starts the refactoring from the UI thread: the usages are searched in the background, the user is asked, and the
     * refactoring is done in a command. A failure is logged, the future completes with it too.
     *
     * @return completes on the UI thread once the refactoring is over: {@code true} when it changed the code, {@code false}
     * when it did not - cancelled, declined, refused, or shown in the preview, where the user may still do it later
     */
    @RequiredUIAccess
    public final CompletableFuture<Boolean> runAsync() {
        UIAccess.assertIsUIThread();
        myUIAccess = UIAccess.current();
        myAfterRefactoring.clear();
        myLoggedFailure = null;

        CompletableFuture<Boolean> result;
        if (myProject.getApplication().isWriteAccessAllowed()) {
            LOG.error(
                "Refactorings should not be started inside write action\n" +
                    " because they start progress inside and any read action from the progress task would cause the deadlock",
                new Exception()
            );
            CompletableFuture<Boolean> later = new CompletableFuture<>();
            DumbService.getInstance(myProject).smartInvokeLater(() -> {
                CompletableFuture<Boolean> started;
                try {
                    started = doRunAsync();
                }
                catch (Throwable e) {
                    started = CompletableFuture.failedFuture(e);
                }
                started.whenComplete((value, error) -> {
                    if (error != null) {
                        later.completeExceptionally(error);
                    }
                    else {
                        later.complete(value);
                    }
                });
            });
            result = later;
        }
        else {
            try {
                result = doRunAsync();
            }
            catch (Throwable e) {
                result = CompletableFuture.failedFuture(e);
            }
        }

        return result.whenComplete((value, error) -> {
            if (error != null) {
                Throwable cause = unwrap(error);
                if (cause != myLoggedFailure && !ControlFlowException.isControlFlow(cause)) {
                    LOG.error(cause);
                }
            }
        });
    }

    /**
     * Shows the conflicts, if there are any, when the refactoring was started from a dialog (see
     * {@link #setPrepareSuccessfulSwingThreadCallback}); then calls {@link #prepareSuccessful()} when it goes on.
     *
     * @return completes with whether the refactoring is to go on
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> showConflictsAsync(MultiMap<PsiElement, LocalizeValue> conflicts, @Nullable UsageInfo[] usages) {
        return askAboutConflictsAsync(conflicts, usages).thenApply(proceed -> {
            if (proceed) {
                prepareSuccessful();
            }
            return proceed;
        });
    }

    /**
     * Shows the conflicts dialog when there are conflicts, like {@link #showConflictsAsync}, but leaves
     * {@link #prepareSuccessful()} to the caller when the refactoring goes on - for a processor with more questions after
     * the conflicts.
     *
     * @return completes on the UI thread with whether the refactoring is to go on
     */
    @RequiredUIAccess
    protected final CompletableFuture<Boolean> askAboutConflictsAsync(
        MultiMap<PsiElement, LocalizeValue> conflicts,
        @Nullable UsageInfo[] usages
    ) {
        if (conflicts.isEmpty()) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }
        if (myPrepareSuccessfulSwingThreadCallback == null) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }

        String refactoringId = getRefactoringId();
        if (refactoringId != null) {
            RefactoringEventData conflictUsages = new RefactoringEventData();
            conflictUsages.putUserData(RefactoringEventData.CONFLICTS_KEY, conflicts.values());
            myProject.getMessageBus().syncPublisher(RefactoringEventListener.class).conflictsDetected(refactoringId, conflictUsages);
        }
        ConflictsDialogDescriptor conflictsDialog = prepareConflictsDialog(conflicts, usages);
        return conflictsDialog.showAsync().thenApply(proceed -> {
            if (!proceed && conflictsDialog.isShowConflicts()) {
                // the dialog of the refactoring is closed to show the conflicts
                prepareSuccessful();
            }
            return proceed;
        });
    }

    protected ConflictsDialogDescriptor prepareConflictsDialog(MultiMap<PsiElement, LocalizeValue> conflicts, @Nullable UsageInfo[] usages) {
        ConflictsDialogDescriptor conflictsDialog = createConflictsDialog(conflicts, usages);
        conflictsDialog.setCommandName(getCommandName());
        return conflictsDialog;
    }

    protected @Nullable RefactoringEventData getBeforeData() {
        return null;
    }

    protected @Nullable RefactoringEventData getAfterData(UsageInfo[] usages) {
        return null;
    }

    protected @Nullable String getRefactoringId() {
        return null;
    }

    protected ConflictsDialogDescriptor createConflictsDialog(MultiMap<PsiElement, LocalizeValue> conflicts, @Nullable UsageInfo[] usages) {
        return new ConflictsDialogDescriptor(myProject, conflicts, usages == null ? null : () -> execute(usages), false, true);
    }

    protected Collection<? extends PsiElement> getElementsToWrite(UsageViewDescriptor descriptor) {
        return Arrays.asList(descriptor.getElements());
    }

    public static class UnknownReferenceTypeException extends RuntimeException {
        private final Language myElementLanguage;

        public UnknownReferenceTypeException(Language elementLanguage) {
            myElementLanguage = elementLanguage;
        }

        Language getElementLanguage() {
            return myElementLanguage;
        }
    }

    private static class UndoRefactoringAction extends BasicUndoableAction {
        private final Project myProject;
        private final String myRefactoringId;

        UndoRefactoringAction(Project project, String refactoringId) {
            myProject = project;
            myRefactoringId = refactoringId;
        }

        @Override
        public void undo() {
            myProject.getMessageBus().syncPublisher(RefactoringEventListener.class).undoRefactoring(myRefactoringId);
        }

        @Override
        public void redo() {
        }
    }
}
