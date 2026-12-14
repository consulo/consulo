// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.internal.SweepProcessor;
import consulo.codeEditor.markup.*;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.event.DocumentEvent;
import consulo.document.internal.DocumentEx;
import consulo.document.internal.RedBlackTreeVerifier;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.component.ProcessCanceledException;
import consulo.document.util.ProperTextRange;
import consulo.document.util.TextRange;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.highlight.UpdateHighlightersUtil;
import consulo.language.editor.impl.highlight.HighlightingSession;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.internal.DaemonCodeAnalyzerInternal;
import consulo.logging.Logger;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoPostFilter;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.editor.rawHighlight.SeverityRegistrar;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.ui.color.ColorValue;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Lists;
import consulo.util.dataholder.Key;
import consulo.util.lang.Comparing;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class UpdateHighlightersUtilImpl {
    static final Logger LOG = Logger.getInstance(UpdateHighlightersUtilImpl.class);

    public static final class HighlightInfoPostFilters {
        private HighlightInfoPostFilters() {
        }

        public static boolean accept(Project project, HighlightInfo info) {
            for (HighlightInfoPostFilter filter : project.getExtensionList(HighlightInfoPostFilter.class)) {
                if (!filter.accept(info)) {
                    return false;
                }
            }

            return true;
        }

        static List<HighlightInfo> applyPostFilter(Project project, List<? extends HighlightInfo> highlightInfos) {
            List<HighlightInfo> result = new ArrayList<>(highlightInfos.size());
            for (HighlightInfo info : highlightInfos) {
                if (accept(project, info)) {
                    result.add(info);
                }
            }
            return result;
        }
    }

    static void disposeWithFileLevelIgnoreErrors(HighlightInfo info, HighlightingSession session) {
        if (info.isFileLevelAnnotation()) {
            ((HighlightingSessionImpl)session).removeFileLevelHighlight(info);
        }
        RangeHighlighterEx highlighter = ((HighlightInfoImpl)info).getHighlighter();
        if (highlighter == null) {
            return;
        }
        try {
            if (highlighter.getErrorStripeTooltip() == info && info.getHighlighter() == highlighter) {
                ((HighlightInfoImpl)info).setHighlighter(null);
                highlighter.dispose();
            }
        }
        catch (ProcessCanceledException e) {
            throw e;
        }
        catch (Exception e) {
            LOG.warn(e);
        }
    }

    private static boolean isCoveredByOffsets(HighlightInfo info, HighlightInfo coveredBy) {
        return coveredBy.getStartOffset() <= info.getStartOffset()
            && info.getEndOffset() <= coveredBy.getEndOffset()
            && info.getGutterIconRenderer() == null;
    }

    static final Comparator<HighlightInfo> BY_START_OFFSET_NODUPS = (t1, t2) -> {
        HighlightInfoImpl o1 = (HighlightInfoImpl) t1;
        HighlightInfoImpl o2 = (HighlightInfoImpl) t2;

        int d = o1.getActualStartOffset() - o2.getActualStartOffset();
        if (d != 0) {
            return d;
        }
        d = o1.getActualEndOffset() - o2.getActualEndOffset();
        if (d != 0) {
            return d;
        }

        d = Comparing.compare(o1.getSeverity(), o2.getSeverity());
        if (d != 0) {
            return -d; // higher severity first, to prevent warnings overlap errors
        }

        if (!Objects.equals(o1.getType(), o2.getType())) {
            return String.valueOf(o1.getType()).compareTo(String.valueOf(o2.getType()));
        }

        if (!Objects.equals(o1.getGutterIconRenderer(), o2.getGutterIconRenderer())) {
            return String.valueOf(o1.getGutterIconRenderer()).compareTo(String.valueOf(o2.getGutterIconRenderer()));
        }

        if (!Objects.equals(o1.myForcedTextAttributes, o2.myForcedTextAttributes)) {
            return String.valueOf(o1.getGutterIconRenderer()).compareTo(String.valueOf(o2.getGutterIconRenderer()));
        }

        if (!Objects.equals(o1.myForcedTextAttributesKey, o2.myForcedTextAttributesKey)) {
            return String.valueOf(o1.getGutterIconRenderer()).compareTo(String.valueOf(o2.getGutterIconRenderer()));
        }

        return o1.getDescription().compareTo(o2.getDescription());
    };

    static boolean isWarningCoveredByError(
        HighlightInfo info,
        Collection<HighlightInfo> overlappingIntervals,
        SeverityRegistrar severityRegistrar
    ) {
        if (!isSevere(info, severityRegistrar)) {
            for (HighlightInfo overlapping : overlappingIntervals) {
                if (isCovered(info, severityRegistrar, overlapping)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isCovered(
        HighlightInfo warning,
        SeverityRegistrar severityRegistrar,
        HighlightInfo candidate
    ) {
        if (!isCoveredByOffsets(warning, candidate)) {
            return false;
        }
        HighlightSeverity severity = candidate.getSeverity();
        if (severity == HighlightInfoType.SYMBOL_TYPE_SEVERITY) {
            return false; // syntax should not interfere with warnings
        }
        return isSevere(candidate, severityRegistrar);
    }

    private static boolean isSevere(HighlightInfo info, SeverityRegistrar severityRegistrar) {
        HighlightSeverity severity = info.getSeverity();
        return severityRegistrar.compare(HighlightSeverity.ERROR, severity) <= 0 || severity == HighlightInfoType.SYMBOL_TYPE_SEVERITY;
    }

    static int getLayer(HighlightInfoImpl info, SeverityRegistrar severityRegistrar) {
        HighlightSeverity severity = info.getSeverity();
        int layer;
        if (severity == HighlightSeverity.WARNING) {
            layer = HighlighterLayer.WARNING;
        }
        else if (severity == HighlightSeverity.WEAK_WARNING) {
            layer = HighlighterLayer.WEAK_WARNING;
        }
        else if (severityRegistrar.compare(severity, HighlightSeverity.ERROR) >= 0) {
            layer = HighlighterLayer.ERROR;
        }
        else if (severity == HighlightInfoType.INJECTED_FRAGMENT_SEVERITY || severity == HighlightInfoType.HIGHLIGHTED_REFERENCE_SEVERITY) {
            layer = HighlighterLayer.CARET_ROW - 1;
        }
        else if (severity == HighlightInfoType.ELEMENT_UNDER_CARET_SEVERITY) {
            layer = HighlighterLayer.ELEMENT_UNDER_CARET;
        }
        else {
            layer = HighlighterLayer.ADDITIONAL_SYNTAX;
        }
        return layer;
    }

    private static final Key<Boolean> TYPING_INSIDE_HIGHLIGHTER_OCCURRED = Key.create("TYPING_INSIDE_HIGHLIGHTER_OCCURRED");

    public static boolean isWhitespaceOptimizationAllowed(Document document) {
        return document.getUserData(TYPING_INSIDE_HIGHLIGHTER_OCCURRED) == null;
    }

    private static void disableWhiteSpaceOptimization(Document document) {
        document.putUserData(TYPING_INSIDE_HIGHLIGHTER_OCCURRED, Boolean.TRUE);
    }

    static void clearWhiteSpaceOptimizationFlag(Document document) {
        document.putUserData(TYPING_INSIDE_HIGHLIGHTER_OCCURRED, null);
    }

    @RequiredReadAction
    public static void updateHighlightersByTyping(Project project, DocumentEvent e) {
        Document document = e.getDocument();
        if (document instanceof DocumentEx && document.isInBulkUpdate()) {
            return;
        }

        MarkupModel markup = DocumentMarkupModel.forDocument(document, project, true);
        assertMarkupConsistent(markup, project);

        int start = e.getOffset() - 1;
        int end = start + e.getOldLength();

        List<HighlightInfoImpl> toRemove = new ArrayList<>();
        DaemonCodeAnalyzerInternal.processHighlights(
            document,
            project,
            null,
            start,
            end,
            i -> {
                HighlightInfoImpl info = (HighlightInfoImpl) i;

                if (!info.needUpdateOnTyping()) {
                    return true;
                }

                RangeHighlighter highlighter = info.getHighlighter();
                int highlighterStart = highlighter.getStartOffset();
                int highlighterEnd = highlighter.getEndOffset();
                if (info.isAfterEndOfLine()) {
                    if (highlighterStart < document.getTextLength()) {
                        highlighterStart += 1;
                    }
                    if (highlighterEnd < document.getTextLength()) {
                        highlighterEnd += 1;
                    }
                }
                if (!highlighter.isValid() || start < highlighterEnd && highlighterStart <= end) {
                    toRemove.add(info);
                }
                return true;
            }
        );

        for (HighlightInfoImpl info : toRemove) {
            if (!info.getHighlighter().isValid() || info.getType().equals(HighlightInfoType.WRONG_REF)) {
                info.getHighlighter().dispose();
            }
        }

        assertMarkupConsistent(markup, project);

        if (!toRemove.isEmpty()) {
            disableWhiteSpaceOptimization(document);
        }
    }

    @RequiredReadAction
    public static void assertMarkupConsistent(MarkupModel markup, Project project) {
        if (!RedBlackTreeVerifier.VERIFY) {
            return;
        }
        Document document = markup.getDocument();
        DaemonCodeAnalyzerInternal.processHighlights(
            document,
            project,
            null,
            0,
            document.getTextLength(),
            info -> {
                assert ((MarkupModelEx) markup).containsHighlighter(info.getHighlighter());
                return true;
            }
        );
        RangeHighlighter[] allHighlighters = markup.getAllHighlighters();
        for (RangeHighlighter highlighter : allHighlighters) {
            if (!highlighter.isValid()) {
                continue;
            }
            HighlightInfoImpl info = HighlightInfoImpl.fromRangeHighlighter(highlighter);
            if (info == null) {
                continue;
            }
            boolean contains = !DaemonCodeAnalyzerInternal.processHighlights(
                document,
                project,
                null,
                info.getActualStartOffset(),
                info.getActualEndOffset(),
                highlightInfo -> BY_START_OFFSET_NODUPS.compare(highlightInfo, info) != 0
            );
            assert contains : info;
        }
    }
}
