// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.document.util.TextRangeScalarUtil;
import consulo.language.editor.impl.highlight.HighlightingSession;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Cache for highlighters managed by {@link HighlightInfoUpdaterImpl} scheduled for removal.
 * You call {@link #recycleHighlighter} to put unused highlighter into the cache
 * and then call {@link #pickupHighlighterFromGarbageBin} (if there is a sudden need for fresh highlighter with specified offsets) to remove it from the cache to re-initialize and re-use.
 * In the end, remaining highlighters left in the cache that nobody picked up and reused are disposed.
 */
public final class ManagedHighlighterRecycler {
    // range -> list of highlighters in this range; these are managed highlighters (ones which are registered in HighlightInfoUpdaterImpl)
    private final Map<Long, List<InvalidPsi>> incinerator = new HashMap<>();
    final HighlightingSession myHighlightingSession;
    private final HighlightInfoUpdaterImpl myHighlightInfoUpdater;

    /**
     * do not instantiate, use {@link #runWithRecycler} instead
     */
    private ManagedHighlighterRecycler(HighlightingSession session) {
        myHighlightingSession = session;
        myHighlightInfoUpdater = (HighlightInfoUpdaterImpl) HighlightInfoUpdater.getInstance(session.getProject());
    }

    // return true if RH is successfully recycled, false if race condition intervened
    synchronized void recycleHighlighter(PsiElement psiElement, HighlightInfoImpl info) {
        RangeHighlighterEx highlighter = info.getHighlighter();
        if (highlighter == null || HighlightInfoImpl.fromRangeHighlighter(highlighter) != info) {
            return;  // do not recycle the alien highlighter
        }
        assert info.isFromHighlightVisitor() || info.isFromAnnotator() || info.isFromInspection() || info.isInjectionRelated() ||
            info.isFromChameleonSyntax() : info;
        assert info.getGroup() == HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP : info;
        if (UpdateHighlightersUtilImpl.LOG.isDebugEnabled()) {
            UpdateHighlightersUtilImpl.LOG.debug("MHR.recycleHighlighter " + highlighter + HighlightInfoUpdaterImpl.currentProgressInfo());
        }
        long range = TextRangeScalarUtil.toScalarRange(highlighter);
        incinerator.computeIfAbsent(range, __ -> new ArrayList<>()).add(new InvalidPsi(psiElement, info));
    }

    // null means no highlighter found in the cache
    synchronized @Nullable InvalidPsi pickupHighlighterFromGarbageBin(
        int startOffset,
        int endOffset,
        int layer,
        @Nullable LocalizeValue preferredDescription
    ) {
        long range = TextRangeScalarUtil.toScalarRange(startOffset, endOffset);
        List<InvalidPsi> list = incinerator.get(range);
        if (list == null) {
            return null;
        }
        int i;
        int previousFound = -1;
        for (i = list.size() - 1; i >= 0; i--) {
            InvalidPsi psi = list.get(i);
            RangeHighlighterEx highlighter = psi.info().getHighlighter();
            if (highlighter != null && highlighter.isValid() && highlighter.getLayer() == layer
                && HighlightInfoImpl.fromRangeHighlighter(highlighter) == psi.info()) {
                if (Objects.equals(psi.info().getDescription(), preferredDescription)) {
                    break;
                }
                else {
                    previousFound = i;
                }
            }
        }
        if (i == -1) {
            i = previousFound;
            if (i == -1) {
                return null;
            }
        }
        InvalidPsi psi = list.remove(i);
        if (list.isEmpty()) {
            incinerator.remove(range);
        }
        if (UpdateHighlightersUtilImpl.LOG.isDebugEnabled()) {
            UpdateHighlightersUtilImpl.LOG.debug("MHR.pickupHighlighterFromGarbageBin pickedup:" + psi.info().getHighlighter() + HighlightInfoUpdaterImpl.currentProgressInfo());
        }
        return psi;
    }

    synchronized Collection<InvalidPsi> forAllInGarbageBin() {
        List<InvalidPsi> result = new ArrayList<>();
        for (List<InvalidPsi> list : incinerator.values()) {
            result.addAll(list);
        }
        return result;
    }

    /**
     * - create {@link ManagedHighlighterRecycler},
     * - run {@code consumer} which usually calls {@link ManagedHighlighterRecycler#recycleHighlighter} and {@link #pickupHighlighterFromGarbageBin}
     * - and then incinerate all remaining highlighters, or in the case of PCE, release them back to recyclable state
     */
    public static void runWithRecycler(HighlightingSession session, String debugInfo, Consumer<? super ManagedHighlighterRecycler> consumer) {
        ManagedHighlighterRecycler recycler = new ManagedHighlighterRecycler(session);
        consumer.accept(recycler);
        recycler.myHighlightInfoUpdater.incinerateAndRemoveFromDataAtomically(recycler, "(runWithRecycler finished: " + debugInfo + ")");
    }

    @Override
    public synchronized String toString() {
        return "ManagedHighlighterRecycler: " + incinerator.size() + " recycled RHs";
    }

    // usually you don't want to lose recycled highlighters
    synchronized void incinerateAndClear() {
        for (InvalidPsi psi : forAllInGarbageBin()) {
            HighlightInfoImpl info = psi.info();
            RangeHighlighterEx highlighter = info.getHighlighter();
            if (highlighter != null) {
                HighlightInfoImpl infoFromHighlighter = HighlightInfoImpl.fromRangeHighlighter(highlighter);
                if (infoFromHighlighter == info) {
                    UpdateHighlightersUtilImpl.disposeWithFileLevelIgnoreErrors(info, myHighlightingSession);
                }
                else if (UpdateHighlightersUtilImpl.LOG.isDebugEnabled()) {
                    UpdateHighlightersUtilImpl.LOG.debug("MHR.incinerateAndClear: didn't remove because highlighter.info is overwritten, infoFromHighlighter=" + infoFromHighlighter + "; info=" + info);
                }
            }
        }
        incinerator.clear();
    }
}
