// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.daemon;

import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.markup.*;
import consulo.document.Document;
import consulo.document.util.Segment;
import consulo.document.util.TextRange;
import consulo.language.editor.gutter.LineMarkerInfo;
import consulo.language.editor.internal.HighlightersRecycler;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiElement;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.util.dataholder.Key;
import consulo.util.lang.Comparing;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

public class LineMarkersUtil {
    private static final Logger LOG = Logger.getInstance(LineMarkersUtil.class);

    static boolean processLineMarkers(
        Project project,
        Document document,
        Segment bounds,
        int group, // -1 for all
        Predicate<? super LineMarkerInfo<?>> processor
    ) {
        MarkupModelEx markupModel = DocumentMarkupModel.forDocument(document, project, true);
        return markupModel.processRangeHighlightersOverlappingWith(
            bounds.getStartOffset(),
            bounds.getEndOffset(),
            highlighter -> {
                LineMarkerInfo<?> info = getLineMarkerInfo(highlighter);
                return info == null || group != -1 && info.updatePass != group || processor.test(info);
            }
        );
    }

    @RequiredUIAccess
    public static void setLineMarkersToEditor(
        Project project,
        Document document,
        Segment bounds,
        Collection<? extends LineMarkerInfo<PsiElement>> markers,
        int group
    ) {
        UIAccess.assertIsUIThread();

        MarkupModelEx markupModel = DocumentMarkupModel.forDocument(document, project, true);
        HighlightersRecycler toReuse = new HighlightersRecycler();
        processLineMarkers(project, document, bounds, group, info -> {
            toReuse.recycleHighlighter(info.highlighter);
            return true;
        });
        // (recycle) zombie line marker immediately because similar-looking line markers don't merge, unlike regular HighlightInfos
        recycleZombieLineMarkers(markupModel, bounds.getStartOffset(), bounds.getEndOffset(), toReuse);

        if (LOG.isDebugEnabled()) {
            List<LineMarkerInfo<?>> oldMarkers = DaemonCodeAnalyzerImpl.getLineMarkers(document, project);
            LOG.debug(
                "LineMarkersUtil.setLineMarkersToEditor(markers: " + markers + ", group: " + group + "); " +
                    "oldMarkers: " + oldMarkers + "; reused: " + toReuse.forAllInGarbageBin().size()
            );
        }

        try {
            for (LineMarkerInfo<?> info : markers) {
                PsiElement element = info.getElement();
                if (element == null) {
                    continue;
                }

                TextRange textRange = element.getTextRange();
                if (textRange == null) {
                    continue;
                }
                TextRange elementRange = InjectedLanguageManager.getInstance(project).injectedToHost(element, textRange);
                if (!TextRange.containsRange(bounds, elementRange)) {
                    continue;
                }
                createOrReuseLineMarker(info, markupModel, toReuse);
            }

            for (RangeHighlighter highlighter : toReuse.forAllInGarbageBin()) {
                highlighter.dispose();
            }
        }
        finally {
            toReuse.releaseHighlighters();
        }
    }

