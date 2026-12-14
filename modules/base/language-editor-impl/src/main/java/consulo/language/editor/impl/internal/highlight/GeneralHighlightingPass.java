// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.Editor;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesScheme;
import consulo.component.ProcessCanceledException;
import consulo.document.Document;
import consulo.document.util.ProperTextRange;
import consulo.document.util.TextRange;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.FileStatusMap;
import consulo.language.editor.HighlightRangeExtension;
import consulo.language.editor.Pass;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.highlight.HighlightingLevelManager;
import consulo.language.editor.impl.highlight.HighlightInfoProcessor;
import consulo.language.editor.impl.internal.rawHighlight.DefaultHighlightVisitor;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.annotation.AnnotationSession;
import consulo.language.editor.impl.internal.wolfAnalyzer.ProblemImpl;
import consulo.language.editor.internal.DaemonCodeAnalyzerInternal;
import consulo.language.editor.localize.DaemonLocalize;
import consulo.language.editor.rawHighlight.*;
import consulo.language.editor.todo.TodoAttributesUtil;
import consulo.language.editor.wolfAnalyzer.Problem;
import consulo.language.editor.wolfAnalyzer.WolfTheProblemSolver;
import consulo.language.psi.*;
import consulo.language.psi.search.PsiTodoSearchHelper;
import consulo.language.psi.search.TodoItem;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.Stack;
import consulo.util.collection.*;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

public class GeneralHighlightingPass extends ProgressableTextEditorHighlightingPass {
    private static final Logger LOG = Logger.getInstance(GeneralHighlightingPass.class);
    private static final Key<Boolean> HAS_ERROR_ELEMENT = Key.create("HAS_ERROR_ELEMENT");
    public static final Predicate<PsiFile> SHOULD_HIGHLIGHT_FILTER =
        file -> HighlightingLevelManager.getInstance(file.getProject()).shouldHighlight(file);
    private static final Random RESTART_DAEMON_RANDOM = new Random();

    protected final boolean myUpdateAll;
    protected final ProperTextRange myPriorityRange;

    protected final List<HighlightInfo> myHighlights = Collections.synchronizedList(new ArrayList<>());

    protected volatile boolean myHasErrorElement;
    private volatile boolean myErrorFound;
    protected final EditorColorsScheme myGlobalScheme;
    private final boolean myRunAnnotators;
    private final boolean myRunVisitors;
    private final boolean myHighlightErrorElements;
    private final boolean myBatchMode;
    private final HighlightInfoUpdater myHighlightInfoUpdater;
    private final HighlightVisitorRunner myHighlightVisitorRunner = new HighlightVisitorRunner();

    @RequiredReadAction
    public GeneralHighlightingPass(
        Project project,
        PsiFile file,
        Document document,
        int startOffset,
        int endOffset,
        boolean updateAll,
        ProperTextRange priorityRange,
        @Nullable Editor editor,
        HighlightInfoProcessor highlightInfoProcessor
    ) {
        this(
            project,
            file,
            document,
            startOffset,
            endOffset,
            updateAll,
            priorityRange,
            editor,
            true,
            true,
            true,
            false,
            highlightInfoProcessor,
            highlightInfoProcessor == HighlightInfoProcessor.getEmpty() ? HighlightInfoUpdater.EMPTY : HighlightInfoUpdater.getInstance(project)
        );
    }

