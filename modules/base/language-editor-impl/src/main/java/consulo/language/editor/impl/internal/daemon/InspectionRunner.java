// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.internal.ApplicationEx;
import consulo.application.progress.ProgressIndicator;
import consulo.application.util.concurrent.JobLauncher;
import consulo.component.ProcessCanceledException;
import consulo.document.Document;
import consulo.document.DocumentWindow;
import consulo.document.util.TextRange;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.highlight.HighlightingLevelManager;
import consulo.language.editor.impl.inspection.InspectionEngine;
import consulo.language.editor.impl.internal.highlight.Divider;
import consulo.language.editor.impl.internal.highlight.HighlightInfoUpdater;
import consulo.language.editor.impl.internal.highlight.HighlightInfoUpdaterImpl;
import consulo.language.editor.impl.internal.inspection.ProblemsHolderImpl;
import consulo.language.editor.inspection.LocalInspectionTool;
import consulo.language.editor.inspection.LocalInspectionToolSession;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.SuppressionUtil;
import consulo.language.editor.inspection.scheme.InspectionManager;
import consulo.language.editor.inspection.scheme.InspectionProfileWrapper;
import consulo.language.editor.inspection.scheme.LocalInspectionToolWrapper;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiElementVisitor;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.lazy.LazyValue;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

final class InspectionRunner {
    private static final Logger LOG = Logger.getInstance(InspectionRunner.class);
    private final PsiFile myPsiFile;
    private final TextRange myRestrictRange;
    private final TextRange myPriorityRange;
    private final boolean myInspectInjected;
    private final boolean myIsOnTheFly;
    private final boolean myDumbMode;
    private final ProgressIndicator myProgress;
    private final boolean myIgnoreSuppressed;
    private final InspectionProfileWrapper myInspectionProfileWrapper;
    private final boolean myRunWholeFileTools;
    private final List<PsiFile> myInjectedFragments = Collections.synchronizedList(new ArrayList<>());

    InspectionRunner(
        PsiFile psiFile,
        TextRange restrictRange,
        TextRange priorityRange,
        boolean inspectInjected,
        boolean isOnTheFly,
        boolean dumbMode,
        ProgressIndicator progress,
        boolean ignoreSuppressed,
        InspectionProfileWrapper inspectionProfileWrapper
    ) {
        this(psiFile, restrictRange, priorityRange, inspectInjected, isOnTheFly, dumbMode, progress, ignoreSuppressed,
            inspectionProfileWrapper, true);
    }

    /**
     * Creates a runner that skips whole-file tools when {@code runWholeFileTools} is {@code false}.
     */
    private InspectionRunner(
        PsiFile psiFile,
        TextRange restrictRange,
        TextRange priorityRange,
        boolean inspectInjected,
        boolean isOnTheFly,
        boolean dumbMode,
        ProgressIndicator progress,
        boolean ignoreSuppressed,
        InspectionProfileWrapper inspectionProfileWrapper,
        boolean runWholeFileTools
    ) {
        myPsiFile = psiFile;
        myRestrictRange = restrictRange;
        myPriorityRange = priorityRange;
        myInspectInjected = inspectInjected;
        myIsOnTheFly = isOnTheFly;
        myDumbMode = dumbMode;
        myProgress = progress;
        myIgnoreSuppressed = ignoreSuppressed;
        myInspectionProfileWrapper = inspectionProfileWrapper;
        myRunWholeFileTools = runWholeFileTools;
    }

    record InspectionContext(
        LocalInspectionToolWrapper tool,
        InspectionProblemHolder holder,
        PsiElementVisitor visitor,
        List<? extends PsiElement> elementsInside,
        List<? extends PsiElement> elementsOutside,
        List<? extends Class<?>> acceptingPsiTypes,
        // The containing file this tool was called for. In the case of injected context, this will be the injected file.
        PsiFile psiFile,
        LocalInspectionToolSession session,
        Object state
    ) implements Consumer<PsiElement> {
        @Override
        @RequiredReadAction
        public void accept(PsiElement psiElement) {
            holder.visitElement(psiElement, visitor);
        }

        @Override
        public String toString() {
            return tool + "; inside:" + elementsInside().size() + "; outside:" + elementsOutside().size();
        }
    }

