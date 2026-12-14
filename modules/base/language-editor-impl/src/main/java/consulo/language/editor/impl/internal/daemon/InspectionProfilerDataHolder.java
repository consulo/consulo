// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.language.editor.impl.internal.highlight.HighlightInfoUpdaterImpl;
import consulo.language.psi.PsiFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class InspectionProfilerDataHolder {
    /**
     * after inspections completed, save their latencies (from corresponding {@link InspectionRunner.InspectionContext#holder})
     * to use later in {@link #sortByLatencies}
     */
    static void saveStats(PsiFile psiFile, List<? extends InspectionRunner.InspectionContext> contexts,
                          HighlightInfoUpdaterImpl highlightInfoUpdater) {
        if (!psiFile.getViewProvider().isPhysical()) {
            // ignore editor text fields/consoles etc
            return;
        }
        Map<Object, HighlightInfoUpdaterImpl.ToolLatencies> latencies = new HashMap<>(contexts.size());
        for (InspectionRunner.InspectionContext context : contexts) {
            InspectionRunner.ToolStampInfo toolStamps = context.holder().toolStamps;
            latencies.put(context.tool().getShortName(), new HighlightInfoUpdaterImpl.ToolLatencies(
                Math.max(0, toolStamps.errorStamp - toolStamps.initTimeStamp),
                Math.max(0, toolStamps.warningStamp - toolStamps.initTimeStamp),
                Math.max(0, toolStamps.otherStamp - toolStamps.initTimeStamp)));
        }
        highlightInfoUpdater.saveLatencies(psiFile, latencies);
    }

    /**
     * rearrange contexts in 'init' according to their inspection tools statistics gathered earlier:
     * - first, contexts with inspection tools which produced errors in previous run, ordered by latency to the 1st created error
     * - second, contexts with inspection tools which produced warnings in previous run, ordered by latency to the 1st created warning
     * - last, contexts with inspection tools which produced all other problems in previous run, ordered by latency to the 1st created problem
     */
    static void sortByLatencies(PsiFile psiFile, List<InspectionRunner.InspectionContext> init) {
        init.sort((context1, context2) -> {
            String toolId1 = context1.tool().getShortName();
            String toolId2 = context2.tool().getShortName();
            return HighlightInfoUpdaterImpl.compareLatencies(psiFile, toolId1, toolId2);
        });
    }
}
