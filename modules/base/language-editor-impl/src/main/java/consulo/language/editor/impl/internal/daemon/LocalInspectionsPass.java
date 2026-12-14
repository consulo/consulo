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
package consulo.language.editor.impl.internal.daemon;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.internal.ApplicationEx;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.JobLauncher;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.component.ProcessCanceledException;
import consulo.document.Document;
import consulo.document.DocumentWindow;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.language.editor.impl.inspection.InspectionEngine;
import consulo.language.editor.impl.inspection.ProblemDescriptorImpl;
import consulo.language.Language;
import consulo.language.editor.Pass;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.highlight.HighlightingLevelManager;
import consulo.language.editor.impl.highlight.HighlightInfoProcessor;
import consulo.language.editor.impl.internal.highlight.Divider;
import consulo.language.editor.impl.internal.highlight.HighlightInfoUpdater;
import consulo.language.editor.impl.internal.highlight.HighlightInfoUpdaterImpl;
import consulo.language.editor.impl.internal.highlight.ManagedHighlighterRecycler;
import consulo.language.editor.impl.internal.highlight.ProgressableTextEditorHighlightingPass;
import consulo.language.editor.impl.internal.highlight.UpdateHighlightersUtilImpl;
import consulo.language.editor.impl.internal.inspection.InspectionProjectProfileManager;
import consulo.language.editor.impl.internal.inspection.ProblemsHolderImpl;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.impl.internal.rawHighlight.SeverityRegistrarImpl;
import consulo.language.editor.impl.inspection.LocalDescriptorsUtil;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.scheme.*;
import consulo.language.editor.intention.*;
import consulo.language.editor.localize.DaemonLocalize;
import consulo.language.editor.rawHighlight.*;
import consulo.language.file.FileViewProvider;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.*;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.KeymapManager;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.style.StyleManager;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Maps;
import consulo.util.lang.Pair;
import consulo.util.lang.xml.XmlStringUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * @author max
 */
public class LocalInspectionsPass extends ProgressableTextEditorHighlightingPass {
    private static final Logger LOG = Logger.getInstance(LocalInspectionsPass.class);
    public static final TextRange EMPTY_PRIORITY_RANGE = TextRange.EMPTY_RANGE;
    private final TextRange myPriorityRange;
    private final boolean myIgnoreSuppressed;
    private static final String PRESENTABLE_NAME = DaemonLocalize.passInspection().get();
    private volatile List<HighlightInfo> myInfos = Collections.emptyList();
    private final String myShortcutText;
    private final SeverityRegistrarImpl mySeverityRegistrar;
    private final InspectionProfileWrapper myProfileWrapper;
    private final HighlightInfoUpdater myHighlightInfoUpdater;

    public LocalInspectionsPass(
        PsiFile file,
        @Nullable Document document,
        int startOffset,
        int endOffset,
        TextRange priorityRange,
        boolean ignoreSuppressed,
        HighlightInfoProcessor highlightInfoProcessor
    ) {
        super(
            file.getProject(),
            document,
            PRESENTABLE_NAME,
            file,
            null,
            new TextRange(startOffset, endOffset),
            true,
            highlightInfoProcessor
        );
        assert file.isPhysical() : "can't inspect non-physical file: " + file + "; " + file.getVirtualFile();
        myPriorityRange = priorityRange;
        myIgnoreSuppressed = ignoreSuppressed;
        setId(Pass.LOCAL_INSPECTIONS);
        myHighlightInfoUpdater = highlightInfoProcessor == HighlightInfoProcessor.getEmpty()
            ? HighlightInfoUpdater.EMPTY
            : HighlightInfoUpdater.getInstance(file.getProject());

        KeymapManager keymapManager = KeymapManager.getInstance();

        Keymap keymap = keymapManager.getActiveKeymap();
        myShortcutText =
            keymap == null ? "" : "(" + KeymapUtil.getShortcutsText(keymap.getShortcuts(IdeActions.ACTION_SHOW_ERROR_DESCRIPTION)) + ")";

        InspectionProfile profile =
            consulo.language.editor.inspection.scheme.InspectionProjectProfileManager.getInstance(file.getProject()).getCurrentProfile();

        Function<InspectionProfile, InspectionProfileWrapper> custom = file.getUserData(InspectionProfileWrapper.CUSTOMIZATION_KEY);

        myProfileWrapper = custom == null ? new InspectionProfileWrapper(profile) : custom.apply(profile);
        assert myProfileWrapper != null;
        mySeverityRegistrar =
            (SeverityRegistrarImpl) ((SeverityProvider) myProfileWrapper.getInspectionProfile().getProfileManager()).getSeverityRegistrar();

        // initial guess
        setProgressLimit(300 * 2);
    }

    
    private PsiFile getFile() {
        //noinspection ConstantConditions
        return myFile;
    }

