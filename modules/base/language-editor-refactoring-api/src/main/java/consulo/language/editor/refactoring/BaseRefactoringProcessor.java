// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.refactoring;

import consulo.annotation.DeprecationInfo;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.internal.ApplicationEx;
import consulo.application.progress.ProgressManager;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.component.ProcessCanceledException;
import consulo.content.scope.SearchScope;
import consulo.dataContext.DataManager;
import consulo.language.Language;
import consulo.language.editor.refactoring.event.RefactoringEventData;
import consulo.language.editor.refactoring.event.RefactoringEventListener;
import consulo.language.editor.refactoring.event.RefactoringListenerManager;
import consulo.language.editor.refactoring.internal.RefactoringInternalHelper;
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
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.MessageBoxes;
import consulo.undoRedo.*;
import consulo.usage.*;
import consulo.usage.internal.UsageViewEx;
import consulo.usage.rule.PsiElementUsage;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.MultiMap;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.lang.StringUtil;
import consulo.util.lang.function.ThrowableRunnable;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import javax.swing.*;
import java.awt.event.ActionEvent;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

public abstract class BaseRefactoringProcessor implements Runnable {
    private static final Logger LOG = Logger.getInstance(BaseRefactoringProcessor.class);
    private static boolean PREVIEW_IN_TESTS = true;

    
    protected final Project myProject;
    protected final SearchScope myRefactoringScope;

    private RefactoringTransaction myTransaction;
    private boolean myIsPreviewUsages;
    protected Runnable myPrepareSuccessfulSwingThreadCallback;
    private boolean myConflictsAccepted;
    private UsageView myUsageView = null;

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
     * Is called inside atomic action.
     *
     * @param refUsages usages to be filtered
     * @return true if preprocessed successfully
     */
    @RequiredUIAccess
    protected boolean preprocessUsages(SimpleReference<UsageInfo[]> refUsages) {
        prepareSuccessful();
        return true;
    }

    /**
     * Asynchronous form of {@link #preprocessUsages(SimpleReference)}, for a processor which asks the user in dialogs
     * that do not block. Completes with whether the refactoring is to go on.
     *
     * @param refUsages usages to be filtered
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> preprocessUsagesAsync(SimpleReference<UsageInfo[]> refUsages) {
        return CompletableFuture.completedFuture(preprocessUsages(refUsages));
    }

    /**
     * Is called inside atomic action.
     */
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

