/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.diff.comparison;

import consulo.application.progress.DumbProgressIndicator;
import consulo.application.progress.ProgressIndicator;
import consulo.diff.fragment.DiffFragment;
import consulo.diff.fragment.MergeWordFragment;
import consulo.diff.internal.DiffImplUtil;
import consulo.diff.util.MergeConflictType;
import consulo.diff.util.MergeRange;
import consulo.diff.util.Side;
import consulo.diff.util.TextDiffType;
import consulo.diff.util.ThreeSide;
import consulo.util.lang.MergingCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Resolves the conflicts of a three-way merge which do not need a person to decide.
 */
public final class MergeResolveUtil {
    private MergeResolveUtil() {
    }

    public static @Nullable CharSequence tryResolve(CharSequence leftText, CharSequence baseText, CharSequence rightText) {
        return tryResolve(leftText, baseText, rightText, DumbProgressIndicator.INSTANCE);
    }

    public static @Nullable CharSequence tryResolve(
        CharSequence leftText,
        CharSequence baseText,
        CharSequence rightText,
        ProgressIndicator indicator
    ) {
        try {
            CharSequence resolved = new SimpleHelper(leftText, baseText, rightText).execute(ComparisonPolicy.DEFAULT, indicator);
            if (resolved != null) {
                return resolved;
            }
            return new SimpleHelper(leftText, baseText, rightText).execute(ComparisonPolicy.IGNORE_WHITESPACES, indicator);
        }
        catch (DiffTooBigException e) {
            return null;
        }
    }

    public static @Nullable CharSequence tryGreedyResolve(CharSequence leftText, CharSequence baseText, CharSequence rightText) {
        return tryGreedyResolve(leftText, baseText, rightText, DumbProgressIndicator.INSTANCE);
    }

    /**
     * Here we assume, that resolve results are explicitly verified by user and can be safely undone.
     * Thus we trade higher chances of incorrect resolve for higher chances of correct resolve.
     * <p>
     * We're making an assertion, that "A-X-B" and "B-X-A" conflicts should produce equal results.
     * This leads us to conclusion, that insertion-insertion conflicts can't be possibly resolved (if inserted fragments are
     * different), because we don't know the right order of inserted chunks (and sorting them alphabetically or by length makes
     * no sense).
     * <p>
     * deleted-inserted conflicts can be resolved by applying both of them.
     * deleted-deleted conflicts can be resolved by merging deleted intervals.
     * modifications can be considered as "insertion + deletion" and resolved accordingly.
     */
    public static @Nullable CharSequence tryGreedyResolve(
        CharSequence leftText,
        CharSequence baseText,
        CharSequence rightText,
        ProgressIndicator indicator
    ) {
        try {
            CharSequence resolved = new GreedyHelper(leftText, baseText, rightText).execute(ComparisonPolicy.DEFAULT, indicator);
            if (resolved != null) {
                return resolved;
            }
            return new GreedyHelper(leftText, baseText, rightText).execute(ComparisonPolicy.IGNORE_WHITESPACES, indicator);
        }
        catch (DiffTooBigException e) {
            return null;
        }
    }

    private static final class SimpleHelper {
        private final CharSequence myLeftText;
        private final CharSequence myBaseText;
        private final CharSequence myRightText;
        private final List<CharSequence> myTexts;
        private final StringBuilder myNewContent = new StringBuilder();

        private int myLast1;
        private int myLast2;
        private int myLast3;

        private SimpleHelper(CharSequence leftText, CharSequence baseText, CharSequence rightText) {
            myLeftText = leftText;
            myBaseText = baseText;
            myRightText = rightText;
            myTexts = List.of(leftText, baseText, rightText);
        }