    @Override
    @RequiredReadAction
    protected void collectInformationWithProgress(ProgressIndicator progress) {
        if (!HighlightingLevelManager.getInstance(myProject).shouldInspect(getFile())) {
            return;
        }
        inspectOnTheFly(getInspectionTools(myProfileWrapper), progress);
    }

    /**
     * Whether this pass inspects the injected fragments of its file.
     */
    boolean isInspectInjectedPsi() {
        return true;
    }

    @RequiredReadAction
    public void doInspectInBatch(
        GlobalInspectionContext context,
        InspectionManager iManager,
        List<LocalInspectionToolWrapper> toolWrappers,
        Function<InspectionToolWrapper, InspectionProblemSink> sinks
    ) {
        ProgressIndicator progress = ProgressManager.getInstance().getProgressIndicator();
        InspectionRunner runner = new InspectionRunner(getFile(), myRestrictRange, myPriorityRange, isInspectInjectedPsi(), false,
            DumbService.isDumb(myProject), progress, myIgnoreSuppressed, myProfileWrapper);
        List<InspectionRunner.InspectionContext> contexts = runner.inspect(toolWrappers, (descriptors, holder, element, shortName) -> {
        }, ctx -> {
        }, null);
        for (InspectionRunner.InspectionContext inspectionContext : contexts) {
            LocalInspectionToolWrapper toolWrapper = inspectionContext.tool();
            List<ProblemDescriptor> descriptors = inspectionContext.holder().getResults();
            if (inspectionContext.psiFile() == getFile()) {
                for (ProblemDescriptor descriptor : descriptors) {
                    addDescriptors(toolWrapper, descriptor, context, sinks);
                }
            }
            else {
                addDescriptorsFromInjectedResults(iManager, inspectionContext.psiFile(), toolWrapper, descriptors, context, sinks);
            }
        }
    }

    private void addDescriptors(
        LocalInspectionToolWrapper toolWrapper,
        ProblemDescriptor descriptor,
        GlobalInspectionContext context,
        Function<InspectionToolWrapper, InspectionProblemSink> sinks
    ) {
        LocalDescriptorsUtil.addProblemDescriptors(
            Collections.singletonList(descriptor),
            sinks.apply(toolWrapper),
            myIgnoreSuppressed,
            context,
            toolWrapper.getTool()
        );
    }

    @RequiredReadAction
    private void addDescriptorsFromInjectedResults(
        InspectionManager iManager,
        PsiFile file,
        LocalInspectionToolWrapper toolWrapper,
        List<ProblemDescriptor> descriptors,
        GlobalInspectionContext context,
        Function<InspectionToolWrapper, InspectionProblemSink> sinks
    ) {
        InjectedLanguageManager ilManager = InjectedLanguageManager.getInstance(myProject);
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(myProject);

        if (!(documentManager.getDocument(file) instanceof DocumentWindow documentRange)) {
            return;
        }
        for (ProblemDescriptor descriptor : descriptors) {
            PsiElement psiElement = descriptor.getPsiElement();
            if (psiElement == null) {
                continue;
            }
            if (SuppressionUtil.inspectionResultSuppressed(psiElement, toolWrapper.getTool())) {
                continue;
            }
            List<TextRange> editables =
                ilManager.intersectWithAllEditableFragments(file, ((ProblemDescriptorBase) descriptor).getTextRange());
            for (TextRange editable : editables) {
                TextRange hostRange = documentRange.injectedToHost(editable);
                QuickFix[] fixes = descriptor.getFixes();
                LocalQuickFix[] localFixes = null;
                if (fixes != null) {
                    localFixes = new LocalQuickFix[fixes.length];
                    for (int k = 0; k < fixes.length; k++) {
                        QuickFix fix = fixes[k];
                        localFixes[k] = (LocalQuickFix) fix;
                    }
                }
                ProblemDescriptor patchedDescriptor = iManager.newProblemDescriptor(descriptor.getDescriptionTemplate())
                    .range(getFile(), hostRange)
                    .highlightType(descriptor.getHighlightType())
                    .onTheFly(true)
                    .withFixes(localFixes)
                    .create();
                addDescriptors(toolWrapper, patchedDescriptor, context, sinks);
            }
        }
    }