    @RequiredReadAction
    public GeneralHighlightingPass(
        Project project,
        PsiFile file,
        Document document,
        int startOffset,
        int endOffset,
        boolean updateAll,
        ProperTextRange priorityRange,
        @Nullable Editor editor,
        boolean runAnnotators,
        boolean runVisitors,
        boolean highlightErrorElements,
        boolean batchMode,
        HighlightInfoProcessor highlightInfoProcessor,
        HighlightInfoUpdater highlightInfoUpdater
    ) {
        super(
            project,
            document,
            DaemonLocalize.passSyntax().get(),
            file,
            editor,
            TextRange.create(startOffset, endOffset),
            true,
            highlightInfoProcessor
        );
        myUpdateAll = updateAll;
        myPriorityRange = priorityRange;
        myRunAnnotators = runAnnotators;
        myRunVisitors = runVisitors;
        myHighlightErrorElements = highlightErrorElements;
        myBatchMode = batchMode;
        myHighlightInfoUpdater = highlightInfoUpdater;

        PsiUtilCore.ensureValid(file);
        boolean wholeFileHighlighting = isWholeFileHighlighting();
        myHasErrorElement = !wholeFileHighlighting && Boolean.TRUE.equals(getFile().getUserData(HAS_ERROR_ELEMENT));
        DaemonCodeAnalyzerInternal daemonCodeAnalyzer = DaemonCodeAnalyzerInternal.getInstanceEx(myProject);
        FileStatusMap fileStatusMap = daemonCodeAnalyzer.getFileStatusMap();
        myErrorFound = !wholeFileHighlighting && fileStatusMap.wasErrorFound(getDocument());

        // initial guess to show correct progress in the traffic light icon
        setProgressLimit(document.getTextLength() / 2); // approx number of PSI elements = file length/2
        myGlobalScheme = editor != null ? editor.getColorsScheme() : EditorColorsManager.getInstance().getGlobalScheme();
    }

    
    private PsiFile getFile() {
        return myFile;
    }

    
    @Override
    public Document getDocument() {
        return Objects.requireNonNull(super.getDocument());
    }

    
    @RequiredReadAction
    static List<HighlightVisitor> createHighlightVisitors(
        Project project,
        PsiFile psiFile,
        @Nullable EditorColorsScheme colorsScheme,
        boolean runVisitors,
        boolean highlightErrorElements
    ) {
        // "!runVisitors" here means "reduce the set of visitors down to DefaultHighlightVisitor", because we should report error elements
        List<HighlightVisitorFactory> highlightVisitorFactories = runVisitors ? project.getExtensionList(HighlightVisitorFactory.class) : List.of();
        List<HighlightVisitor> result = new ArrayList<>(highlightVisitorFactories.size() + 1);
        DumbService dumbService = DumbService.getInstance(project);

        dumbService.forEachDumAwareness(
            highlightVisitorFactories,
            highlightVisitorFactory -> {
                // skip rainbow visitor if not enabled
                if (highlightVisitorFactory instanceof RainbowVisitorFactory
                    && !RainbowHighlighter.isRainbowEnabledWithInheritance(colorsScheme, psiFile.getLanguage())) {
                    return;
                }

                if (highlightVisitorFactory.suitableForFile(psiFile)) {
                    result.add(highlightVisitorFactory.createVisitor());
                }
            }
        );
        if (highlightErrorElements) {
            result.add(new DefaultHighlightVisitor(project));
        }
        return result;
    }

    @Override
    @RequiredReadAction
    protected void collectInformationWithProgress(ProgressIndicator progress) {
        DaemonCodeAnalyzerInternal daemonCodeAnalyzer = DaemonCodeAnalyzerInternal.getInstanceEx(myProject);
        List<HighlightVisitor> filteredVisitors = createHighlightVisitors(myProject, getFile(), getColorsScheme(), myRunVisitors, myHighlightErrorElements);
        boolean forceHighlightParents = forceHighlightParents();

        Consumer<? super ManagedHighlighterRecycler> recyclerConsumer = invalidPsiRecycler -> {
            List<Divider.DividedElements> dividedElements = new ArrayList<>();
            List<Divider.DividedElements> notVisitableElements = new ArrayList<>();
            Divider.divideInsideAndOutsideAllRoots(getFile(), myRestrictRange, myPriorityRange, file -> true,
                elements -> {
                    if (SHOULD_HIGHLIGHT_FILTER.test(elements.root)) {
                        dividedElements.add(elements);
                    }
                    else {
                        notVisitableElements.add(elements);
                    }
                });
            List<PsiElement> allInsideElements = ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(dividedElements,
                dividedForRoot -> {
                    List<PsiElement> inside = dividedForRoot.inside;
                    PsiElement lastInside = ContainerUtil.getLastItem(inside);
                    return lastInside instanceof PsiFile && !(lastInside instanceof PsiCodeFragment) ? inside
                        .subList(0, inside.size() - 1) : inside;
                }));

            List<PsiElement> allOutsideElements = ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(dividedElements,
                dividedForRoot -> {
                    List<PsiElement> outside = dividedForRoot.outside;
                    PsiElement lastInside = ContainerUtil.getLastItem(dividedForRoot.inside);
                    return lastInside instanceof PsiFile && !(lastInside instanceof PsiCodeFragment) ? Lists.append(outside, lastInside) : outside;
                }));
            setProgressLimit(allInsideElements.size() + allOutsideElements.size());