        private @Nullable CharSequence execute(ComparisonPolicy policy, ProgressIndicator indicator) {
            List<MergeWordFragment> changes = ByWord.compare(myLeftText, myBaseText, myRightText, policy, indicator);

            for (MergeWordFragment fragment : changes) {
                MergeRange baseRange = nextMergeRange(
                    fragment.getStartOffset(ThreeSide.LEFT),
                    fragment.getStartOffset(ThreeSide.BASE),
                    fragment.getStartOffset(ThreeSide.RIGHT)
                );
                appendBase(baseRange);

                MergeRange conflictRange = nextMergeRange(
                    fragment.getEndOffset(ThreeSide.LEFT),
                    fragment.getEndOffset(ThreeSide.BASE),
                    fragment.getEndOffset(ThreeSide.RIGHT)
                );
                if (!appendConflict(conflictRange, policy)) {
                    return null;
                }
            }

            MergeRange trailingRange = nextMergeRange(myLeftText.length(), myBaseText.length(), myRightText.length());
            appendBase(trailingRange);

            return myNewContent.toString();
        }

        private MergeRange nextMergeRange(int end1, int end2, int end3) {
            MergeRange range = new MergeRange(myLast1, end1, myLast2, end2, myLast3, end3);
            myLast1 = end1;
            myLast2 = end2;
            myLast3 = end3;
            return range;
        }

        private void appendBase(MergeRange range) {
            if (range.isEmpty()) {
                return;
            }

            ComparisonPolicy policy = ComparisonPolicy.DEFAULT;

            if (isUnchangedRange(range, policy)) {
                append(range, ThreeSide.BASE);
            }
            else {
                MergeConflictType type = getConflictType(range, policy);
                if (type.isChange(Side.LEFT)) {
                    append(range, ThreeSide.LEFT);
                }
                else if (type.isChange(Side.RIGHT)) {
                    append(range, ThreeSide.RIGHT);
                }
                else {
                    append(range, ThreeSide.BASE);
                }
            }
        }

        private boolean appendConflict(MergeRange range, ComparisonPolicy policy) {
            MergeConflictType type = getConflictType(range, policy);
            if (type.getDiffType() == TextDiffType.CONFLICT) {
                return false;
            }

            if (type.isChange(Side.LEFT)) {
                append(range, ThreeSide.LEFT);
            }
            else {
                append(range, ThreeSide.RIGHT);
            }
            return true;
        }

        private void append(MergeRange range, ThreeSide side) {
            switch (side) {
                case LEFT -> myNewContent.append(myLeftText, range.start1(), range.end1());
                case BASE -> myNewContent.append(myBaseText, range.start2(), range.end2());
                case RIGHT -> myNewContent.append(myRightText, range.start3(), range.end3());
            }
        }

        private MergeConflictType getConflictType(MergeRange range, ComparisonPolicy policy) {
            return DiffImplUtil.getMergeType(
                side -> isEmpty(range, side),
                (side1, side2) -> compareContents(range, policy, side1, side2)
            );
        }

        private boolean isUnchangedRange(MergeRange range, ComparisonPolicy policy) {
            return compareContents(range, policy, ThreeSide.BASE, ThreeSide.LEFT)
                && compareContents(range, policy, ThreeSide.BASE, ThreeSide.RIGHT);
        }

        private boolean compareContents(MergeRange range, ComparisonPolicy policy, ThreeSide side1, ThreeSide side2) {
            CharSequence content1 = side1.selectNotNull(myTexts).subSequence(startOffset(range, side1), endOffset(range, side1));
            CharSequence content2 = side2.selectNotNull(myTexts).subSequence(startOffset(range, side2), endOffset(range, side2));
            return ComparisonUtil.isEquals(content1, content2, policy);
        }

        private static boolean isEmpty(MergeRange range, ThreeSide side) {
            return startOffset(range, side) == endOffset(range, side);
        }

        private static int startOffset(MergeRange range, ThreeSide side) {
            return side.select(new int[]{range.start1(), range.start2(), range.start3()});
        }

        private static int endOffset(MergeRange range, ThreeSide side) {
            return side.select(new int[]{range.end1(), range.end2(), range.end3()});
        }
    }

    private static final class GreedyHelper {
        private final CharSequence myLeftText;
        private final CharSequence myBaseText;
        private final CharSequence myRightText;
        private final StringBuilder myNewContent = new StringBuilder();