    @RequiredReadAction
    private @Nullable HighlightInfoImpl highlightInfoFromDescriptor(
        ProblemDescriptor problemDescriptor,
        HighlightInfoType highlightInfoType,
        LocalizeValue message,
        LocalizeValue toolTip,
        PsiElement psiElement,
        HighlightDisplayKey key
    ) {
        TextRange textRange = ((ProblemDescriptorBase) problemDescriptor).getTextRange();
        if (textRange == null || psiElement == null) {
            return null;
        }
        boolean isFileLevel = psiElement instanceof PsiFile && textRange.equals(psiElement.getTextRange());

        HighlightSeverity severity = highlightInfoType.getSeverity(psiElement);
        TextAttributesKey attributesKey = ((ProblemDescriptorBase) problemDescriptor).getEnforcedTextAttributes();
        if (problemDescriptor.getHighlightType() == ProblemHighlightType.GENERIC_ERROR_OR_WARNING && attributesKey == null) {
            attributesKey = myProfileWrapper.getInspectionProfile().getEditorAttributes(key.toString(), getFile());
        }
        EditorColorsScheme editorColorsScheme = getColorsScheme();
        TextAttributes attributes =
            attributesKey == null || editorColorsScheme == null || severity.getName().equals(attributesKey.getExternalName())
            ? mySeverityRegistrar.getTextAttributesBySeverity(severity)
            : editorColorsScheme.getAttributes(attributesKey);
        HighlightInfoImpl.Builder b = HighlightInfoImpl.newHighlightInfo(highlightInfoType)
            .range(psiElement, textRange.getStartOffset(), textRange.getEndOffset())
            .description(message)
            .severity(severity)
            .escapedToolTip(toolTip);
        if (attributesKey != null) {
            b.textAttributes(attributesKey);
        }
        if (attributes != null) {
            b.textAttributes(attributes);
        }
        if (problemDescriptor.isAfterEndOfLine()) {
            b.endOfLine();
        }
        if (isFileLevel) {
            b.fileLevelAnnotation();
        }
        if (problemDescriptor.getProblemGroup() != null) {
            b.problemGroup(problemDescriptor.getProblemGroup());
        }

        return (HighlightInfoImpl) b.create();
    }

    private final Set<Pair<TextRange, String>> emptyActionRegistered = Collections.synchronizedSet(new HashSet<Pair<TextRange, String>>());

    @Override
    @RequiredUIAccess
    protected void applyInformationWithProgress() {
    }

    /**
     * Whether highlights of this tool are produced by this pass; highlights of the tools this pass owns but did not run are removed.
     */
    boolean ownsTool(LocalInspectionToolWrapper toolWrapper) {
        return true;
    }

