/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.editor.impl.inspection;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.JobLauncher;
import consulo.component.ProcessCanceledException;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.editor.highlight.HighlightingLevelManager;
import consulo.language.editor.impl.inspection.reference.RefManagerImpl;
import consulo.language.editor.impl.internal.highlight.Divider;
import consulo.language.editor.impl.internal.inspection.ProblemsHolderImpl;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.reference.RefVisitor;
import consulo.language.editor.inspection.scheme.GlobalInspectionToolWrapper;
import consulo.language.editor.inspection.scheme.InspectionManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.inspection.scheme.LocalInspectionToolWrapper;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.file.FileViewProvider;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiElementVisitor;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.language.psi.PsiRecursiveElementVisitor;
import consulo.language.psi.PsiRecursiveVisitor;
import consulo.logging.Logger;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Sets;
import consulo.util.collection.SmartHashSet;
import consulo.util.lang.Pair;
import consulo.util.lang.function.Predicates;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

public class InspectionEngine {
    private static final Logger LOG = Logger.getInstance(InspectionEngine.class);
    private static final Set<Class<? extends LocalInspectionTool>> RECURSIVE_VISITOR_TOOL_CLASSES = Sets.newConcurrentHashSet();

    /**
     * @param tool
     * @param holder
     * @param isOnTheFly
     * @param session
     * @param elements
     * @param elementDialectIds
     * @param dialectIdsSpecifiedForTool null means all accepted
     * @return
     */
    @RequiredReadAction
    public static PsiElementVisitor createVisitorAndAcceptElements(
        LocalInspectionTool tool,
        ProblemsHolder holder,
        boolean isOnTheFly,
        LocalInspectionToolSession session,
        List<PsiElement> elements,
        Set<String> elementDialectIds,
        @Nullable Set<String> dialectIdsSpecifiedForTool,
        Object stateObject
    ) {
        PsiElementVisitor visitor = createVisitor(tool, holder, isOnTheFly, session, stateObject);
        if (visitor == PsiElementVisitor.EMPTY_VISITOR) {
            return visitor;
        }
        acceptElements(elements, visitor, elementDialectIds, dialectIdsSpecifiedForTool);
        return visitor;
    }

    /**
     * Builds the tool's visitor and starts the inspection, or returns {@link PsiElementVisitor#EMPTY_VISITOR} when the tool is not available for the file.
     */
    public static PsiElementVisitor createVisitor(
        LocalInspectionTool tool,
        ProblemsHolder holder,
        boolean isOnTheFly,
        LocalInspectionToolSession session,
        Object stateObject
    ) {
        if (!tool.isAvailableForFile(holder.getFile())) {
            return PsiElementVisitor.EMPTY_VISITOR;
        }

        PsiElementVisitor visitor = tool.buildVisitor(holder, isOnTheFly, session, stateObject);
        //noinspection ConstantConditions
        if (visitor == null) {
            LOG.error("Tool " + tool + " (" + tool.getClass() + ") must not return null from the buildVisitor() method");
        }
        else if (visitor instanceof PsiRecursiveVisitor && RECURSIVE_VISITOR_TOOL_CLASSES.add(tool.getClass())) {
            LOG.error("The visitor returned from LocalInspectionTool.buildVisitor() must not be recursive: " + tool);
        }

        tool.inspectionStarted(session, isOnTheFly, stateObject);
        return visitor;
    }

    public static boolean isApplicableByDialect(Set<String> elementDialectIds, @Nullable Set<String> dialectIdsSpecifiedForTool) {
        return dialectIdsSpecifiedForTool == null || intersect(elementDialectIds, dialectIdsSpecifiedForTool);
    }

    /**
     * @param elements
     * @param elementVisitor
     * @param elementDialectIds
     * @param dialectIdsSpecifiedForTool null means all accepted
     */
    public static void acceptElements(
        List<PsiElement> elements,
        PsiElementVisitor elementVisitor,
        Set<String> elementDialectIds,
        @Nullable Set<String> dialectIdsSpecifiedForTool
    ) {
        if (!isApplicableByDialect(elementDialectIds, dialectIdsSpecifiedForTool)) {
            return;
        }
        //noinspection ForLoopReplaceableByForEach
        for (int i = 0, elementsSize = elements.size(); i < elementsSize; i++) {
            PsiElement element = elements.get(i);
            element.accept(elementVisitor);
            ProgressManager.checkCanceled();
        }
    }

    private static boolean intersect(Set<String> ids1, Set<String> ids2) {
        if (ids1.size() > ids2.size()) {
            return intersect(ids2, ids1);
        }
        for (String id : ids1) {
            if (ids2.contains(id)) {
                return true;
            }
        }
        return false;
    }

