// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.impl.internal.fragment;

import consulo.diff.internal.LineNumberConvertor;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.ThreeState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class UnifiedDiffModel {
    private final UnifiedDiffViewer myViewer;

    private @Nullable ChangedBlockData myData = null;
    private ThreeState myIsContentsEqual = ThreeState.UNSURE;

    private final List<UnifiedDiffChangeUi> myPresentations = new ArrayList<>();
    private final List<RangeMarker> myGuardedRangeBlocks = new ArrayList<>();

    public UnifiedDiffModel(UnifiedDiffViewer viewer) {
        myViewer = viewer;
    }

    public boolean isValid() {
        return myData != null;
    }

    public ThreeState isContentsEqual() {
        return myIsContentsEqual;
    }

    public @Nullable ChangedBlockData getData() {
        return myData;
    }

    public @Nullable List<UnifiedDiffChange> getDiffChanges() {
        ChangedBlockData data = myData;
        return data != null ? data.getDiffChanges() : null;
    }

    public @Nullable LineNumberConvertor getLineNumberConvertor() {
        ChangedBlockData data = myData;
        return data != null ? data.getLineNumberConvertor() : null;
    }

    @RequiredUIAccess
    public void setChanges(
        List<UnifiedDiffChange> changes,
        boolean isContentsEqual,
        List<? extends RangeMarker> guardedBlocks,
        LineNumberConvertor convertor,
        List<HighlightRange> ranges
    ) {
        assert myPresentations.isEmpty() && myGuardedRangeBlocks.isEmpty() && myData == null;

        for (UnifiedDiffChange change : changes) {
            UnifiedDiffChangeUi changeUi = myViewer.createUi(change);
            changeUi.installHighlighter();
            myPresentations.add(changeUi);
        }

        myGuardedRangeBlocks.addAll(guardedBlocks);

        myData = new ChangedBlockData(changes, convertor, ranges);
        myIsContentsEqual = ThreeState.fromBoolean(isContentsEqual);
    }

    public void clear() {
        for (UnifiedDiffChangeUi changeUi : myPresentations) {
            changeUi.destroyHighlighter();
        }
        myPresentations.clear();

        Document document = myViewer.getEditor().getDocument();
        for (RangeMarker block : myGuardedRangeBlocks) {
            document.removeGuardedBlock(block);
        }
        myGuardedRangeBlocks.clear();

        myData = null;
        myIsContentsEqual = ThreeState.UNSURE;
    }

    @RequiredUIAccess
    public void updateGutterActions() {
        for (UnifiedDiffChangeUi changeUi : myPresentations) {
            changeUi.updateGutterActions();
        }
    }

    public static final class ChangedBlockData {
        private final List<UnifiedDiffChange> myDiffChanges;
        private final LineNumberConvertor myLineNumberConvertor;
        private final List<HighlightRange> myRanges;

        ChangedBlockData(List<UnifiedDiffChange> diffChanges, LineNumberConvertor lineNumberConvertor, List<HighlightRange> ranges) {
            myDiffChanges = Collections.unmodifiableList(diffChanges);
            myLineNumberConvertor = lineNumberConvertor;
            myRanges = Collections.unmodifiableList(ranges);
        }

        public List<UnifiedDiffChange> getDiffChanges() {
            return myDiffChanges;
        }

        public LineNumberConvertor getLineNumberConvertor() {
            return myLineNumberConvertor;
        }

        public List<HighlightRange> getRanges() {
            return myRanges;
        }
    }
}
