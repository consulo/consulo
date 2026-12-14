// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.JobLauncher;
import consulo.component.ProcessCanceledException;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoHolder;
import consulo.language.editor.rawHighlight.HighlightVisitor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.util.collection.ContainerUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

class HighlightVisitorRunner {
    private static final Logger LOG = Logger.getInstance(HighlightVisitorRunner.class);

    private record VisitorInfo(HighlightVisitor visitor, Set<PsiElement> skipParentsSet, HighlightInfoHolder holder) {
    }

    @RequiredReadAction
    boolean runVisitors(
        PsiFile psiFile,
        List<? extends PsiElement> elements1,
        List<? extends PsiElement> elements2,
        List<? extends HighlightVisitor> visitors,
        boolean forceHighlightParents,
        int chunkSize,
        boolean myUpdateAll,
        Supplier<? extends HighlightInfoHolder> infoHolderProducer,
        ResultSink resultSink
    ) {
        List<VisitorInfo> visitorInfos = ContainerUtil.map(visitors, v -> new VisitorInfo(v, new HashSet<>(), infoHolderProducer.get()));
        ProgressIndicator progress = ProgressIndicatorProvider.getGlobalProgressIndicator();
        if (LOG.isTraceEnabled()) {
            LOG.trace("HighlightVisitorRunner: visitors: " + visitors + "; psiFile=" + psiFile + "; progress=" + progress);
        }
        boolean res = JobLauncher.getInstance().invokeConcurrentlyUnderProgress(visitorInfos, progress, visitorInfo -> {
            HighlightVisitor visitor = visitorInfo.visitor();
            if (LOG.isTraceEnabled()) {
                LOG.trace("HighlightVisitorRunner: running visitor: " + visitor + "(" + visitor.getClass() + "); psiFile=" + psiFile + "; " + Thread.currentThread() + "; progress=" + progress);
            }
            try {
                int[] sizeAfterRunVisitor = new int[1];
                HighlightInfoHolder holder = visitorInfo.holder();
                boolean result = visitor.analyze(psiFile, myUpdateAll, holder, () -> {
                    reportOutOfRunVisitorInfos(0, ANALYZE_BEFORE_RUN_VISITOR_FAKE_PSI_ELEMENT, holder, visitor, resultSink);
                    runVisitor(psiFile, elements1, chunkSize, visitorInfo.skipParentsSet(), holder, forceHighlightParents, visitor, resultSink);
                    runVisitor(psiFile, elements2, chunkSize, visitorInfo.skipParentsSet(), holder, forceHighlightParents, visitor, resultSink);
                    sizeAfterRunVisitor[0] = holder.size();
                });
                reportOutOfRunVisitorInfos(sizeAfterRunVisitor[0], ANALYZE_AFTER_RUN_VISITOR_FAKE_PSI_ELEMENT, holder, visitor, resultSink);
                if (LOG.isTraceEnabled()) {
                    LOG.trace("HighlightVisitorRunner: visitor finished " + visitor + "(" + visitor.getClass() + ") progress=" + progress +
                        (result ? "" : " returned false") + "; holder: " + holder.size() + " results" + "; " + Thread.currentThread());
                }
                return result;
            }
            catch (ProcessCanceledException e) {
                throw e;
            }
            catch (Exception e) {
                if (LOG.isTraceEnabled()) {
                    LOG.trace("GHP: visitor " + visitor + "(" + visitor.getClass() + ") threw " + e + "; " + Thread.currentThread() + "; progress=" + progress);
                }
                throw e;
            }
        });
        if (LOG.isTraceEnabled()) {
            LOG.trace("HighlightVisitorRunner: all visitors ran; result=" + res + " visitorInfos=" + visitorInfos + "; " + Thread.currentThread() + "; progress=" + progress);
        }
        return res;
    }

    private static final PsiElement ANALYZE_BEFORE_RUN_VISITOR_FAKE_PSI_ELEMENT = HighlightFakePsiElement.create("ANALYZE_BEFORE_RUN_VISITOR");
    private static final PsiElement ANALYZE_AFTER_RUN_VISITOR_FAKE_PSI_ELEMENT = HighlightFakePsiElement.create("ANALYZE_AFTER_RUN_VISITOR");

    /**
     * report infos created outside the {@link #runVisitor} call (either before or after, inside the {@link HighlightVisitor#analyze} method), starting from the {@param fromIndex}
     */
    private static void reportOutOfRunVisitorInfos(
        int fromIndex,
        PsiElement fakePsiElement,
        HighlightInfoHolder holder,
        HighlightVisitor visitor,
        ResultSink resultSink
    ) {
        List<HighlightInfo> newInfos;
        if (holder.size() > fromIndex) {
            newInfos = new ArrayList<>(holder.size() - fromIndex);
            Class<? extends HighlightVisitor> toolId = visitor.getClass();
            for (int i = fromIndex; i < holder.size(); i++) {
                HighlightInfoImpl info = (HighlightInfoImpl) holder.get(i);
                newInfos.add(info);
                info.toolId = toolId;
                info.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
            }
        }
        else {
            newInfos = List.of();
        }
        resultSink.accept(visitor.getClass(), fakePsiElement, newInfos);
    }

    @RequiredReadAction
    private static void runVisitor(
        PsiFile psiFile,
        List<? extends PsiElement> elements,
        int chunkSize,
        Set<? super PsiElement> skipParentsSet,
        HighlightInfoHolder holder,
        boolean forceHighlightParents,
        HighlightVisitor visitor,
        ResultSink resultSink
    ) {
        boolean failed = false;
        int nextLimit = chunkSize;
        List<HighlightInfo> infos = new ArrayList<>();
        Class<? extends HighlightVisitor> toolId = visitor.getClass();
        for (int i = 0; i < elements.size(); i++) {
            PsiElement psiElement = elements.get(i);
            ProgressManager.checkCanceled();

            PsiElement parent = psiElement.getParent();
            if (psiElement != psiFile && !skipParentsSet.isEmpty() && psiElement.getFirstChild() != null && skipParentsSet.contains(psiElement) && parent != null) {
                skipParentsSet.add(parent);
            }
            else {
                int oldSize = holder.size();
                try {
                    visitor.visit(psiElement);
                }
                catch (IndexNotReadyException e) {
                    break;
                }
                catch (ProcessCanceledException e) {
                    throw e;
                }
                catch (Exception e) {
                    if (!failed) {
                        LOG.error("In file: " + psiFile.getViewProvider().getVirtualFile(), e);
                        failed = true;
                    }
                }
                for (int j = oldSize; j < holder.size(); j++) {
                    HighlightInfoImpl info = (HighlightInfoImpl) holder.get(j);

                    boolean isError = info.getSeverity() == HighlightSeverity.ERROR;
                    if (isError) {
                        if (!forceHighlightParents && parent != null) {
                            skipParentsSet.add(parent);
                        }
                    }
                    info.toolId = toolId;
                    info.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
                    infos.add(info);
                }
            }
            resultSink.accept(toolId, psiElement, infos);
            if (!infos.isEmpty()) {
                infos.clear();
            }
            if (i == nextLimit) {
                nextLimit = i + chunkSize;
            }
        }
    }
}