    @RequiredReadAction
    public static List<ProblemDescriptor> inspect(
        List<LocalInspectionToolWrapper> toolWrappers,
        PsiFile file,
        InspectionManager iManager,
        boolean isOnTheFly,
        boolean failFastOnAcquireReadAction,
        ProgressIndicator indicator
    ) {
        Map<String, List<ProblemDescriptor>> problemDescriptors =
            inspectEx(toolWrappers, file, iManager, isOnTheFly, failFastOnAcquireReadAction, indicator);

        List<ProblemDescriptor> result = new ArrayList<>();
        for (List<ProblemDescriptor> group : problemDescriptors.values()) {
            result.addAll(group);
        }
        return result;
    }

    // public for Upsource
    // returns map (toolName -> problem descriptors)
    @RequiredReadAction
    public static Map<String, List<ProblemDescriptor>> inspectEx(
        List<LocalInspectionToolWrapper> toolWrappers,
        PsiFile file,
        InspectionManager iManager,
        boolean isOnTheFly,
        boolean failFastOnAcquireReadAction,
        ProgressIndicator indicator
    ) {
        Map<LocalInspectionToolWrapper, List<ProblemDescriptor>> map = inspectEx(
            toolWrappers,
            file,
            file.getTextRange(),
            file.getTextRange(),
            isOnTheFly,
            false,
            true,
            indicator,
            (toolWrapper, descriptor) -> true
        );

        Map<String, List<ProblemDescriptor>> result = new HashMap<>();
        for (Entry<LocalInspectionToolWrapper, List<ProblemDescriptor>> entry : map.entrySet()) {
            result.put(entry.getKey().getShortName(), entry.getValue());
        }
        return result;
    }

    // returns map (tool -> problem descriptors)
    @RequiredReadAction
    public static Map<LocalInspectionToolWrapper, List<ProblemDescriptor>> inspectEx(
        List<LocalInspectionToolWrapper> toolWrappers,
        PsiFile psiFile,
        TextRange restrictRange,
        TextRange priorityRange,
        boolean isOnTheFly,
        boolean inspectInjectedPsi,
        boolean ignoreSuppressedElements,
        ProgressIndicator indicator,
        // when returned true -> add to the holder, false -> do not add to the holder
        BiPredicate<? super LocalInspectionToolWrapper, ? super ProblemDescriptor> foundDescriptorCallback
    ) {
        if (toolWrappers.isEmpty()) {
            return Collections.emptyMap();
        }

        List<Divider.DividedElements> allDivided = new ArrayList<>();
        Divider.divideInsideAndOutsideAllRoots(psiFile, restrictRange, priorityRange, Predicates.alwaysTrue(), allDivided::add);

        List<PsiElement> elements = ContainerUtil.concat(
            (List<List<PsiElement>>)ContainerUtil.map(allDivided, d -> ContainerUtil.concat(d.inside, d.outside, d.parents)));

        Map<LocalInspectionToolWrapper, List<ProblemDescriptor>> map = inspectElements(
            toolWrappers,
            psiFile,
            restrictRange,
            ignoreSuppressedElements,
            isOnTheFly,
            indicator,
            elements,
            foundDescriptorCallback
        );
        if (inspectInjectedPsi) {
            InjectedLanguageManager injectedLanguageManager = InjectedLanguageManager.getInstance(psiFile.getProject());
            Set<Pair<PsiFile, PsiElement>> injectedFiles = new HashSet<>();
            for (PsiElement element : elements) {
                if (element instanceof PsiLanguageInjectionHost) {
                    List<Pair<PsiElement, TextRange>> files = injectedLanguageManager.getInjectedPsiFiles(element);
                    if (files != null) {
                        for (Pair<PsiElement, TextRange> pair : files) {
                            PsiFile injectedFile = (PsiFile)pair.getFirst();
                            injectedFiles.add(Pair.create(injectedFile, element));
                        }
                    }
                }
            }
            if (!JobLauncher.getInstance().invokeConcurrentlyUnderProgress(new ArrayList<>(injectedFiles), indicator, pair -> {
                PsiFile injectedFile = pair.getFirst();
                PsiElement host = pair.getSecond();
                List<PsiElement> injectedElements = new ArrayList<>();
                Set<String> injectedDialects = new HashSet<>();
                getAllElementsAndDialectsFrom(injectedFile, injectedElements, injectedDialects);
                Map<LocalInspectionToolWrapper, List<ProblemDescriptor>> result = inspectElements(
                    toolWrappers,
                    injectedFile,
                    injectedFile.getTextRange(),
                    isOnTheFly,
                    indicator,
                    ignoreSuppressedElements,
                    injectedElements,
                    injectedDialects,
                    foundDescriptorCallback
                );
                for (Entry<LocalInspectionToolWrapper, List<ProblemDescriptor>> entry : result.entrySet()) {
                    LocalInspectionToolWrapper toolWrapper = entry.getKey();
                    List<ProblemDescriptor> descriptors = entry.getValue();
                    List<ProblemDescriptor> filtered = ignoreSuppressedElements
                        ? ContainerUtil.filter(descriptors, descriptor -> !toolWrapper.getTool().isSuppressedFor(host))
                        : descriptors;
                    // in case two injected fragments contain result of the same inspection, concatenate them
                    // assume map is ConcurrentHashMap here, otherwise synchronization would be needed
                    map.merge(toolWrapper, filtered, (oldList, newList) -> ContainerUtil.concat(oldList, newList));
                }
                return true;
            })) {
                throw new ProcessCanceledException();
            }
        }

        return map;
    }