        private int myLastBaseOffset;
        private int myIndex1;
        private int myIndex2;

        private GreedyHelper(CharSequence leftText, CharSequence baseText, CharSequence rightText) {
            myLeftText = leftText;
            myBaseText = baseText;
            myRightText = rightText;
        }

        private @Nullable CharSequence execute(ComparisonPolicy policy, ProgressIndicator indicator) {
            List<DiffFragment> fragments1 = ByWord.compare(myBaseText, myLeftText, policy, indicator);
            List<DiffFragment> fragments2 = ByWord.compare(myBaseText, myRightText, policy, indicator);

            while (true) {
                int changeStart1 = myIndex1 < fragments1.size() ? fragments1.get(myIndex1).getStartOffset1() : -1;
                int changeStart2 = myIndex2 < fragments2.size() ? fragments2.get(myIndex2).getStartOffset1() : -1;

                if (changeStart1 == -1 && changeStart2 == -1) {
                    // no more changes left
                    appendBase(myBaseText.length());
                    break;
                }

                // skip till the next block of changes
                if (changeStart1 != -1 && changeStart2 != -1) {
                    appendBase(Math.min(changeStart1, changeStart2));
                }
                else if (changeStart1 != -1) {
                    appendBase(changeStart1);
                }
                else {
                    appendBase(changeStart2);
                }

                // collect next block of changes, that intersect one another.
                int baseOffsetEnd = myLastBaseOffset;
                int end1 = myIndex1;
                int end2 = myIndex2;

                while (true) {
                    DiffFragment next1 = end1 < fragments1.size() ? fragments1.get(end1) : null;
                    DiffFragment next2 = end2 < fragments2.size() ? fragments2.get(end2) : null;

                    if (next1 != null && next1.getStartOffset1() <= baseOffsetEnd) {
                        baseOffsetEnd = Math.max(baseOffsetEnd, next1.getEndOffset1());
                        end1++;
                        continue;
                    }
                    if (next2 != null && next2.getStartOffset1() <= baseOffsetEnd) {
                        baseOffsetEnd = Math.max(baseOffsetEnd, next2.getEndOffset1());
                        end2++;
                        continue;
                    }
                    break;
                }
                if (myIndex1 == end1 && myIndex2 == end2) {
                    throw new IllegalStateException("No changes in the block at " + myLastBaseOffset);
                }

                CharSequence inserted1 = getInsertedContent(fragments1, myIndex1, end1, Side.LEFT);
                CharSequence inserted2 = getInsertedContent(fragments2, myIndex2, end2, Side.RIGHT);
                myIndex1 = end1;
                myIndex2 = end2;

                // merge and apply deletions
                myLastBaseOffset = baseOffsetEnd;

                // merge and apply non-conflicted insertions
                if (inserted1.isEmpty() && inserted2.isEmpty()) {
                    continue;
                }
                if (inserted2.isEmpty()) {
                    myNewContent.append(inserted1);
                    continue;
                }
                if (inserted1.isEmpty()) {
                    myNewContent.append(inserted2);
                    continue;
                }

                if (ComparisonUtil.isEquals(inserted1, inserted2, policy)) {
                    myNewContent.append(inserted1.length() <= inserted2.length() ? inserted1 : inserted2);
                    continue;
                }

                // we faced conflicting insertions - resolve failed
                return null;
            }

            return myNewContent;
        }

        private void appendBase(int endOffset) {
            if (myLastBaseOffset == endOffset) {
                return;
            }
            myNewContent.append(myBaseText, myLastBaseOffset, endOffset);
            myLastBaseOffset = endOffset;
        }

        private CharSequence getInsertedContent(List<DiffFragment> fragments, int start, int end, Side side) {
            CharSequence text = side.selectNotNull(myLeftText, myRightText);
            CharSequence result = "";
            for (DiffFragment fragment : fragments.subList(start, end)) {
                result = new MergingCharSequence(result, text.subSequence(fragment.getStartOffset2(), fragment.getEndOffset2()));
            }
            return result;
        }
    }
}
