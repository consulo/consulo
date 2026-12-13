// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.impl.internal.util;

import consulo.application.progress.ProgressIndicator;
import consulo.diff.DiffComputer;
import consulo.diff.comparison.ComparisonManager;
import consulo.diff.comparison.ComparisonPolicy;
import consulo.diff.fragment.LineFragment;
import consulo.diff.impl.internal.TextDiffSettingsHolder.TextDiffSettings;
import consulo.diff.internal.HighlightPolicy;
import consulo.diff.internal.IgnorePolicy;
import consulo.diff.util.LineOffsets;
import consulo.diff.util.LineOffsetsUtil;
import consulo.diff.util.Range;
import consulo.logging.Logger;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SimpleTextDiffProvider implements TwosideTextDiffProvider {
    private static final Logger LOG = Logger.getInstance(SimpleTextDiffProvider.class);

    private final TextDiffSettings mySettings;
    private final @Nullable DiffComputer myDiffComputer;

    public SimpleTextDiffProvider(TextDiffSettings settings, @Nullable DiffComputer diffComputer) {
        mySettings = settings;
        myDiffComputer = diffComputer;
    }

    public IgnorePolicy getIgnorePolicy() {
        return mySettings.getIgnorePolicy();
    }

    public HighlightPolicy getHighlightPolicy() {
        return mySettings.getHighlightPolicy();
    }

    @Override
    public boolean isHighlightingDisabled() {
        return getHighlightPolicy() == HighlightPolicy.DO_NOT_HIGHLIGHT;
    }

    @Override
    public @Nullable List<LineFragment> compare(CharSequence text1, CharSequence text2, ProgressIndicator indicator) {
        LineOffsets lineOffsets1 = LineOffsetsUtil.create(text1);
        LineOffsets lineOffsets2 = LineOffsetsUtil.create(text2);

        List<List<LineFragment>> fragments = doCompare(text1, text2, lineOffsets1, lineOffsets2, null, indicator);

        if (fragments == null || fragments.isEmpty()) {
            return null;
        }

        return fragments.get(0);
    }

    @Override
    public @Nullable List<List<LineFragment>> compare(
        CharSequence text1,
        CharSequence text2,
        List<? extends Range> linesRanges,
        ProgressIndicator indicator
    ) {
        LineOffsets lineOffsets1 = LineOffsetsUtil.create(text1);
        LineOffsets lineOffsets2 = LineOffsetsUtil.create(text2);
        return doCompare(text1, text2, lineOffsets1, lineOffsets2, linesRanges, indicator);
    }

    private @Nullable List<List<LineFragment>> doCompare(
        CharSequence text1,
        CharSequence text2,
        LineOffsets lineOffsets1,
        LineOffsets lineOffsets2,
        @Nullable List<? extends Range> linesRanges,
        ProgressIndicator indicator
    ) {
        IgnorePolicy ignorePolicy = getIgnorePolicy();
        HighlightPolicy highlightPolicy = getHighlightPolicy();

        if (!highlightPolicy.isShouldCompare()) {
            return null;
        }

        indicator.checkCanceled();
        List<List<LineFragment>> fragments = compareRange(myDiffComputer, text1, text2, lineOffsets1, lineOffsets2, linesRanges,
            ignorePolicy, highlightPolicy, indicator
        );

        ComparisonPolicy policy = ignorePolicy.getComparisonPolicy();
        boolean squashFragments = highlightPolicy.isShouldSquash();
        boolean trimFragments = ignorePolicy.isShouldTrimChunks();

        indicator.checkCanceled();

        List<List<LineFragment>> result = new ArrayList<>(fragments.size());
        for (List<LineFragment> rangeFragments : fragments) {
            result.add(ComparisonManager.getInstance().processBlocks(rangeFragments, text1, text2, policy, squashFragments, trimFragments));
        }
        return result;
    }

    public static List<List<LineFragment>> compareRange(
        @Nullable DiffComputer diffComputer,
        CharSequence text1,
        CharSequence text2,
        LineOffsets lineOffsets1,
        LineOffsets lineOffsets2,
        @Nullable List<? extends Range> linesRanges,
        IgnorePolicy ignorePolicy,
        HighlightPolicy highlightPolicy,
        ProgressIndicator indicator
    ) {
        ComparisonPolicy policy = ignorePolicy.getComparisonPolicy();
        boolean innerFragments = highlightPolicy.isFineFragments();

        if (diffComputer != null && linesRanges != null) {
            LOG.error(new Throwable("Unsupported operation: ranged diff with custom DiffComputer - " + diffComputer));
        }

        ComparisonManager comparisonManager = ComparisonManager.getInstance();
        if (linesRanges == null) {
            if (diffComputer != null) {
                List<LineFragment> fragments = diffComputer.compute(text1, text2, policy, innerFragments, indicator);
                return Collections.singletonList(fragments);
            }
            else {
                List<LineFragment> fragments = innerFragments
                    ? comparisonManager.compareLinesInner(text1, text2, policy, indicator)
                    : comparisonManager.compareLines(text1, text2, policy, indicator);
                return Collections.singletonList(fragments);
            }
        }
        else {
            List<List<LineFragment>> result = new ArrayList<>();
            for (Range range : linesRanges) {
                result.add(comparisonManager.compareLinesInner(range, text1, text2, lineOffsets1, lineOffsets2,
                    policy, innerFragments, indicator
                ));
            }
            return result;
        }
    }
}
