// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.impl.internal.util;

import consulo.application.progress.ProgressIndicator;
import consulo.diff.fragment.LineFragment;
import consulo.diff.util.Range;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface TwosideTextDiffProvider {
    @Nullable List<LineFragment> compare(CharSequence text1, CharSequence text2, ProgressIndicator indicator);

    @Nullable List<List<LineFragment>> compare(
        CharSequence text1,
        CharSequence text2,
        List<? extends Range> linesRanges,
        ProgressIndicator indicator
    );

    /**
     * Some custom diff algorithms may not be suitable for general use.
     * <p/>
     * If true, then callers CANNOT assume that returned fragments conform to any otherwise common constraints.
     * That's it:
     * <ul>
     * <li>The 'Range' argument may be ignored</li>
     * <li>The 'ComparisonPolicy' argument may be ignored</li>
     * <li>The resulting fragments may be UNSORTABLE (with movement detection applied)</li>
     * <li>The resulting fragments may OVERLAP (with multiple-copy detection applied)</li>
     * </ul>
     */
    default boolean noFitnessForParticularPurposePromised() {
        return false;
    }

    default boolean isHighlightingDisabled() {
        return false;
    }
}
