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
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.JobLauncher;
import consulo.application.util.function.Processors;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesScheme;
import consulo.component.ProcessCanceledException;
import consulo.document.Document;
import consulo.document.DocumentWindow;
import consulo.document.util.ProperTextRange;
import consulo.document.util.TextRange;
import consulo.language.editor.impl.highlight.HighlightInfoProcessor;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.internal.intention.IntentionActionDescriptor;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoFilter;
import consulo.language.editor.rawHighlight.HighlightInfoHolder;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.editor.rawHighlight.HighlightVisitor;
import consulo.language.editor.annotation.AnnotationSession;
import consulo.language.file.FileViewProvider;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.inject.InjectionBackgroundSuppressor;
import consulo.language.internal.InjectedHighlightTokenInfo;
import consulo.language.internal.InjectedLanguageManagerInternal;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Sets;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public class InjectedGeneralHighlightingPass extends ProgressableTextEditorHighlightingPass {
    private static final Logger LOG = Logger.getInstance(InjectedGeneralHighlightingPass.class);
    private static final String PRESENTABLE_NAME = "Injected fragments";

    private final boolean myUpdateAll;
    private final ProperTextRange myPriorityRange;
    private final EditorColorsScheme myGlobalScheme;
    private final List<HighlightInfo> myHighlights = new ArrayList<>(); // guarded by myHighlights
    private final boolean myRunAnnotators;
    private final boolean myBatchMode;
    private final boolean myRunVisitors;
    private final boolean myHighlightErrorElements;
    private final HighlightInfoUpdater myHighlightInfoUpdater;

    @RequiredReadAction
    InjectedGeneralHighlightingPass(
        Project project,
        PsiFile file,
        Document document,
        int startOffset,
        int endOffset,
        boolean updateAll,
        ProperTextRange priorityRange,
        @Nullable Editor editor,
        HighlightInfoUpdater highlightInfoUpdater
    ) {
        this(project, file, document, startOffset, endOffset, updateAll, priorityRange, editor, true, true, true, false, highlightInfoUpdater);
    }

    @RequiredReadAction
    public InjectedGeneralHighlightingPass(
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
        HighlightInfoUpdater highlightInfoUpdater
    ) {
        super(project, document, PRESENTABLE_NAME, file, editor, TextRange.create(startOffset, endOffset), true, HighlightInfoProcessor.getEmpty());
        myUpdateAll = updateAll;
        myPriorityRange = priorityRange;
        myGlobalScheme = editor != null ? editor.getColorsScheme() : EditorColorsManager.getInstance().getGlobalScheme();
        myRunAnnotators = runAnnotators;
        myBatchMode = batchMode;
        myRunVisitors = runVisitors;
        myHighlightErrorElements = highlightErrorElements;
        myHighlightInfoUpdater = highlightInfoUpdater;
    }

    @Override
    @RequiredReadAction
    protected void collectInformationWithProgress(ProgressIndicator progress) {
        if (!Registry.is("editor.injected.highlighting.enabled")) {
            return;
        }

        List<Divider.DividedElements> allDivided = new ArrayList<>();
        Divider.divideInsideAndOutsideAllRoots(myFile, myRestrictRange, myPriorityRange, GeneralHighlightingPass.SHOULD_HIGHLIGHT_FILTER, allDivided::add);

        List<PsiElement> allInsideElements =
            ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(allDivided, d -> d.inside));
        List<PsiElement> allOutsideElements =
            ContainerUtil.concat((List<List<PsiElement>>) ContainerUtil.map(allDivided, d -> d.outside));

        InjectedLanguageManagerInternal injectedLanguageManager =
            (InjectedLanguageManagerInternal) InjectedLanguageManager.getInstance(myProject);
        TextAttributes injectedAttributes = myGlobalScheme.getAttributes(EditorColors.INJECTED_LANGUAGE_FRAGMENT);
        Set<FileViewProvider> injected = Sets.newConcurrentHashSet();  // in case of concatenation, multiple hosts can return the same injected fragment. have to visit it only once
        ManagedHighlighterRecycler.runWithRecycler(myHighlightingSession, "IGHP", recycler -> {
            processInjectedPsiFiles(allInsideElements, allOutsideElements, injected, progress,
                (injectedPsi, places) ->
                    runAnnotatorsAndVisitorsOnInjectedPsi(injectedLanguageManager, injectedPsi, places, injectedAttributes, (toolId, psiElement, infos) -> {
                        myHighlightInfoUpdater.psiElementVisited(toolId, psiElement, infos, getDocument(), injectedPsi, myProject, myHighlightingSession, recycler);
                        if (!infos.isEmpty()) {
                            synchronized (myHighlights) {
                                myHighlights.addAll(infos);
                            }
                        }
                    })
            );
        });

        synchronized (myHighlights) {
            // injections were re-calculated, remove highlights stuck in highlightInfoUpdater from the previous invalid injection fragments
            myHighlightInfoUpdater.removeInfosForInjectedFilesOtherThan(myFile, myRestrictRange, myHighlightingSession, injected);
        }
    }

    @RequiredReadAction
    private void processInjectedPsiFiles(
        List<? extends PsiElement> elements1,
        List<? extends PsiElement> elements2,
        Set<? super FileViewProvider> visitedInjected,
        ProgressIndicator progress,
        PsiLanguageInjectionHost.InjectedPsiVisitor visitor
    ) {
        Application application = myProject.getApplication();
        application.assertReadAccessAllowed();

        InjectedLanguageManager injectedLanguageManager = InjectedLanguageManager.getInstance(myProject);
        List<DocumentWindow> cachedInjected = injectedLanguageManager.getCachedInjectedDocumentsInRange(myFile, myFile.getTextRange());
        Collection<PsiElement> hosts = new HashSet<>(elements1.size() + elements2.size() + cachedInjected.size());

        PsiDocumentManager psiDocumentManager = PsiDocumentManager.getInstance(myProject);
        //rehighlight all injected PSI regardless the range,
        //since change in one place can lead to invalidation of injected PSI in the (completely) other place.
        for (DocumentWindow documentRange : cachedInjected) {
            ProgressManager.checkCanceled();
            if (!documentRange.isValid()) {
                continue;
            }
            PsiFile psiFile = psiDocumentManager.getPsiFile(documentRange);
            if (psiFile == null) {
                continue;
            }
            PsiElement context = injectedLanguageManager.getInjectionHost(psiFile);
            if (context != null
                && context.isValid()
                && !psiFile.getProject().isDisposed()
                && (myUpdateAll || myRestrictRange.contains(context.getTextRange()))) { // consider strict if partial update
                hosts.add(context);
            }
        }

        Predicate<PsiElement> collectInjectableProcessor = Processors.cancelableCollectProcessor(hosts);
        ((InjectedLanguageManagerInternal) injectedLanguageManager).processInjectableElements(elements1, collectInjectableProcessor);
        ((InjectedLanguageManagerInternal) injectedLanguageManager).processInjectableElements(elements2, collectInjectableProcessor);

        // the most expensive process is running injectors for these hosts, comparing to highlighting the resulting injected fragments,
        // so instead of showing "highlighted 1% of injected fragments", show "ran injectors for 1% of hosts"
        setProgressLimit(hosts.size());

        if (!JobLauncher.getInstance().invokeConcurrentlyUnderProgress(new ArrayList<>(hosts), progress, element -> {
            application.assertReadAccessAllowed();
            try {
                injectedLanguageManager.enumerateEx(element, myFile, false, (injectedPsi, places) -> {
                    if (visitedInjected.add(injectedPsi.getViewProvider())) {
                        visitor.visit(injectedPsi, places);
                    }
                });
            }
            catch (ProcessCanceledException e) {
                throw e;
            }
            catch (Throwable e) {
                LOG.error(e);
            }
            advanceProgress(1);
            return true;
        })) {
            throw new ProcessCanceledException();
        }
    }

    private HighlightInfoHolder createInfoHolder(PsiFile injectedPsi) {
        List<HighlightInfoFilter> filters = HighlightInfoFilter.EXTENSION_POINT_NAME.getExtensionList();
        EditorColorsScheme actualScheme = getColorsScheme() == null ? EditorColorsManager.getInstance().getGlobalScheme() : getColorsScheme();
        return new HighlightInfoHolder(injectedPsi, filters) {
            @Override
            public TextAttributesScheme getColorsScheme() {
                return actualScheme;
            }
        };
    }

    @RequiredReadAction
    private void runAnnotatorsAndVisitorsOnInjectedPsi(
        InjectedLanguageManagerInternal injectedLanguageManager,
        PsiFile injectedPsi,
        List<? extends PsiLanguageInjectionHost.Shred> places,
        @Nullable TextAttributes injectedAttributes,
        ResultSink resultSink
    ) {
        DocumentWindow documentWindow = (DocumentWindow) PsiDocumentManager.getInstance(myProject).getCachedDocument(injectedPsi);
        if (documentWindow == null) {
            return;
        }
        highlightInjectedBackground(injectedPsi, places, injectedAttributes, resultSink);

        AnnotatorRunner annotatorRunner = myRunAnnotators ? new AnnotatorRunner(injectedPsi, new AnnotationSession(injectedPsi), myBatchMode) : null;
        Divider.divideInsideAndOutsideAllRoots(injectedPsi, injectedPsi.getTextRange(), injectedPsi.getTextRange(), GeneralHighlightingPass.SHOULD_HIGHLIGHT_FILTER, dividedElements -> {
            List<PsiElement> inside = dividedElements.inside;
            Runnable runHighlightVisitors = () -> {
                HighlightVisitorRunner highlightVisitorRunner = new HighlightVisitorRunner();
                List<HighlightVisitor> visitors = GeneralHighlightingPass.createHighlightVisitors(
                    myProject,
                    injectedPsi,
                    myGlobalScheme,
                    myRunVisitors,
                    myHighlightErrorElements
                );
                int chunkSize = Math.max(1, inside.size() / 100); // one percent precision is enough
                highlightVisitorRunner.runVisitors(injectedPsi, inside,
                    List.of(), visitors, false, chunkSize, true,
                    () -> createInfoHolder(injectedPsi), (toolId, psiElement, infos) -> {
                        // convert injected infos to host
                        List<HighlightInfo> hostInfos = new ArrayList<>();
                        for (HighlightInfo info : infos) {
                            hostInfos.addAll(createPatchedInfos((HighlightInfoImpl) info, injectedPsi, documentWindow, injectedLanguageManager));
                        }
                        resultSink.accept(toolId, psiElement, hostInfos);
                    });
                highlightInjectedSyntax(injectedLanguageManager, injectedPsi, places, resultSink);
            };
            if (annotatorRunner == null) {
                runHighlightVisitors.run();
            }
            else {
                annotatorRunner.runAnnotatorsAsync(documentWindow, inside, List.of(), runHighlightVisitors, resultSink);
            }
        });
    }

    private static void highlightInjectedBackground(
        PsiFile injectedPsi,
        List<? extends PsiLanguageInjectionHost.Shred> places,
        @Nullable TextAttributes injectedAttributes,
        ResultSink resultSink
    ) {
        boolean addTooltips = places.size() < 100;
        List<HighlightInfo> result = new ArrayList<>(places.size());
        for (PsiLanguageInjectionHost.Shred place : places) {
            PsiLanguageInjectionHost host = place.getHost();
            if (host == null) {
                continue;
            }
            TextRange textRange = place.getRangeInsideHost().shiftRight(host.getTextRange().getStartOffset());
            if (textRange.isEmpty()) {
                continue;
            }
            HighlightInfoImpl.Builder builder = HighlightInfoImpl.newHighlightInfo(HighlightInfoType.INJECTED_LANGUAGE_BACKGROUND).range(textRange);
            if (injectedAttributes != null && InjectionBackgroundSuppressor.isHighlightInjectionBackground(host)) {
                builder.textAttributes(injectedAttributes);
            }
            if (addTooltips) {
                String desc = injectedPsi.getLanguage().getDisplayName() + ": " + injectedPsi.getText();
                builder.unescapedToolTip(desc);
            }
            HighlightInfoImpl info = (HighlightInfoImpl) builder.createUnconditionally();
            info.setFromInjection(true);
            info.toolId = HighlightInfoUpdaterImpl.INJECTION_BACKGROUND_TOOL_ID;
            info.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
            result.add(info);
        }
        resultSink.accept(HighlightInfoUpdaterImpl.INJECTION_BACKGROUND_TOOL_ID, injectedPsi, result);
    }

    static List<HighlightInfo> createPatchedInfos(
        HighlightInfoImpl info,
        PsiFile injectedPsi,
        DocumentWindow documentWindow,
        InjectedLanguageManager injectedLanguageManager
    ) {
        ProperTextRange infoRange = new ProperTextRange(info.getStartOffset(), info.getEndOffset());
        List<TextRange> editables = injectedLanguageManager.intersectWithAllEditableFragments(injectedPsi, infoRange);
        List<HighlightInfo> result = new ArrayList<>(editables.size());
        for (TextRange editable : editables) {
            TextRange hostRange = documentWindow.injectedToHost(editable);

            boolean isAfterEndOfLine = info.isAfterEndOfLine();
            if (isAfterEndOfLine) {
                // convert injected afterEndOfLine to either host's afterEndOfLine or not-afterEndOfLine highlight of the injected fragment boundary
                int hostEndOffset = hostRange.getEndOffset();
                int lineNumber = documentWindow.getDelegate().getLineNumber(hostEndOffset);
                int hostLineEndOffset = documentWindow.getDelegate().getLineEndOffset(lineNumber);
                if (hostEndOffset < hostLineEndOffset) {
                    // convert to non-afterEndOfLine
                    isAfterEndOfLine = false;
                    hostRange = new ProperTextRange(hostRange.getStartOffset(), hostEndOffset + 1);
                }
            }

            HighlightInfoImpl patched = new HighlightInfoImpl(
                info.myForcedTextAttributes,
                info.myForcedTextAttributesKey,
                info.getType(),
                hostRange.getStartOffset(),
                hostRange.getEndOffset(),
                info.getDescription(),
                info.getToolTip(),
                info.getSeverity(),
                isAfterEndOfLine,
                null,
                false,
                0,
                info.getProblemGroup(),
                info.getInspectionToolId(),
                info.getGutterIconRenderer(),
                info.getGroup()
            );
            patched.setHint(info.hasHint());

            if (info.myQuickFixActionRanges != null) {
                for (Pair<IntentionActionDescriptor, TextRange> pair : info.myQuickFixActionRanges) {
                    TextRange quickfixTextRange = pair.getSecond();
                    List<TextRange> editableQF = injectedLanguageManager.intersectWithAllEditableFragments(injectedPsi, quickfixTextRange);
                    for (TextRange editableRange : editableQF) {
                        IntentionActionDescriptor descriptor = pair.getFirst();
                        if (patched.myQuickFixActionRanges == null) {
                            patched.myQuickFixActionRanges = new ArrayList<>();
                        }
                        TextRange hostEditableRange = documentWindow.injectedToHost(editableRange);
                        patched.myQuickFixActionRanges.add(Pair.create(descriptor, hostEditableRange));
                    }
                }
            }
            patched.setFromInjection(true);
            patched.toolId = info.toolId;
            result.add(patched);
        }
        return result;
    }

    @RequiredReadAction
    private void highlightInjectedSyntax(
        InjectedLanguageManagerInternal injectedLanguageManager,
        PsiFile injectedPsi,
        List<? extends PsiLanguageInjectionHost.Shred> places,
        ResultSink resultSink
    ) {
        List<HighlightInfo> result = new ArrayList<>(places.size() * 2);
        List<InjectedHighlightTokenInfo> tokens = injectedLanguageManager.getHighlightTokens(injectedPsi);
        if (tokens != null) {
            int shredIndex = -1;
            int injectionHostTextRangeStart = -1;
            for (InjectedHighlightTokenInfo token : tokens) {
                ProgressManager.checkCanceled();
                TextRange range = token.rangeInsideInjectionHost;
                if (range.getLength() == 0) {
                    continue;
                }
                if (shredIndex != token.shredIndex) {
                    shredIndex = token.shredIndex;
                    PsiLanguageInjectionHost host = places.get(shredIndex).getHost();
                    if (host == null) {
                        break;
                    }
                    injectionHostTextRangeStart = host.getTextRange().getStartOffset();
                }
                TextRange hostRange = range.shiftRight(injectionHostTextRangeStart);
                result.addAll(InjectedLanguageFragmentSyntaxUtil.addSyntaxInjectedFragmentInfo(myGlobalScheme, hostRange, token.attributes, HighlightInfoUpdaterImpl.INJECTION_SYNTAX_TOOL_ID));
            }
        }
        resultSink.accept(HighlightInfoUpdaterImpl.INJECTION_SYNTAX_TOOL_ID, injectedPsi, result);
    }

    @Override
    public List<HighlightInfo> getInfos() {
        synchronized (myHighlights) {
            return new ArrayList<>(myHighlights);
        }
    }

    @Override
    @RequiredUIAccess
    protected void applyInformationWithProgress() {
    }
}
