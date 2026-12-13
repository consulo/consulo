// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.lineStatus;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Local line status tracker range data that also carries changelist and exclusion state.
 */
public class LocalRange extends VcsRange {
    private final String myChangelistId;
    private final RangeExclusionState myExclusionState;

    public LocalRange(int line1,
                      int line2,
                      int vcsLine1,
                      int vcsLine2,
                      @Nullable List<InnerRange> innerRanges,
                      String changelistId,
                      RangeExclusionState exclusionState) {
        super(line1, line2, vcsLine1, vcsLine2, innerRanges);
        myChangelistId = changelistId;
        myExclusionState = exclusionState;

        if (exclusionState instanceof RangeExclusionState.Partial partial) {
            partial.validate(vcsLine2 - vcsLine1, line2 - line1);
        }
    }

    public String getChangelistId() {
        return myChangelistId;
    }

    public RangeExclusionState getExclusionState() {
        return myExclusionState;
    }

    public static List<LocalRange> changesInChangeList(List<LocalRange> ranges, String changeListId) {
        List<LocalRange> result = new ArrayList<>();
        for (LocalRange range : ranges) {
            if (range.getChangelistId().equals(changeListId)) {
                result.add(range);
            }
        }
        return result;
    }

    public static int countIncludedChanges(List<LocalRange> ranges) {
        int sum = 0;
        for (LocalRange range : ranges) {
            sum += range.getExclusionState().countAffectedVisibleChanges(true);
        }
        return sum;
    }

    public static int countAllChanges(List<LocalRange> ranges) {
        int sum = 0;
        for (LocalRange range : ranges) {
            sum += range.getExclusionState().countAffectedVisibleChanges(false);
        }
        return sum;
    }
}