    private static RangeHighlighter createOrReuseLineMarker(
        LineMarkerInfo<?> info,
        MarkupModelEx markupModel,
        @Nullable HighlightersRecycler toReuse
    ) {
        LineMarkerInfo.LineMarkerGutterIconRenderer<?> newRenderer =
            (LineMarkerInfo.LineMarkerGutterIconRenderer<?>) info.createGutterRenderer();

        RangeHighlighter highlighter = toReuse == null
            ? null
            : toReuse.pickupHighlighterFromGarbageBin(info.startOffset, info.endOffset, HighlighterLayer.ADDITIONAL_SYNTAX);
        boolean newHighlighter = false;
        if (highlighter == null) {
            newHighlighter = true;
            highlighter = markupModel.addRangeHighlighterAndChangeAttributes(
                info.startOffset,
                info.endOffset,
                HighlighterLayer.ADDITIONAL_SYNTAX,
                null,
                HighlighterTargetArea.LINES_IN_RANGE,
                false,
                markerEx -> {
                    markerEx.setGutterIconRenderer(newRenderer);
                    markerEx.setLineSeparatorColor(TargetAWT.to(info.separatorColor));
                    markerEx.setLineSeparatorPlacement(info.separatorPlacement);

                    markerEx.putUserData(LINE_MARKER_INFO, info);
                }
            );

            MarkupEditorFilter editorFilter = info.getEditorFilter();
            if (editorFilter != MarkupEditorFilter.EMPTY) {
                highlighter.setEditorFilter(editorFilter);
            }
        }

        if (!newHighlighter) {
            highlighter.putUserData(LINE_MARKER_INFO, info);
            HighlightingNecromancer.unmarkZombieMarkup(highlighter);

            LineMarkerInfo.LineMarkerGutterIconRenderer<?> oldRenderer =
                highlighter.getGutterIconRenderer() instanceof LineMarkerInfo.LineMarkerGutterIconRenderer<?> gir ? gir : null;
            boolean rendererChanged = newRenderer == null || !newRenderer.equals(oldRenderer);
            boolean lineSeparatorColorChanged = !Comparing.equal(highlighter.getLineSeparatorColor(), info.separatorColor);
            boolean lineSeparatorPlacementChanged = !Comparing.equal(highlighter.getLineSeparatorPlacement(), info.separatorPlacement);

            if (rendererChanged || lineSeparatorColorChanged || lineSeparatorPlacementChanged) {
                markupModel.changeAttributesInBatch((RangeHighlighterEx) highlighter, markerEx -> {
                    if (rendererChanged) {
                        markerEx.setGutterIconRenderer(newRenderer);
                    }
                    if (lineSeparatorColorChanged) {
                        markerEx.setLineSeparatorColor(TargetAWT.to(info.separatorColor));
                    }
                    if (lineSeparatorPlacementChanged) {
                        markerEx.setLineSeparatorPlacement(info.separatorPlacement);
                    }
                });
            }
        }
        info.highlighter = highlighter;
        return highlighter;
    }

    @RequiredUIAccess
    public static void addLineMarkerToEditorIncrementally(Project project, Document document, LineMarkerInfo<?> marker) {
        UIAccess.assertIsUIThread();

        MarkupModelEx markupModel = DocumentMarkupModel.forDocument(document, project, true);
        LineMarkerInfo<?>[] markerInTheWay = {null};
        boolean allIsClear = markupModel.processRangeHighlightersOverlappingWith(
            marker.startOffset,
            marker.endOffset,
            highlighter -> (markerInTheWay[0] = getLineMarkerInfo(highlighter)) == null
        );
        if (allIsClear) {
            HighlightersRecycler toReuse = new HighlightersRecycler();
            try {
                recycleZombieLineMarkers(markupModel, marker.startOffset, marker.endOffset, toReuse);
                createOrReuseLineMarker(marker, markupModel, toReuse);
            }
            finally {
                toReuse.releaseHighlighters();
            }
        }
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                "LineMarkersUtil.addLineMarkerToEditorIncrementally: " + marker + " " +
                    (allIsClear ? "created" : " (was not added because " + markerInTheWay[0] + " was in the way)")
            );
        }
    }

    private static void recycleZombieLineMarkers(MarkupModelEx markupModel, int startOffset, int endOffset, HighlightersRecycler toReuse) {
        markupModel.processRangeHighlightersOverlappingWith(startOffset, endOffset, highlighter -> {
            if (HighlightingNecromancer.isZombieMarkup(highlighter) && highlighter.getGutterIconRenderer() != null) {
                toReuse.recycleHighlighter(highlighter);
            }
            return true;
        });
    }

    static @Nullable LineMarkerInfo<?> getLineMarkerInfo(RangeHighlighter highlighter) {
        return highlighter.getUserData(LINE_MARKER_INFO);
    }

    private static final Key<LineMarkerInfo<?>> LINE_MARKER_INFO = Key.create("LINE_MARKER_INFO");
}