    @RequiredUIAccess
    protected void doRun() {
        if (!commitAllDocuments()) {
            return;
        }
        SimpleReference<UsageInfo[]> refUsages = new SimpleReference<>();
        SimpleReference<Language> refErrorLanguage = new SimpleReference<>();
        SimpleReference<Boolean> refProcessCanceled = new SimpleReference<>();
        SimpleReference<Boolean> anyException = new SimpleReference<>();

        DumbService.getInstance(myProject).completeJustSubmittedTasks();

        Runnable findUsagesRunnable = () -> {
            try {
                refUsages.set(ReadAction.compute(this::findUsages));
            }
            catch (UnknownReferenceTypeException e) {
                refErrorLanguage.set(e.getElementLanguage());
            }
            catch (ProcessCanceledException e) {
                refProcessCanceled.set(Boolean.TRUE);
            }
            catch (Throwable e) {
                anyException.set(Boolean.TRUE);
                LOG.error(e);
            }
        };

        whenDone(
            CommonRefactoringUtil.runWithProgress(myProject, RefactoringLocalize.progressText(), findUsagesRunnable),
            completed -> {
                if (Boolean.TRUE.equals(completed)) {
                    afterFindUsages(refUsages, refErrorLanguage, refProcessCanceled, anyException);
                }
            }
        );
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

    @RequiredUIAccess
    private void afterFindUsages(
        SimpleReference<UsageInfo[]> refUsages,
        SimpleReference<Language> refErrorLanguage,
        SimpleReference<Boolean> refProcessCanceled,
        SimpleReference<Boolean> anyException
    ) {
        if (!refErrorLanguage.isNull()) {
            MessageBoxes.okError(RefactoringLocalize.unsupportedRefsFound(refErrorLanguage.get().getDisplayName()))
                .title(RefactoringLocalize.errorTitle())
                .showAsync(myProject);
            return;
        }
        if (DumbService.isDumb(myProject)) {
            DumbService.getInstance(myProject).showDumbModeNotification("Refactoring is not available until indices are ready");
            return;
        }
        if (!refProcessCanceled.isNull()) {
            MessageBoxes.okError(
                    LocalizeValue.localizeTODO("Index corruption detected. Please retry the refactoring - indexes will be rebuilt automatically")
                )
                .title(RefactoringLocalize.errorTitle())
                .showAsync(myProject);
            return;
        }

        if (!anyException.isNull()) {
            //do not proceed if find usages fails
            return;
        }
        assert !refUsages.isNull() : "Null usages from processor " + this;

        whenDone(preprocessUsagesAsync(refUsages), proceed -> {
            if (Boolean.TRUE.equals(proceed)) {
                runPreprocessed(refUsages);
            }
        });
    }

    @RequiredUIAccess
    private static <T> void whenDone(CompletableFuture<T> future, @RequiredUIAccess Consumer<@Nullable T> action) {
        if (future.isDone()) {
            if (!future.isCancelled()) {
                action.accept(joinRethrowing(future));
            }
            return;
        }

        future.whenCompleteAsync((value, error) -> {
            if (error != null) {
                Throwable cause = unwrap(error);
                if (!(cause instanceof CancellationException) && !(cause instanceof ProcessCanceledException)) {
                    LOG.error(cause);
                }
                return;
            }
            try {
                action.accept(value);
            }
            catch (ProcessCanceledException ignored) {
            }
            catch (Throwable e) {
                LOG.error(e);
            }
        }, UIAccess.current());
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
    private void runPreprocessed(SimpleReference<UsageInfo[]> refUsages) {
        UsageInfo[] usages = refUsages.get();
        assert usages != null;
        UsageViewDescriptor descriptor = createUsageViewDescriptor(usages);
        boolean isPreview = isPreviewUsages(usages) || !computeUnloadedModulesFromUseScope(descriptor).isEmpty();
        if (!isPreview) {
            isPreview = !ensureElementsWritable(usages, descriptor) || UsageViewUtil.hasReadOnlyUsages(usages);
        }
        if (isPreview) {
            for (UsageInfo usage : usages) {
                LOG.assertTrue(usage != null, getClass());
            }
            previewRefactoring(usages);
        }
        else {
            execute(usages);
        }
    }

    @TestOnly
    public static <T extends Throwable> void runWithDisabledPreview(ThrowableRunnable<T> runnable) throws T {
        PREVIEW_IN_TESTS = false;
        try {
            runnable.run();
        }
        finally {
            PREVIEW_IN_TESTS = true;
        }
    }

    @RequiredUIAccess
    protected void previewRefactoring(UsageInfo[] usages) {
        if (myProject.getApplication().isUnitTestMode()) {
            if (!PREVIEW_IN_TESTS) {
                throw new RuntimeException("Unexpected preview in tests: " + StringUtil.join(usages, UsageInfo::toString, ", "));
            }
            ensureElementsWritable(usages, createUsageViewDescriptor(usages));
            execute(usages);
            return;
        }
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
            public void refactor(UsageInfo[] infos) {
                if (ensureElementsWritable(infos, viewDescriptor)) {
                    execute(infos);
                }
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
        Set<PsiElement> elements = ContainerUtil.newIdentityTroveSet(); // protect against poorly implemented equality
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

    @RequiredUIAccess
    protected void execute(UsageInfo[] usages) {
        CommandProcessor.getInstance().newCommand()
            .project(myProject)
            .name(getCommandName())
            .undoConfirmationPolicy(getUndoConfirmationPolicy())
            .inGlobalUndoActionIf(isGlobalUndoAction())
            .run(() -> doRefactoring(new LinkedHashSet<>(Arrays.asList(usages))));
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
     * Processes conflicts (possibly shows UI). In case we're running in unit test mode this method will
     * throw {@link BaseRefactoringProcessor.ConflictsInTestsException} that can be handled inside a test.
     * Thrown exception would contain conflicts' messages.
     *
     * @param project   project
     * @param conflicts map with conflict messages and locations
     * @return true if refactoring could proceed or false if refactoring should be cancelled
     */
    @Deprecated
    @DeprecationInfo("Use processConflictsAsync")
    @RequiredUIAccess
    public static boolean processConflicts(Project project, MultiMap<PsiElement, LocalizeValue> conflicts) {
        if (conflicts.isEmpty()) {
            return true;
        }

        if (project.getApplication().isUnitTestMode()) {
            if (BaseRefactoringProcessor.ConflictsInTestsException.isTestIgnore()) {
                return true;
            }
            throw new BaseRefactoringProcessor.ConflictsInTestsException(conflicts.values());
        }

        return Boolean.TRUE.equals(new ConflictsDialogDescriptor(project, conflicts).showAsync().getNow(Boolean.FALSE));
    }

    /**
     * Asynchronous form of {@link #processConflicts(Project, MultiMap)}.
     */
    @RequiredUIAccess
    public static CompletableFuture<Boolean> processConflictsAsync(Project project, MultiMap<PsiElement, LocalizeValue> conflicts) {
        if (conflicts.isEmpty()) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }

        if (project.getApplication().isUnitTestMode()) {
            if (BaseRefactoringProcessor.ConflictsInTestsException.isTestIgnore()) {
                return CompletableFuture.completedFuture(Boolean.TRUE);
            }
            throw new BaseRefactoringProcessor.ConflictsInTestsException(conflicts.values());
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
                doRun();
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

            Runnable performRefactoringRunnable = () -> {
                try {
                    if (refactoringId != null) {
                        UndoableAction action1 = new UndoRefactoringAction(myProject, refactoringId);
                        ProjectUndoManager.getInstance(myProject).undoableActionPerformed(action1);
                    }

                    performRefactoring(writableUsageInfos);
                }
                finally {
                    if (refactoringId != null) {
                        myProject.getMessageBus()
                            .syncPublisher(RefactoringEventListener.class)
                            .refactoringDone(refactoringId, getAfterData(writableUsageInfos));
                    }
                }
            };
            if (!app.isUnifiedApplication() && Registry.is("run.refactorings.under.progress")) {
                app.runWriteActionWithNonCancellableProgressInDispatchThread(
                    commandName,
                    myProject,
                    null,
                    indicator -> performRefactoringRunnable.run()
                );
            }
            else {
                app.runWriteAction(performRefactoringRunnable);
            }

            DumbService.getInstance(myProject).completeJustSubmittedTasks();

            for (Map.Entry<RefactoringHelper, Object> e : preparedData.entrySet()) {
                //noinspection unchecked
                e.getKey().performOperation(myProject, e.getValue());
            }
            myTransaction.commit();
            if (!app.isUnifiedApplication() && Registry.is("run.refactorings.under.progress")) {
                app.runWriteActionWithNonCancellableProgressInDispatchThread(
                    commandName,
                    myProject,
                    null,
                    indicator -> performPsiSpoilingRefactoring()
                );
            }
            else {
                app.runWriteAction(this::performPsiSpoilingRefactoring);
            }
        }
        finally {
            action.finish();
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

    @RequiredUIAccess
    protected void prepareSuccessful() {
        if (myPrepareSuccessfulSwingThreadCallback != null) {
            myProject.getApplication().invokeAndWait(myPrepareSuccessfulSwingThreadCallback);
        }
    }

    @Override
    @RequiredUIAccess
    public final void run() {
        @RequiredUIAccess
        Runnable runnable = this::doRun;
        if (shouldDisableAccessChecks()) {
            runnable = () -> RefactoringInternalHelper.getInstance().disableWriteChecksDuring(this::doRun);
        }
        Application application = myProject.getApplication();
        if (application.isUnitTestMode()) {
            UIAccess.assertIsUIThread();
            runnable.run();
            return;
        }
        if (application.isWriteAccessAllowed()) {
            LOG.error(
                "Refactorings should not be started inside write action\n" +
                    " because they start progress inside and any read action from the progress task would cause the deadlock",
                new Exception()
            );
            DumbService.getInstance(myProject).smartInvokeLater(runnable);
        }
        else {
            runnable.run();
        }
    }

    protected boolean shouldDisableAccessChecks() {
        return false;
    }

    public static class ConflictsInTestsException extends RuntimeException {
        private final Collection<? extends LocalizeValue> messages;

        private static boolean myTestIgnore;

        public ConflictsInTestsException(Collection<? extends LocalizeValue> messages) {
            this.messages = messages;
        }

        public static boolean isTestIgnore() {
            return myTestIgnore;
        }

        @TestOnly
        public static <T extends Throwable> void withIgnoredConflicts(ThrowableRunnable<T> r) throws T {
            try {
                myTestIgnore = true;
                r.run();
            }
            finally {
                myTestIgnore = false;
            }
        }

        
        public Collection<LocalizeValue> getMessages() {
            List<LocalizeValue> result = new ArrayList<>(messages);
            for (int i = 0; i < messages.size(); i++) {
                result.set(i, result.get(i).map(text -> text.replaceAll("<[^>]+>", "")));
            }
            return result;
        }

        @Override
        public String getMessage() {
            List<LocalizeValue> result = new ArrayList<>(messages);
            Collections.sort(result);
            return LocalizeValue.join("\n", result.toArray(LocalizeValue[]::new)).get();
        }
    }

    /**
     * @deprecated use {@link #showConflicts(MultiMap, UsageInfo[])}
     */
    @Deprecated
    @RequiredUIAccess
    protected boolean showConflicts(MultiMap<PsiElement, LocalizeValue> conflicts) {
        return showConflicts(conflicts, null);
    }

    /**
     * Where the conflicts dialog does not block, its answer comes too late for the caller: the refactoring is dropped,
     * and run again with the conflicts accepted once the user chooses to continue.
     */
    @RequiredUIAccess
    protected boolean showConflicts(MultiMap<PsiElement, LocalizeValue> conflicts, @Nullable UsageInfo[] usages) {
        if (myConflictsAccepted && !conflicts.isEmpty()) {
            prepareSuccessful();
            return true;
        }

        CompletableFuture<Boolean> result = showConflictsAsync(conflicts, usages);
        if (result.isDone()) {
            return Boolean.TRUE.equals(joinRethrowing(result));
        }

        result.whenCompleteAsync((proceed, error) -> {
            if (error == null && Boolean.TRUE.equals(proceed)) {
                myConflictsAccepted = true;
                run();
            }
        }, UIAccess.current());
        return false;
    }

    /**
     * Asynchronous form of {@link #showConflicts(MultiMap, UsageInfo[])}, for {@link #preprocessUsagesAsync(SimpleReference)}.
     *
     * @return whether the refactoring is to go on
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> showConflictsAsync(MultiMap<PsiElement, LocalizeValue> conflicts, @Nullable UsageInfo[] usages) {
        if (!conflicts.isEmpty() && myProject.getApplication().isUnitTestMode()) {
            if (!ConflictsInTestsException.isTestIgnore()) {
                throw new ConflictsInTestsException(conflicts.values());
            }
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }

        if (myPrepareSuccessfulSwingThreadCallback != null && !conflicts.isEmpty()) {
            String refactoringId = getRefactoringId();
            if (refactoringId != null) {
                RefactoringEventData conflictUsages = new RefactoringEventData();
                conflictUsages.putUserData(RefactoringEventData.CONFLICTS_KEY, conflicts.values());
                myProject.getMessageBus().syncPublisher(RefactoringEventListener.class).conflictsDetected(refactoringId, conflictUsages);
            }
            ConflictsDialogDescriptor conflictsDialog = prepareConflictsDialog(conflicts, usages);
            return conflictsDialog.showAsync().thenApply(proceed -> {
                if (!proceed) {
                    if (conflictsDialog.isShowConflicts()) {
                        prepareSuccessful();
                    }
                    return Boolean.FALSE;
                }
                prepareSuccessful();
                return Boolean.TRUE;
            });
        }

        prepareSuccessful();
        return CompletableFuture.completedFuture(Boolean.TRUE);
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