    /**
     * Runs the applicable inspections for this runner's file and its injected fragments.
     * It does not run whole-file tools on injected fragments.
     *
     * @param toolWrappers               candidate inspection wrappers
     * @param applyIncrementallyCallback a callback for newly reported problems
     * @param contextFinishedCallback    a callback for each completed inspection context
     * @param enabledToolsPredicate      an additional filter for local wrappers, or {@code null}
     * @return the completed inspection contexts for the file and its injected fragments
     */
    @RequiredReadAction
    List<InspectionContext> inspect(
        List<LocalInspectionToolWrapper> toolWrappers,
        ApplyIncrementallyCallback applyIncrementallyCallback,
        Consumer<? super InspectionContext> contextFinishedCallback,
        @Nullable Predicate<? super LocalInspectionToolWrapper> enabledToolsPredicate
    ) {
        if (!shouldInspect(myPsiFile)) {
            return Collections.emptyList();
        }
        List<Divider.DividedElements> allDivided = new ArrayList<>();
        Divider.divideInsideAndOutsideAllRoots(myPsiFile, myRestrictRange, myPriorityRange, InspectionRunner::shouldInspect, allDivided::add);
        List<PsiElement> restrictedInside = ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(allDivided, d -> d.inside));
        List<PsiElement> restrictedOutside =
            ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(allDivided, d -> ContainerUtil.concat(d.outside, d.parents)));
        List<InspectionContext> injectedContexts = Collections.synchronizedList(new ArrayList<>());
        Project project = myPsiFile.getProject();

        List<LocalInspectionToolWrapper> localToolWrappers = myRunWholeFileTools
            ? toolWrappers
            : ContainerUtil.filter(toolWrappers, tool -> !tool.runForWholeFile());

        boolean hasWholeFileTools = ContainerUtil.exists(localToolWrappers, LocalInspectionToolWrapper::runForWholeFile);
        List<PsiElement> wholeInside;
        List<PsiElement> wholeOutside;
        if (hasWholeFileTools) {
            List<Divider.DividedElements> all = new ArrayList<>();
            Divider.divideInsideAndOutsideAllRoots(myPsiFile, myPsiFile.getTextRange(), myPriorityRange, InspectionRunner::shouldInspect, all::add);
            wholeInside = ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(all, d -> d.inside));
            wholeOutside = ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(all, d -> ContainerUtil.concat(d.outside, d.parents)));
        }
        else {
            wholeInside = List.of();
            wholeOutside = List.of();
        }
        Set<String> dialectIdsInRestricted = InspectionEngine.calcElementDialectIds(restrictedInside, restrictedOutside);
        Set<String> dialectIdsInWhole = hasWholeFileTools ? InspectionEngine.calcElementDialectIds(wholeInside, wholeOutside) : Set.of();
        Map<LocalInspectionToolWrapper, Set<String>> toolToSpecifiedLanguageIds = InspectionEngine.getToolsToSpecifiedLanguages(localToolWrappers);

        List<InspectionContext> init = new ArrayList<>(toolToSpecifiedLanguageIds.size());
        if (LOG.isTraceEnabled()) {
            LOG.trace("inspect: " + myPsiFile + "; inside:" + restrictedInside.size() + "; outside:" + restrictedOutside.size());
        }
        LocalInspectionToolSession session = new LocalInspectionToolSession(myPsiFile, myRestrictRange.getStartOffset(), myRestrictRange.getEndOffset());
        Supplier<InspectionVisitorOptimizer> restrictedInsideOptimizer = LazyValue.atomicNotNull(() -> new InspectionVisitorOptimizer(restrictedInside));
        Supplier<InspectionVisitorOptimizer> restrictedOutsideOptimizer = LazyValue.atomicNotNull(() -> new InspectionVisitorOptimizer(restrictedOutside));
        Supplier<InspectionVisitorOptimizer> wholeInsideOptimizer = LazyValue.atomicNotNull(() -> new InspectionVisitorOptimizer(wholeInside));
        Supplier<InspectionVisitorOptimizer> wholeOutsideOptimizer = LazyValue.atomicNotNull(() -> new InspectionVisitorOptimizer(wholeOutside));
        InspectionManager inspectionManager = InspectionManager.getInstance(project);
        for (Map.Entry<LocalInspectionToolWrapper, Set<String>> entry : toolToSpecifiedLanguageIds.entrySet()) {
            LocalInspectionToolWrapper toolWrapper = entry.getKey();
            boolean wholeFile = toolWrapper.runForWholeFile();
            if (!InspectionEngine.isApplicableByDialect(wholeFile ? dialectIdsInWhole : dialectIdsInRestricted, entry.getValue())) {
                continue;
            }
            if (enabledToolsPredicate != null && !enabledToolsPredicate.test(toolWrapper)) {
                continue;
            }
            LocalInspectionTool tool = toolWrapper.getTool();
            Object state = toolWrapper.getToolState().getState();
            ToolStampInfo toolStamps = new ToolStampInfo();
            InspectionProblemHolder holder = new InspectionProblemHolder(inspectionManager, myPsiFile, toolWrapper, myIsOnTheFly,
                myInspectionProfileWrapper, toolStamps, applyIncrementallyCallback);
            PsiElementVisitor visitor = InspectionEngine.createVisitor(tool, holder, myIsOnTheFly, session, state);
            // if inspection returned the empty visitor, then it should be skipped
            if (visitor == PsiElementVisitor.EMPTY_VISITOR) {
                continue;
            }

            InspectionVisitorOptimizer insideOptimizer = (wholeFile ? wholeInsideOptimizer : restrictedInsideOptimizer).get();
            InspectionVisitorOptimizer outsideOptimizer = (wholeFile ? wholeOutsideOptimizer : restrictedOutsideOptimizer).get();
            List<? extends Class<? extends PsiElement>> acceptingPsiTypes = InspectionVisitorOptimizer.getAcceptingPsiTypes(visitor);
            Set<Class<? extends PsiElement>> acceptingPsiClasses =
                InspectionVisitorOptimizer.getVisitorAcceptClasses(acceptingPsiTypes, insideOptimizer, outsideOptimizer);
            List<? extends PsiElement> sortedFilteredInside = HighlightInfoUpdaterImpl.sortByPsiElementFertility(
                myPsiFile, toolWrapper, insideOptimizer.filterElements(acceptingPsiClasses));
            List<? extends PsiElement> filteredOutside = outsideOptimizer.filterElements(acceptingPsiClasses);
            init.add(new InspectionContext(toolWrapper, holder, visitor, sortedFilteredInside, filteredOutside, acceptingPsiTypes,
                myPsiFile, session, state));
        }
        //sort `init`, according to the priorities, saved earlier to run in order
        // but only for visible elements, because we don't care about the order in 'outside', and spending CPU on their rearrangement would be counterproductive
        InspectionProfilerDataHolder.sortByLatencies(myPsiFile, init);

        Runnable injectedRunnable = () -> {
            if (myInspectInjected) {
                // we don't run whole-file tools on injected fragments
                getInjectedWithHosts(ContainerUtil.concat(restrictedInside, restrictedOutside), toolWrappers, injectedContexts,
                    applyIncrementallyCallback, contextFinishedCallback, enabledToolsPredicate);
            }
        };
        List<Object> tasks = new ArrayList<>(init.size() + 1);
        tasks.addAll(init);
        tasks.add(injectedRunnable);
        // Start InspectionContexts in `init` parallel to discovering injected fragments and running inspection runner on them too.
        // Note that the parallelism is restricted: all InspectionContexts from `init` are run in parallel, within each
        // the InspectionContext with (visible=true) is run and then InspectionContext with (visible=false).
        // Thus, we avoid running the same inspection tool visitor in a reentrant manner (on visible elements parallel to invisible elements),
        // because some of them are not ready for that.
        boolean result = JobLauncher.getInstance().invokeConcurrentlyUnderProgress(tasks, myProgress, myIsOnTheFly, task -> {
            if (task instanceof InspectionContext context) {
                executeInImpatientReadAction(() -> {
                    if (DumbService.isDumb(project) != myDumbMode) {
                        // Dumb state change has sneaked between our read actions. Aborting.
                        return;
                    }
                    // sequentially to avoid inspection visitor reentrancy
                    processContext(context, context.elementsInside());
                    processContext(context, context.elementsOutside());
                    contextCompleted(context, contextFinishedCallback);
                });
            }
            else {
                ((Runnable) task).run();
            }
            return true;
        });
        if (!result) {
            throw new ProcessCanceledException();
        }

        boolean isWholeFileInspectionsPass = !init.isEmpty() && init.get(0).tool().runForWholeFile();
        if (myIsOnTheFly && !isWholeFileInspectionsPass
            && HighlightInfoUpdater.getInstance(project) instanceof HighlightInfoUpdaterImpl highlightInfoUpdater) {
            // do not save stats for the batch process, there could be too many files
            InspectionProfilerDataHolder.saveStats(myPsiFile, init, highlightInfoUpdater);
        }
        List<InspectionContext> all = new ArrayList<>(init.size() + injectedContexts.size());
        all.addAll(init);
        all.addAll(injectedContexts);
        return all;
    }

    @RequiredReadAction
    private static void contextCompleted(InspectionContext context, Consumer<? super InspectionContext> contextFinishedCallback) {
        if (LOG.isTraceEnabled()) {
            LOG.trace("onComplete: " + context + "; holder:" + context.holder().getResults());
        }
        // both 'inside' and 'outside' elements are visited, the inspection is considered finished
        InspectionProblemHolder holder = context.holder();
        holder.toolStamps.finishTimeStamp = System.nanoTime();
        context.tool().getTool().inspectionFinished(context.session(), holder, context.state());
        // report descriptors which were added by crazy inspections in their inspectionFinished() as the result of "visiting" fake element
        holder.reportAddedDescriptors(HighlightInfoUpdaterImpl.FAKE_ELEMENT);
        contextFinishedCallback.accept(context);
    }

    private void executeInImpatientReadAction(Runnable runnable) {
        ApplicationEx application = (ApplicationEx) Application.get();
        if (myIsOnTheFly) {
            application.executeByImpatientReader(() -> {
                if (!application.tryRunReadAction(runnable)) {
                    throw new ProcessCanceledException();
                }
            });
        }
        else if (!application.tryRunReadAction(runnable)) {
            throw new ProcessCanceledException();
        }
    }

    /**
     * for each tool in {@code init} (in this order) call its {@link InspectionContext#visitor()} on every PsiElement in {@code inside} list
     * (starting from this inspection's most fertile elements if any),
     * maintaining parallelism during this process (i.e., several visitors from {@code init} can be executed concurrently, but elements from the list head get higher priority than the list tail).
     */
    private static void processContext(InspectionContext context, List<? extends PsiElement> psiElements) {
        if (LOG.isTraceEnabled()) {
            LOG.trace("processContext: " + context + "; elements(" + psiElements.size() + "); accepts=" + context.acceptingPsiTypes());
        }
        try {
            InspectionVisitorOptimizer.acceptElements(psiElements, context);
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (Throwable t) {
            LOG.error(t);
        }
    }

    @RequiredReadAction
    private void injectedFound(
        PsiFile injectedPsi,
        PsiElement host,
        List<LocalInspectionToolWrapper> wrappers,
        List<? super InspectionContext> outInjectedContexts,
        ApplyIncrementallyCallback addDescriptorIncrementallyCallback,
        Consumer<? super InspectionContext> contextFinishedCallback,
        @Nullable Predicate<? super LocalInspectionToolWrapper> enabledToolsPredicate
    ) {
        if (!shouldInspect(injectedPsi)) {
            return;
        }
        // convert host priority range to the injected
        Document document = PsiDocumentManager.getInstance(myPsiFile.getProject()).getDocument(injectedPsi);
        TextRange injectedPriorityRange;
        if (document instanceof DocumentWindow documentWindow) {
            int start = documentWindow.hostToInjected(myPriorityRange.getStartOffset());
            int end = documentWindow.hostToInjected(myPriorityRange.getEndOffset());
            injectedPriorityRange = TextRange.isProperRange(start, end) ? new TextRange(start, end) : TextRange.EMPTY_RANGE;
        }
        else {
            injectedPriorityRange = TextRange.EMPTY_RANGE;
        }
        InspectionRunner injectedRunner = new InspectionRunner(injectedPsi, injectedPsi.getTextRange(), injectedPriorityRange,
            false, myIsOnTheFly, myDumbMode, myProgress, myIgnoreSuppressed, myInspectionProfileWrapper, false);
        ApplyIncrementallyCallback applyInjectionsIncrementallyCallback = (descriptors, holder, visitingPsiElement, shortName) ->
            applyInjectedDescriptor(descriptors, holder, visitingPsiElement, shortName, host, addDescriptorIncrementallyCallback);
        List<InspectionContext> injectedContexts = injectedRunner.inspect(wrappers, applyInjectionsIncrementallyCallback,
            contextFinishedCallback, enabledToolsPredicate);
        outInjectedContexts.addAll(injectedContexts);
    }

    @RequiredReadAction
    private void applyInjectedDescriptor(
        List<? extends ProblemDescriptor> descriptors,
        InspectionProblemHolder holder,
        PsiElement visitingPsiElement,
        String shortName,
        PsiElement host,
        ApplyIncrementallyCallback addDescriptorIncrementallyCallback
    ) {
        if (myIgnoreSuppressed && SuppressionUtil.inspectionResultSuppressed(host, holder.myToolWrapper.getTool())) {
            descriptors = List.of();
        }
        if (myIsOnTheFly) {
            addDescriptorIncrementallyCallback.apply(descriptors, holder, visitingPsiElement, shortName);
        }
    }

    @RequiredReadAction
    private void getInjectedWithHosts(
        List<? extends PsiElement> elements,
        List<LocalInspectionToolWrapper> wrappers,
        List<? super InspectionContext> outInjectedContexts,
        ApplyIncrementallyCallback addDescriptorIncrementallyCallback,
        Consumer<? super InspectionContext> contextFinishedCallback,
        @Nullable Predicate<? super LocalInspectionToolWrapper> enabledToolsPredicate
    ) {
        Map<PsiFile, PsiElement> injectedToHost = Collections.synchronizedMap(new IdentityHashMap<>());
        Project project = myPsiFile.getProject();
        JobLauncher.getInstance().invokeConcurrentlyUnderProgress(new ArrayList<>(elements), myProgress, element -> {
            InjectedLanguageManager.getInstance(project).enumerateEx(element, myPsiFile, false, (injectedPsi, places) -> {
                if (injectedToHost.put(injectedPsi, element) == null) {
                    injectedFound(injectedPsi, element, wrappers, outInjectedContexts, addDescriptorIncrementallyCallback,
                        contextFinishedCallback, enabledToolsPredicate);
                }
            });
            return true;
        });
        myInjectedFragments.addAll(injectedToHost.keySet());
    }

    interface ApplyIncrementallyCallback {
        @RequiredReadAction
        void apply(
            List<? extends ProblemDescriptor> descriptors,
            InspectionProblemHolder holder,
            PsiElement visitingPsiElement,
            String toolShortName
        );
    }

    static class ToolStampInfo {
        long errorStamp; // nano-stamp of the first error created
        long warningStamp; // nano-stamp of the first warning created
        long otherStamp; // nano-stamp of the first created problem descriptor with severity other than error/warn
        final long initTimeStamp = System.nanoTime();
        volatile long finishTimeStamp;

        private void updateToolStamps(HighlightSeverity severity) {
            if (severity.compareTo(HighlightSeverity.ERROR) >= 0) {
                if (errorStamp == 0) {
                    errorStamp = System.nanoTime();
                }
            }
            else if (severity.compareTo(HighlightSeverity.WARNING) >= 0) {
                if (warningStamp == 0) {
                    warningStamp = System.nanoTime();
                }
            }
            else {
                if (otherStamp == 0) {
                    otherStamp = System.nanoTime();
                }
            }
        }
    }

    static final class InspectionProblemHolder extends ProblemsHolderImpl {
        final LocalInspectionToolWrapper myToolWrapper;
        private final InspectionProfileWrapper myProfileWrapper;
        private final ApplyIncrementallyCallback applyIncrementallyCallback;
        private int resultCount;
        final ToolStampInfo toolStamps;

        InspectionProblemHolder(
            InspectionManager manager,
            PsiFile psiFile,
            LocalInspectionToolWrapper toolWrapper,
            boolean isOnTheFly,
            InspectionProfileWrapper inspectionProfileWrapper,
            ToolStampInfo toolStamps,
            ApplyIncrementallyCallback applyIncrementallyCallback
        ) {
            super(manager, psiFile, isOnTheFly);
            myToolWrapper = toolWrapper;
            myProfileWrapper = inspectionProfileWrapper;
            this.applyIncrementallyCallback = applyIncrementallyCallback;
            this.toolStamps = toolStamps;
        }

        @Override
        @RequiredReadAction
        public void registerProblem(ProblemDescriptor problemDescriptor) {
            synchronized (this) {
                super.registerProblem(problemDescriptor);
            }
            toolStamps.updateToolStamps(myProfileWrapper.getInspectionProfile().getErrorLevel(myToolWrapper.getHighlightDisplayKey(), getFile()).getSeverity());
        }

        @Override
        public synchronized int getResultCount() {
            return super.getResultCount();
        }

        @RequiredReadAction
        private void visitElement(PsiElement element, PsiElementVisitor visitor) {
            element.accept(visitor);
            reportAddedDescriptors(element);
        }

        @RequiredReadAction
        private void reportAddedDescriptors(PsiElement element) {
            int newCount = getResultCount();
            int oldCount = resultCount;
            List<ProblemDescriptor> descriptors;
            if (newCount == oldCount) {
                descriptors = Collections.emptyList();
            }
            else {
                List<ProblemDescriptor> results;
                synchronized (this) {
                    results = new ArrayList<>(getResults().subList(oldCount, newCount));
                }
                descriptors = results;
                resultCount = newCount;
            }
            applyIncrementallyCallback.apply(descriptors, this, element, myToolWrapper.getShortName());
        }
    }

    @RequiredReadAction
    private static boolean shouldInspect(PsiFile psiFile) {
        HighlightingLevelManager highlightingLevelManager = HighlightingLevelManager.getInstance(psiFile.getProject());
        return highlightingLevelManager != null && highlightingLevelManager.shouldInspect(psiFile);
    }

    List<PsiFile> getInjectedFragments() {
        return myInjectedFragments;
    }
}
