// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.impl.internal.fragment;

import consulo.diff.fragment.LineFragment;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.internal.DiffImplUtil.UpdatedLineRange;
import consulo.diff.util.LineRange;

public class UnifiedDiffChange {
    // Boundaries of this change in myEditor. If current state is out-of-date - approximate value.
    private int myLine1;
    private int myLine2;

    private final LineRange myDeletedRange;
    private final LineRange myInsertedRange;
    private final LineFragment myLineFragment;

    private final boolean myIsExcluded;
    private final boolean myIsSkipped;

    public UnifiedDiffChange(int blockStart, int insertedStart, int blockEnd, LineFragment lineFragment) {
        this(blockStart, insertedStart, blockEnd, lineFragment, false, false);
    }

    public UnifiedDiffChange(
        int blockStart,
        int insertedStart,
        int blockEnd,
        LineFragment lineFragment,
        boolean isExcluded,
        boolean isSkipped
    ) {
        myLine1 = blockStart;
        myLine2 = blockEnd;
        myDeletedRange = new LineRange(blockStart, insertedStart);
        myInsertedRange = new LineRange(insertedStart, blockEnd);
        myLineFragment = lineFragment;
        myIsExcluded = isExcluded;
        myIsSkipped = isSkipped;
    }

    public int getLine1() {
        return myLine1;
    }

    public int getLine2() {
        return myLine2;
    }

    /*
     * Warning: It does not updated on document change. Check myViewer.isStateInconsistent() before use.
     */
    public LineFragment getLineFragment() {
        return myLineFragment;
    }

    public LineRange getDeletedRange() {
        return myDeletedRange;
    }

    public LineRange getInsertedRange() {
        return myInsertedRange;
    }

    public boolean isExcluded() {
        return myIsExcluded;
    }

    public boolean isSkipped() {
        return myIsSkipped;
    }

    public void processChange(int oldLine1, int oldLine2, int shift) {
        UpdatedLineRange newRange = DiffImplUtil.updateRangeOnModification(myLine1, myLine2, oldLine1, oldLine2, shift);
        myLine1 = newRange.startLine;
        myLine2 = newRange.endLine;
    }
}