            // clear highlights generated by visitors called on psi elements no longer highlightable under the current highlighting level (e.g., when the file level was changed from "All Problems" to "None")
            for (Divider.DividedElements notVisitable : notVisitableElements) {
                for (PsiElement element : ContainerUtil.concat(notVisitable.inside, notVisitable.outside)) {
                    for (HighlightVisitor visitor : filteredVisitors) {
                        myHighlightInfoUpdater.psiElementVisited(visitor.getClass(), element, List.of(), getDocument(), getFile(), myProject, myHighlightingSession, invalidPsiRecycler);
                    }
                }
            }
            if (myHighlightInfoUpdater instanceof HighlightInfoUpdaterImpl impl) {
                List<? extends Class<? extends HighlightVisitor>> liveVisitorClasses = ContainerUtil.map(filteredVisitors, v -> v.getClass());
                BiPredicate<? super Object, ? super PsiFile> keepToolIdPredicate = (toolId, file) -> !HighlightInfoUpdaterImpl.isHighlightVisitorToolId(toolId) || toolId instanceof Class && liveVisitorClasses.contains(toolId);
                impl.removeHighlightsForObsoleteTools(myHighlightingSession, List.of(), keepToolIdPredicate);
            }
            boolean success;
            if (allInsideElements.isEmpty() && allOutsideElements.isEmpty()) {
                success = true;
            }
            else {
                success = collectHighlights(allInsideElements, allOutsideElements, filteredVisitors,
                    forceHighlightParents, (toolId, psiElement, newInfos) -> {
                        myHighlightInfoUpdater.psiElementVisited(toolId, psiElement, newInfos, getDocument(), getFile(), myProject, myHighlightingSession, invalidPsiRecycler);
                        if (psiElement instanceof PsiErrorElement) {
                            myHasErrorElement = true;
                        }
                        if (!newInfos.isEmpty()) {
                            int size = newInfos.size(); // size == 1 most of the time
                            //noinspection ForLoopReplaceableByForEach
                            for (int i = 0; i < size; i++) {
                                HighlightInfo info = newInfos.get(i);
                                myHighlights.add(info);
                                if (info.getSeverity() == HighlightSeverity.ERROR) {
                                    myErrorFound = true;
                                }
                            }
                        }
                    });
            }
            if (success) {
                if (myUpdateAll) {
                    daemonCodeAnalyzer.getFileStatusMap().setErrorFoundFlag(myProject, getDocument(), myErrorFound);
                }
            }
            else {
                cancelAndRestartDaemonLater(progress, myProject);
            }
        };
        if (myHighlightInfoUpdater instanceof HighlightInfoUpdaterImpl impl) {
            // Remove obsolete infos for invalid psi elements.
            // Unfortunately, the majority of PSI implementations are very bad at increment reparsing, meaning the smallest document change
            // leads (non-optimally) to many unrelated PSI elements being invalidated, and then the new PSI recreated in their place with identical structure.
            // If we removed these invalid elements eagerly, it would cause flicker because the newly created elements preempt the just removed invalid ones.
            // Hence, we defer the removal of invalid elements till the very end, in hope that these highlighters be reused by these new elements.
            // this optimization, however, could lead to an increased latency
            impl.runWithInvalidPsiRecycler(myHighlightingSession, HighlightInfoUpdaterImpl.WhatTool.ANNOTATOR_OR_VISITOR, recyclerConsumer);
        }
        else {
            ManagedHighlighterRecycler.runWithRecycler(myHighlightingSession, "GHP", recyclerConsumer);
        }
    }

    private boolean isWholeFileHighlighting() {
        return myUpdateAll && myRestrictRange.equalsToRange(0, getDocument().getTextLength());
    }

    @Override
    @RequiredUIAccess
    protected void applyInformationWithProgress() {
        getFile().putUserData(HAS_ERROR_ELEMENT, myHasErrorElement);

        if (myUpdateAll) {
            reportErrorsToWolf();
        }
    }

    @Override
    
    public List<HighlightInfo> getInfos() {
        synchronized (myHighlights) {
            return new ArrayList<>(myHighlights);
        }
    }

    @RequiredReadAction
    private boolean collectHighlights(
        List<? extends PsiElement> elements1,
        List<? extends PsiElement> elements2,
        List<HighlightVisitor> visitors,
        boolean forceHighlightParents,
        ResultSink resultSink
    ) {
        int chunkSize = Math.max(1, (elements1.size() + elements2.size()) / 100); // one percent precision is enough
        ProgressManager.checkCanceled();
        boolean[] visitorsSucceeded = {true};
        Runnable runHighlightVisitors = () -> visitorsSucceeded[0] = myHighlightVisitorRunner.runVisitors(getFile(), elements1, elements2, visitors,
            forceHighlightParents, chunkSize, myUpdateAll, () -> createInfoHolder(getFile()), resultSink);
        AnnotatorRunner annotatorRunner = myRunAnnotators ? new AnnotatorRunner(getFile(), new AnnotationSession(getFile()), myBatchMode) : null;
        if (annotatorRunner == null) {
            runHighlightVisitors.run();
            return visitorsSucceeded[0];
        }
        return annotatorRunner.runAnnotatorsAsync(getDocument(), elements1, elements2, runHighlightVisitors, resultSink) && visitorsSucceeded[0];
    }

    public static final int POST_UPDATE_ALL = 5;

    private static final AtomicInteger RESTART_REQUESTS = new AtomicInteger();

    @TestOnly
    public static boolean isRestartPending() {
        return RESTART_REQUESTS.get() > 0;
    }

    private static void cancelAndRestartDaemonLater(ProgressIndicator progress, Project project)
        throws ProcessCanceledException {
        RESTART_REQUESTS.incrementAndGet();
        progress.cancel();
        int delay = RESTART_DAEMON_RANDOM.nextInt(100);
        UIAccess uiAccess = project.getUIAccess();
        if (uiAccess.isValid()) {
            uiAccess.getScheduler().schedule(
                () -> {
                    RESTART_REQUESTS.decrementAndGet();
                    if (!project.isDisposed()) {
                        DaemonCodeAnalyzer.getInstance(project).restart();
                    }
                },
                delay,
                TimeUnit.MILLISECONDS
            );
        }
        else {
            RESTART_REQUESTS.decrementAndGet();
        }
        throw new ProcessCanceledException();
    }

    private boolean forceHighlightParents() {
        return myProject.getApplication().getExtensionPoint(HighlightRangeExtension.class)
            .anyMatchSafe(extension -> extension.isForceHighlightParents(getFile()));
    }

    
    protected HighlightInfoHolder createInfoHolder(PsiFile file) {
        List<HighlightInfoFilter> filters = HighlightInfoFilter.EXTENSION_POINT_NAME.getExtensionList();
        EditorColorsScheme actualScheme =
            getColorsScheme() == null ? EditorColorsManager.getInstance().getGlobalScheme() : getColorsScheme();
        return new HighlightInfoHolder(file, filters) {
            @Override
            public TextAttributesScheme getColorsScheme() {
                return actualScheme;
            }

            @Override
            public boolean add(@Nullable HighlightInfo info) {
                boolean added;
                synchronized (this) {
                    added = super.add(info);
                }
                if (info != null && added && info.getSeverity() == HighlightSeverity.ERROR) {
                    myErrorFound = true;
                }
                return added;
            }

        };
    }

    public static void highlightTodos(
        PsiFile file,
        CharSequence text,
        int startOffset,
        int endOffset,
        ProperTextRange priorityRange,
        Collection<? super HighlightInfoImpl> insideResult,
        Collection<? super HighlightInfoImpl> outsideResult
    ) {
        PsiTodoSearchHelper helper = PsiTodoSearchHelper.getInstance(file.getProject());
        if (!shouldHighlightTodos(helper, file)) {
            return;
        }
        TodoItem[] todoItems = helper.findTodoItems(file, startOffset, endOffset);
        if (todoItems.length == 0) {
            return;
        }

        for (TodoItem todoItem : todoItems) {
            ProgressManager.checkCanceled();

            TextRange textRange = todoItem.getTextRange();
            List<TextRange> additionalRanges = todoItem.getAdditionalTextRanges();

            StringJoiner joiner = new StringJoiner("\n");
            JBIterable.of(textRange)
                .append(additionalRanges)
                .forEach(range -> joiner.add(text.subSequence(range.getStartOffset(), range.getEndOffset())));
            LocalizeValue description = LocalizeValue.of(joiner.toString());
            LocalizeValue tooltip = description.map(
                s -> XmlStringUtil.escapeText(StringUtil.shortenPathWithEllipsis(s, 1024)).replace("\n", "<br/>")
            );

            TextAttributes attributes = TodoAttributesUtil.getTextAttributes(todoItem.getPattern().getAttributes());
            addTodoItem(startOffset, endOffset, priorityRange, insideResult, outsideResult, attributes, description, tooltip, textRange);
            if (!additionalRanges.isEmpty()) {
                TextAttributes attributesForAdditionalLines = attributes.clone();
                attributesForAdditionalLines.setErrorStripeColor(null);
                for (TextRange range : additionalRanges) {
                    addTodoItem(
                        startOffset,
                        endOffset,
                        priorityRange,
                        insideResult,
                        outsideResult,
                        attributesForAdditionalLines,
                        description,
                        tooltip,
                        range
                    );
                }
            }
        }
    }

    private static void addTodoItem(
        int restrictStartOffset,
        int restrictEndOffset,
        ProperTextRange priorityRange,
        Collection<? super HighlightInfoImpl> insideResult,
        Collection<? super HighlightInfoImpl> outsideResult,
        TextAttributes attributes,
        LocalizeValue description,
        LocalizeValue tooltip,
        TextRange range
    ) {
        if (range.getStartOffset() >= restrictEndOffset || range.getEndOffset() <= restrictStartOffset) {
            return;
        }
        HighlightInfoImpl info = (HighlightInfoImpl) HighlightInfoImpl.newHighlightInfo(HighlightInfoType.TODO)
            .range(range)
            .textAttributes(attributes)
            .description(description)
            .escapedToolTip(tooltip)
            .createUnconditionally();
        Collection<? super HighlightInfoImpl> result =
            priorityRange.containsRange(info.getStartOffset(), info.getEndOffset()) ? insideResult : outsideResult;
        result.add(info);
    }

    private static boolean shouldHighlightTodos(PsiTodoSearchHelper helper, PsiFile file) {
        return helper.shouldHighlightInEditor(file);
    }

    @RequiredReadAction
    private void reportErrorsToWolf() {
        if (!getFile().getViewProvider().isPhysical()) {
            return; // e.g. errors in evaluate expression
        }
        Project project = getFile().getProject();
        if (!PsiManager.getInstance(project).isInProject(getFile())) {
            return; // do not report problems in libraries
        }
        VirtualFile file = getFile().getVirtualFile();
        if (file == null) {
            return;
        }

        List<Problem> problems = convertToProblems(getInfos(), file, myHasErrorElement);
        WolfTheProblemSolver wolf = WolfTheProblemSolver.getInstance(project);

        boolean hasErrors = DaemonCodeAnalyzerInternal.hasErrors(project, getDocument());
        if (!hasErrors || isWholeFileHighlighting()) {
            wolf.reportProblems(file, problems);
        }
        else {
            wolf.weHaveGotProblems(file, problems);
        }
    }

    
    private static List<Problem> convertToProblems(
        Collection<? extends HighlightInfo> infos,
        VirtualFile file,
        boolean hasErrorElement
    ) {
        List<Problem> problems = new SmartList<>();
        for (HighlightInfo info : infos) {
            if (info.getSeverity() == HighlightSeverity.ERROR) {
                Problem problem = new ProblemImpl(file, (HighlightInfoImpl) info, hasErrorElement);
                problems.add(problem);
            }
        }
        return problems;
    }

    @Override
    public String toString() {
        return super.toString() + " updateAll=" + myUpdateAll + " range= " + myRestrictRange;
    }
}