    @RequiredReadAction
    private static void getAllElementsAndDialectsFrom(PsiFile psiFile, List<? super PsiElement> outElements, Set<? super String> outDialects) {
        FileViewProvider viewProvider = psiFile.getViewProvider();
        // we hope that injected file here is small enough for PsiRecursiveElementVisitor
        PsiElementVisitor visitor = new PsiRecursiveElementVisitor() {
            @Override
            public void visitElement(PsiElement element) {
                ProgressManager.checkCanceled();
                PsiElement child = element.getFirstChild();
                while (child != null) {
                    outElements.add(child);
                    child.accept(this);
                    appendDialects(child, outDialects);
                    child = child.getNextSibling();
                }
            }
        };
        for (Language language : viewProvider.getLanguages()) {
            PsiFile psiRoot = viewProvider.getPsi(language);
            if (psiRoot == null || !HighlightingLevelManager.getInstance(psiFile.getProject()).shouldInspect(psiRoot)) {
                continue;
            }
            outElements.add(psiRoot);
            psiRoot.accept(visitor);
            appendDialects(psiRoot, outDialects);
        }
    }

    @RequiredReadAction
    private static void appendDialects(PsiElement element, Set<? super String> outDialectIds) {
        outDialectIds.add(element.getLanguage().getID());
    }

    // returns map tool -> list of descriptors found
    @RequiredReadAction
    public static Map<LocalInspectionToolWrapper, List<ProblemDescriptor>> inspectElements(
        List<LocalInspectionToolWrapper> toolWrappers,
        PsiFile psiFile,
        TextRange restrictRange,
        boolean ignoreSuppressedElements,
        boolean isOnTheFly,
        ProgressIndicator indicator,
        List<PsiElement> elements,
        // when returned true -> add to the holder, false -> do not add to the holder
        BiPredicate<? super LocalInspectionToolWrapper, ? super ProblemDescriptor> foundDescriptorCallback
    ) {
        return inspectElements(
            toolWrappers,
            psiFile,
            restrictRange,
            isOnTheFly,
            indicator,
            ignoreSuppressedElements,
            elements,
            calcElementDialectIds(elements),
            foundDescriptorCallback
        );
    }

    private static final Set<String> ourToolsWithInformationProblems = Sets.newConcurrentHashSet();

    private static boolean warnAboutInformationLevelInBatchMode(
        ProblemHighlightType highlightType,
        LocalInspectionToolWrapper toolWrapper,
        PsiFile psiFile
    ) {
        if (highlightType == ProblemHighlightType.INFORMATION) {
            String shortName = toolWrapper.getShortName();
            if (ourToolsWithInformationProblems.add(shortName)) {
                String message = "Tool #" + shortName + " (" + toolWrapper.getTool().getClass() + ")" +
                    " registers 'INFORMATION'-level problem in batch mode on " + psiFile + ". " +
                    "Warnings of the 'INFORMATION' level are invisible in the editor and should not become visible in batch mode. " +
                    "Moreover, since 'INFORMATION'-level fixes act more like intention actions, they could e.g. change semantics and " +
                    "thus should not be suggested for batch transformations";
                LOG.warn(message);
            }
            return true;
        }
        return false;
    }

