// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.JobLauncher;
import consulo.document.Document;
import consulo.document.DocumentWindow;
import consulo.language.Language;
import consulo.language.editor.annotation.Annotation;
import consulo.language.editor.annotation.AnnotationSession;
import consulo.language.editor.annotation.Annotator;
import consulo.language.editor.annotation.AnnotatorFactory;
import consulo.language.editor.impl.internal.rawHighlight.AnnotatorStatisticsCollector;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class AnnotatorRunner {
    private static final Logger LOG = Logger.getInstance(AnnotatorRunner.class);
    private final Project myProject;
    private final PsiFile myPsiFile;
    private final AnnotationSession myAnnotationSession;
    private final DumbService myDumbService;
    private final boolean myBatchMode;
    private final AnnotatorStatisticsCollector myAnnotatorStatisticsCollector = new AnnotatorStatisticsCollector();

    AnnotatorRunner(PsiFile psiFile, AnnotationSession annotationSession, boolean batchMode) {
        myProject = psiFile.getProject();
        myPsiFile = psiFile;
        myAnnotationSession = annotationSession;
        myDumbService = DumbService.getInstance(myProject);
        myBatchMode = batchMode;
    }

    // run annotators on PSI elements inside/outside while running `runnable` in parallel
    @RequiredReadAction
    boolean runAnnotatorsAsync(
        Document document,
        List<? extends PsiElement> inside,
        List<? extends PsiElement> outside,
        Runnable runnable,
        ResultSink resultSink
    ) {
        List<PsiElement> insideThenOutside = ContainerUtil.concat(inside, outside);
        Set<Language> languages = calcLanguages(insideThenOutside);
        Map<Annotator, Set<Language>> supportedLanguages = calcSupportedLanguages(languages);
        List<Object> tasks = new ArrayList<>(supportedLanguages.size() + 1);
        tasks.add(runnable);
        tasks.addAll(supportedLanguages.keySet());
        boolean result = JobLauncher.getInstance().invokeConcurrentlyUnderProgress(tasks, ProgressIndicatorProvider.getGlobalProgressIndicator(), task -> {
            if (task instanceof Annotator annotator) {
                runAnnotator(document, annotator, insideThenOutside, supportedLanguages, resultSink);
            }
            else {
                ((Runnable) task).run();
            }
            return true;
        });
        myAnnotatorStatisticsCollector.reportAnalysisFinished(myProject, myAnnotationSession, myPsiFile);
        return result;
    }

    private static Set<Language> calcLanguages(List<? extends PsiElement> elements) {
        Set<Language> languages = new HashSet<>();
        for (PsiElement element : elements) {
            languages.add(element.getLanguage());
        }
        return languages;
    }

    private Map<Annotator, Set<Language>> calcSupportedLanguages(Set<Language> languages) {
        Map<Class<?>, Annotator> byClass = new LinkedHashMap<>();
        Map<Annotator, Set<Language>> map = new LinkedHashMap<>();
        boolean dumb = myDumbService.isDumb();
        for (Language language : languages) {
            for (AnnotatorFactory factory : AnnotatorFactory.forLanguage(myProject, language)) {
                Annotator template = factory.createAnnotator();
                if (template == null) {
                    continue;
                }
                if (dumb && !DumbService.isDumbAware(template)) {
                    continue;
                }
                Annotator annotator = byClass.get(template.getClass());
                if (annotator == null) {
                    annotator = template;
                    byClass.put(template.getClass(), annotator);
                    myAnnotatorStatisticsCollector.reportNewAnnotatorCreated(annotator);
                }
                map.computeIfAbsent(annotator, __ -> new HashSet<>()).add(language);
            }
        }
        return map;
    }

    @RequiredReadAction
    private void runAnnotator(
        Document document,
        Annotator annotator,
        List<? extends PsiElement> insideThenOutside,
        Map<Annotator, Set<Language>> supportedLanguages,
        ResultSink result
    ) {
        Set<Language> supported = supportedLanguages.get(annotator);
        if (supported.isEmpty()) {
            return;
        }
        // create AnnotationHolderImpl for each Annotator to make it immutable thread-safe converter to the corresponding HighlightInfo
        AnnotationHolderImpl annotationHolder = new AnnotationHolderImpl(null, myAnnotationSession, myBatchMode);
        for (PsiElement psiElement : insideThenOutside) {
            Language language = psiElement.getLanguage();
            if (!supported.contains(language)) {
                continue;
            }
            ProgressManager.checkCanceled();
            int sizeBefore = annotationHolder.size();
            annotationHolder.myCurrentLanguage = language;
            annotationHolder.runAnnotatorWithContext(psiElement, annotator);
            int sizeAfter = annotationHolder.size();

            List<HighlightInfo> newInfos;
            if (sizeBefore == sizeAfter) {
                newInfos = List.of();
            }
            else {
                newInfos = new ArrayList<>(sizeAfter - sizeBefore);
                // first compute quick fixes using injected document offsets, then convert them to the host offsets in addConvertedToHostInfo below
                boolean isFromInjection = document instanceof DocumentWindow;
                for (int i = sizeBefore; i < sizeAfter; i++) {
                    Annotation annotation = annotationHolder.get(i);
                    HighlightInfoImpl info = HighlightInfoImpl.fromAnnotation(annotation, myBatchMode);
                    info.toolId = annotator.getClass();
                    info.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
                    if (isFromInjection) {
                        info.setFromInjection(true);
                    }
                    int sizeNewBefore = newInfos.size();
                    addConvertedToHostInfo(info, psiElement, document, newInfos);
                    if (LOG.isDebugEnabled()) {
                        LOG.debug("runAnnotator " + annotator + "; annotation=" + annotation + " -> " + newInfos.subList(sizeNewBefore, newInfos.size()));
                    }
                    myAnnotatorStatisticsCollector.reportAnnotationProduced(annotator, annotation);
                }
            }
            result.accept(annotator.getClass(), psiElement, newInfos);
        }
        annotationHolder.assertAllAnnotationsCreated();
    }

    private void addConvertedToHostInfo(HighlightInfoImpl info, PsiElement psiElement, Document document, List<? super HighlightInfo> newInfos) {
        if (HighlightInfoImpl.isAcceptedByFilters(info, psiElement)) {
            if (info.isFromInjection() && document instanceof DocumentWindow window) {
                newInfos.addAll(InjectedGeneralHighlightingPass.createPatchedInfos(info, myPsiFile, window, InjectedLanguageManager.getInstance(myProject)));
            }
            else {
                newInfos.add(info);
            }
        }
    }
}