    @RequiredReadAction
    private void inspectOnTheFly(List<LocalInspectionToolWrapper> toolWrappers, ProgressIndicator progress) {
        List<HighlightInfo> fileInfos = Collections.synchronizedList(new ArrayList<>());
        var result = new Object() {
            List<InspectionRunner.InspectionContext> resultContexts = List.of();
            List<PsiFile> injectedFragments = List.of();
        };
        boolean dumb = DumbService.isDumb(myProject);

        if (!toolWrappers.isEmpty()) {
            Consumer<? super ManagedHighlighterRecycler> withRecycler = invalidPsiRecycler -> {
                InspectionRunner.ApplyIncrementallyCallback applyIncrementallyCallback = (descriptors, holder, visitingPsiElement, shortName) -> {
                    List<HighlightInfo> allInfos = descriptors.isEmpty() ? List.of() : new ArrayList<>(descriptors.size());
                    for (ProblemDescriptor descriptor : descriptors) {
                        PsiElement descriptorPsiElement = descriptor.getPsiElement();
                        if (descriptorPsiElement != null) {
                            createHighlightsForDescriptorOnTheFly(descriptor, descriptorPsiElement, holder.getFile(), holder.myToolWrapper, allInfos);
                        }
                    }
                    myHighlightInfoUpdater.psiElementVisited(shortName, visitingPsiElement, allInfos, getDocument(), holder.getFile(),
                        myProject, myHighlightingSession, invalidPsiRecycler);
                    fileInfos.addAll(allInfos);
                };

                InspectionRunner runner = new InspectionRunner(getFile(), myRestrictRange, myPriorityRange, isInspectInjectedPsi(), true,
                    dumb, progress, myIgnoreSuppressed, myProfileWrapper);
                result.resultContexts = runner.inspect(toolWrappers, applyIncrementallyCallback, context -> {
                }, null);
                myInfos = new ArrayList<>(fileInfos);
                result.injectedFragments = new ArrayList<>(runner.getInjectedFragments());
            };
            if (myHighlightInfoUpdater instanceof HighlightInfoUpdaterImpl impl) {
                impl.runWithInvalidPsiRecycler(myHighlightingSession, HighlightInfoUpdaterImpl.WhatTool.INSPECTION, withRecycler);
            }
            else {
                ManagedHighlighterRecycler.runWithRecycler(myHighlightingSession, "LIP", withRecycler);
            }
        }

        if (myHighlightInfoUpdater instanceof HighlightInfoUpdaterImpl impl) {
            Set<Pair<String, PsiFile>> actualToolsRun = new HashSet<>();
            for (InspectionRunner.InspectionContext context : result.resultContexts) {
                actualToolsRun.add(Pair.create(context.tool().getShortName(), context.psiFile()));
            }
            BiPredicate<? super Object, ? super PsiFile> keepToolIdPredicate = (toolId, psiFile) -> {
                if (!HighlightInfoUpdaterImpl.isInspectionToolId(toolId)) {
                    return true;
                }
                if (actualToolsRun.contains(Pair.create((String) toolId, psiFile))) {
                    return true;
                }
                LocalInspectionToolWrapper wrapper = findLocalToolWrapper((String) toolId, psiFile);
                if (wrapper == null) {
                    return false;
                }
                if (!ownsTool(wrapper)) {
                    return true;
                }
                // keep highlights from smart-only inspections in dumb mode
                return dumb && !DumbService.isDumbAware(wrapper.getTool());
            };
            impl.removeHighlightsForObsoleteTools(myHighlightingSession, result.injectedFragments, keepToolIdPredicate);
            impl.removeWarningsInsideErrors(result.injectedFragments, getDocument(), myHighlightingSession);  // must be the last
        }
    }

    private @Nullable LocalInspectionToolWrapper findLocalToolWrapper(String shortName, PsiFile psiFile) {
        InspectionToolWrapper toolWrapper = myProfileWrapper.getInspectionTool(shortName, psiFile);
        return toolWrapper instanceof LocalInspectionToolWrapper local
            ? local
            : toolWrapper instanceof GlobalInspectionToolWrapper global
            ? global.getSharedLocalInspectionToolWrapper()
            : null;
    }

    @RequiredReadAction
    private void createHighlightsForDescriptorOnTheFly(
        ProblemDescriptor descriptor,
        PsiElement element,
        PsiFile file,
        LocalInspectionToolWrapper toolWrapper,
        List<HighlightInfo> outInfos
    ) {
        Document documentRange = PsiDocumentManager.getInstance(myProject).getDocument(file);
        if (documentRange == null) {
            return;
        }
        HighlightSeverity severity = myProfileWrapper.getInspectionProfile().getErrorLevel(toolWrapper.getHighlightDisplayKey(), file).getSeverity();
        int from = outInfos.size();
        createHighlightsForDescriptor(
            outInfos,
            emptyActionRegistered,
            InjectedLanguageManager.getInstance(myProject),
            file,
            documentRange,
            toolWrapper,
            severity,
            descriptor,
            element
        );
        for (int i = outInfos.size() - 1; i >= from; i--) {
            HighlightInfoImpl info = (HighlightInfoImpl) outInfos.get(i);
            if (!UpdateHighlightersUtilImpl.HighlightInfoPostFilters.accept(myProject, info)) {
                outInfos.remove(i);
                continue;
            }
            info.setToolId(toolWrapper.getShortName()); // toolId must be consistent with the tool which actually ran it
            info.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
        }
    }