    @RequiredReadAction
    private static Map<LocalInspectionToolWrapper, List<ProblemDescriptor>> inspectElements(
        List<LocalInspectionToolWrapper> toolWrappers,
        PsiFile psiFile,
        TextRange restrictRange,
        boolean isOnTheFly,
        ProgressIndicator indicator,
        boolean ignoreSuppressedElements,
        List<PsiElement> elements,
        Set<String> elementDialectIds,
        // when returned true -> add to the holder, false -> do not add to the holder
        BiPredicate<? super LocalInspectionToolWrapper, ? super ProblemDescriptor> foundDescriptorCallback
    ) {
        Map<LocalInspectionToolWrapper, List<ProblemDescriptor>> resultDescriptors = new ConcurrentHashMap<>();
        LocalInspectionToolSession session =
            new LocalInspectionToolSession(psiFile, restrictRange.getStartOffset(), restrictRange.getEndOffset());
        InspectionManager inspectionManager = InspectionManager.getInstance(psiFile.getProject());

        Map<LocalInspectionToolWrapper, Set<String>> toolToSpecifiedDialectIds = getToolsToSpecifiedLanguages(toolWrappers);
        List<Entry<LocalInspectionToolWrapper, Set<String>>> entries = new ArrayList<>(toolToSpecifiedDialectIds.entrySet());
        @RequiredReadAction
        Predicate<Entry<LocalInspectionToolWrapper, Set<String>>> processor = entry -> {
            LocalInspectionToolWrapper toolWrapper = entry.getKey();
            ProblemsHolderImpl holder = new ProblemsHolderImpl(inspectionManager, psiFile, isOnTheFly) {
                @Override
                public void registerProblem(ProblemDescriptor descriptor) {
                    if (!isOnTheFly && warnAboutInformationLevelInBatchMode(descriptor.getHighlightType(), toolWrapper, psiFile)) {
                        return;
                    }

                    if (foundDescriptorCallback.test(toolWrapper, descriptor)) {
                        super.registerProblem(descriptor);
                    }
                }
            };
            LocalInspectionTool tool = toolWrapper.getTool();
            Object toolState = toolWrapper.getToolState().getState();

            PsiElementVisitor visitor = createVisitorAndAcceptElements(
                tool,
                holder,
                isOnTheFly,
                session,
                elements,
                elementDialectIds,
                entry.getValue(),
                toolState
            );
            // if inspection returned an empty visitor, then it should be skipped
            if (visitor != PsiElementVisitor.EMPTY_VISITOR) {
                tool.inspectionFinished(session, holder, toolState);
            }

            if (holder.hasResults()) {
                for (ProblemDescriptor descriptor : holder.getResults()) {
                    PsiElement element = descriptor.getPsiElement();
                    if (element == null || !ignoreSuppressedElements || !SuppressionUtil.inspectionResultSuppressed(element, tool)) {
                        resultDescriptors.computeIfAbsent(toolWrapper, x -> new ArrayList<>()).add(descriptor);
                    }
                }
            }

            return true;
        };
        JobLauncher.getInstance().invokeConcurrentlyUnderProgress(entries, indicator, processor);

        return resultDescriptors;
    }

    @RequiredReadAction
    public static List<ProblemDescriptor> runInspectionOnFile(
        PsiFile file,
        InspectionToolWrapper toolWrapper,
        GlobalInspectionContext inspectionContext
    ) {
        InspectionManager inspectionManager = InspectionManager.getInstance(file.getProject());
        toolWrapper.initialize(inspectionContext);
        RefManagerImpl refManager = (RefManagerImpl)inspectionContext.getRefManager();
        refManager.inspectionReadActionStarted();
        try {
            if (toolWrapper instanceof LocalInspectionToolWrapper localInspectionToolWrapper) {
                return inspect(
                    Collections.singletonList(localInspectionToolWrapper),
                    file,
                    inspectionManager,
                    false,
                    false,
                    new EmptyProgressIndicator()
                );
            }
            if (toolWrapper instanceof GlobalInspectionToolWrapper globalInspectionToolWrapper) {
                GlobalInspectionTool globalTool = globalInspectionToolWrapper.getTool();
                Object state = globalInspectionToolWrapper.getToolState().getState();

                List<ProblemDescriptor> descriptors = new ArrayList<>();
                if (globalTool instanceof GlobalSimpleInspectionTool simpleTool) {
                    ProblemsHolderImpl problemsHolder = new ProblemsHolderImpl(inspectionManager, file, false);
                    ProblemDescriptionsProcessor collectProcessor = new ProblemDescriptionsProcessor() {
                        @Override
                        public @Nullable CommonProblemDescriptor[] getDescriptions(RefEntity refEntity) {
                            return descriptors.toArray(new CommonProblemDescriptor[descriptors.size()]);
                        }

                        @Override
                        public void ignoreElement(RefEntity refEntity) {
                            throw new RuntimeException();
                        }

                        @Override
                        @RequiredReadAction
                        public void addProblemElement(
                            @Nullable RefEntity refEntity,
                            CommonProblemDescriptor... commonProblemDescriptors
                        ) {
                            if (refEntity instanceof RefElement refElement) {
                                convertToProblemDescriptors(refElement.getPsiElement(), commonProblemDescriptors, descriptors);
                            }
                        }

                        @Override
                        public RefEntity getElement(CommonProblemDescriptor descriptor) {
                            throw new RuntimeException();
                        }
                    };
                    simpleTool.checkFile(file, inspectionManager, problemsHolder, inspectionContext, collectProcessor, state);
                    return descriptors;
                }
                RefElement fileRef = refManager.getReference(file);
                AnalysisScope scope = new AnalysisScope(file);
                assert fileRef != null;
                fileRef.accept(new RefVisitor() {
                    @Override
                    @RequiredReadAction
                    public void visitElement(RefEntity elem) {
                        CommonProblemDescriptor[] elemDescriptors = globalTool.checkElement(
                            elem,
                            scope,
                            inspectionManager,
                            inspectionContext,
                            globalInspectionToolWrapper.getState()
                        );
                        if (elemDescriptors != null) {
                            convertToProblemDescriptors(file, elemDescriptors, descriptors);
                        }

                        for (RefEntity child : elem.getChildren()) {
                            child.accept(this);
                        }
                    }
                });
                return descriptors;
            }
        }
        finally {
            refManager.inspectionReadActionFinished();
            toolWrapper.cleanup(file.getProject());
            inspectionContext.cleanup();
        }
        return Collections.emptyList();
    }

    @RequiredReadAction
    private static void convertToProblemDescriptors(
        PsiElement element,
        CommonProblemDescriptor[] commonProblemDescriptors,
        List<ProblemDescriptor> descriptors
    ) {
        for (CommonProblemDescriptor common : commonProblemDescriptors) {
            if (common instanceof ProblemDescriptor) {
                descriptors.add((ProblemDescriptor)common);
            }
            else {
                ProblemDescriptorBase base = new ProblemDescriptorBase(
                    element,
                    element,
                    common.getDescriptionTemplate(),
                    common.getFixes() == null ? QuickFix.EMPTY_ARRAY : common.getFixes(),
                    ProblemHighlightType.GENERIC_ERROR_OR_WARNING,
                    false,
                    null,
                    false,
                    false
                );
                descriptors.add(base);
            }
        }
    }

    // returns map tool -> set of languages and dialects for that tool specified in plugin.xml
    public static Map<LocalInspectionToolWrapper, Set<String>> getToolsToSpecifiedLanguages(List<LocalInspectionToolWrapper> toolWrappers) {
        Map<LocalInspectionToolWrapper, Set<String>> toolToLanguages = new HashMap<>();
        for (LocalInspectionToolWrapper wrapper : toolWrappers) {
            ProgressManager.checkCanceled();
            Set<String> specifiedLangIds = getDialectIdsSpecifiedForTool(wrapper);
            toolToLanguages.put(wrapper, specifiedLangIds);
        }
        return toolToLanguages;
    }

    /**
     * @param wrapper
     * @return null means not specified
     */
    public static @Nullable Set<String> getDialectIdsSpecifiedForTool(LocalInspectionToolWrapper wrapper) {
        Language language = wrapper.getLanguage();
        if (language == null) {
            return null;
        }
        return Set.of(language.getID());
    }

    @RequiredReadAction
    public static Set<String> calcElementDialectIds(List<PsiElement> inside, List<PsiElement> outside) {
        Set<String> dialectIds = new SmartHashSet<>();
        Set<Language> processedLanguages = new SmartHashSet<>();
        addDialects(inside, processedLanguages, dialectIds);
        addDialects(outside, processedLanguages, dialectIds);
        return dialectIds;
    }

    @RequiredReadAction
    public static Set<String> calcElementDialectIds(List<PsiElement> elements) {
        Set<String> dialectIds = new SmartHashSet<>();
        Set<Language> processedLanguages = new SmartHashSet<>();
        addDialects(elements, processedLanguages, dialectIds);
        return dialectIds;
    }

    @RequiredReadAction
    private static void addDialects(
        List<PsiElement> elements,
        Set<Language> processedLanguages,
        Set<String> dialectIds
    ) {
        for (PsiElement element : elements) {
            Language language = element.getLanguage();
            dialectIds.add(language.getID());
        }
    }
}