    @RequiredReadAction
    private void createHighlightsForDescriptor(
        List<HighlightInfo> outInfos,
        Set<Pair<TextRange, String>> emptyActionRegistered,
        InjectedLanguageManager ilManager,
        PsiFile file,
        Document documentRange,
        LocalInspectionToolWrapper toolWrapper,
        HighlightSeverity severity,
        ProblemDescriptor descriptor,
        PsiElement element
    ) {
        LocalInspectionTool tool = toolWrapper.getTool();
        if (myIgnoreSuppressed && SuppressionUtil.inspectionResultSuppressed(element, tool)) {
            return;
        }
        HighlightInfoType level = ProblemDescriptorUtil.highlightTypeFromDescriptor(descriptor, severity, mySeverityRegistrar);
        HighlightInfoImpl info = createHighlightInfo(descriptor, toolWrapper, level, emptyActionRegistered, element);
        if (info == null) {
            return;
        }

        PsiFile context = getTopLevelFileInBaseLanguage(element);
        PsiFile myContext = getTopLevelFileInBaseLanguage(getFile());
        if (context != getFile()) {
            LOG.error(
                "Reported element " + element +
                    " is not from the file '" + file +
                    "' the inspection '" + toolWrapper +
                    "' (" + tool.getClass() + ") " +
                    "was invoked for. ReflectionMessage: '" + descriptor + "'.\n" +
                    "Element' containing file: " + context + "\n" +
                    "Inspection invoked for file: " + myContext + "\n"
            );
        }
        boolean isInjected = file != getFile();
        if (!isInjected) {

            outInfos.add(info);
            return;
        }
        // todo we got to separate our "internal" prefixes/suffixes from user-defined ones
        // todo in the latter case the errors should be highlighted, otherwise not
        List<TextRange> editables =
            ilManager.intersectWithAllEditableFragments(file, new TextRange(info.getStartOffset(), info.getEndOffset()));
        for (TextRange editable : editables) {
            TextRange hostRange = ((DocumentWindow) documentRange).injectedToHost(editable);
            int start = hostRange.getStartOffset();
            int end = hostRange.getEndOffset();
            HighlightInfoImpl.Builder builder = HighlightInfoImpl.newHighlightInfo(info.getType()).range(element, start, end);
            LocalizeValue description = info.getDescription();
            if (description.isNotEmpty()) {
                builder.description(description);
            }
            LocalizeValue tooltip = info.getToolTip();
            if (tooltip.isNotEmpty()) {
                builder.escapedToolTip(tooltip);
            }
            HighlightInfoImpl patched = (HighlightInfoImpl) builder.createUnconditionally();
            if (patched.getStartOffset() != patched.getEndOffset() || info.getStartOffset() == info.getEndOffset()) {
                patched.setFromInjection(true);
                registerQuickFixes(toolWrapper, descriptor, patched, emptyActionRegistered);
                outInfos.add(patched);
            }
        }
    }

    private PsiFile getTopLevelFileInBaseLanguage(PsiElement element) {
        PsiFile file = InjectedLanguageManager.getInstance(myProject).getTopLevelFile(element);
        FileViewProvider viewProvider = file.getViewProvider();
        return viewProvider.getPsi(viewProvider.getBaseLanguage());
    }

    @RequiredReadAction
    private @Nullable HighlightInfoImpl createHighlightInfo(
        ProblemDescriptor descriptor,
        LocalInspectionToolWrapper tool,
        HighlightInfoType level,
        Set<Pair<TextRange, String>> emptyActionRegistered,
        PsiElement element
    ) {
        LocalizeValue message = ProblemDescriptorUtil.renderDescriptionMessage(descriptor, element);

        HighlightDisplayKey key = tool.getHighlightDisplayKey();
        InspectionProfile inspectionProfile = myProfileWrapper.getInspectionProfile();
        if (!inspectionProfile.isToolEnabled(key, getFile())) {
            return null;
        }

        HighlightInfoType type = new HighlightInfoTypeImpl(level.getSeverity(element), level.getAttributesKey());
        String link = " <a href=\"#inspection/" + tool.getShortName() + "\"" +
            (StyleManager.get().getCurrentStyle().isDark() ? " color=\"7AB4C9\" " : "") + ">" +
            DaemonLocalize.inspectionExtendedDescription() +
            "</a> " +
            myShortcutText;

        LocalizeValue tooltip = LocalizeValue.empty();
        if (descriptor.showTooltip()) {
            tooltip = message.map(text -> XmlStringUtil.wrapInHtml(
                (text.startsWith("<html>") ? XmlStringUtil.stripHtml(text) : XmlStringUtil.escapeText(text)) + link
            ));
        }
        HighlightInfoImpl highlightInfo = highlightInfoFromDescriptor(descriptor, type, message, tooltip, element, key);
        if (highlightInfo != null) {
            registerQuickFixes(tool, descriptor, highlightInfo, emptyActionRegistered);
        }
        return highlightInfo;
    }

    private static void registerQuickFixes(
        LocalInspectionToolWrapper tool,
        ProblemDescriptor descriptor,
        HighlightInfoImpl highlightInfo,
        Set<Pair<TextRange, String>> emptyActionRegistered
    ) {
        HighlightDisplayKey key = tool.getHighlightDisplayKey();
        boolean needEmptyAction = true;
        QuickFix[] fixes = descriptor.getFixes();
        if (fixes != null && fixes.length > 0) {
            for (int k = 0; k < fixes.length; k++) {
                if (fixes[k] != null) { // prevent null fixes from var args
                    QuickFixAction.registerQuickFixAction(highlightInfo, QuickFixWrapper.wrap(descriptor, k), key);
                    needEmptyAction = false;
                }
            }
        }
        HintAction hintAction = descriptor instanceof ProblemDescriptorImpl problemDescriptor ? problemDescriptor.getHintAction() : null;
        if (hintAction != null) {
            QuickFixAction.registerQuickFixAction(highlightInfo, hintAction, key);
            needEmptyAction = false;
        }
        if (((ProblemDescriptorBase) descriptor).getEnforcedTextAttributes() != null) {
            needEmptyAction = false;
        }
        if (needEmptyAction && emptyActionRegistered.add(Pair.create(highlightInfo.getFixTextRange(), tool.getShortName()))) {
            IntentionAction emptyIntentionAction = new EmptyIntentionAction(tool.getDisplayName());
            QuickFixAction.registerQuickFixAction(highlightInfo, emptyIntentionAction, key);
        }
    }

    
    List<LocalInspectionToolWrapper> getInspectionTools(InspectionProfileWrapper profile) {
        InspectionToolWrapper[] toolWrappers = profile.getInspectionProfile().getInspectionTools(getFile());
        InspectionProfileWrapper.checkInspectionsDuplicates(toolWrappers);
        List<LocalInspectionToolWrapper> enabled = new ArrayList<>();
        for (InspectionToolWrapper toolWrapper : toolWrappers) {
            ProgressManager.checkCanceled();
            if (!profile.isToolEnabled(toolWrapper.getHighlightDisplayKey(), getFile())) {
                continue;
            }

            LocalInspectionToolWrapper wrapper = toolWrapper instanceof LocalInspectionToolWrapper liWrapper
                ? liWrapper
                : toolWrapper instanceof GlobalInspectionToolWrapper giWrapper
                ? giWrapper.getSharedLocalInspectionToolWrapper()
                : null;

            if (wrapper == null) {
                continue;
            }

            if (myIgnoreSuppressed && SuppressionUtil.inspectionResultSuppressed(getFile(), wrapper.getTool())) {
                continue;
            }
            enabled.add(wrapper);
        }
        return enabled;
    }

    @Override
    
    public List<HighlightInfo> getInfos() {
        return myInfos;
    }
}
