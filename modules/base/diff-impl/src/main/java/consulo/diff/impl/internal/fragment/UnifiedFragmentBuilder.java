/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.diff.impl.internal.fragment;

import consulo.diff.fragment.LineFragment;
import consulo.diff.internal.LineNumberConvertor;
import consulo.diff.util.LineOffsets;
import consulo.diff.util.LineOffsetsUtil;
import consulo.diff.util.LineRange;
import consulo.diff.util.Range;
import consulo.diff.util.Side;
import consulo.document.Document;
import consulo.document.util.TextRange;

import java.util.ArrayList;
import java.util.List;

public abstract class UnifiedFragmentBuilder {
    protected final CharSequence myText1;
    protected final CharSequence myText2;
    protected final LineOffsets myLineOffsets1;
    protected final LineOffsets myLineOffsets2;
    protected final Side myMasterSide;

    protected final StringBuilder myTextBuilder = new StringBuilder();
    protected final List<UnifiedDiffChange> myChanges = new ArrayList<>();
    protected final List<HighlightRange> myRanges = new ArrayList<>();
    protected final LineNumberConvertor.Builder myConvertorBuilder = new LineNumberConvertor.Builder();
    protected final List<LineRange> myChangedLines = new ArrayList<>();

    private int myLastProcessedLine1 = -1;
    private int myLastProcessedLine2 = -1;
    private int myTotalLines = 0;

    protected UnifiedFragmentBuilder(
        CharSequence text1,
        CharSequence text2,
        LineOffsets lineOffsets1,
        LineOffsets lineOffsets2,
        Side masterSide
    ) {
        myText1 = text1;
        myText2 = text2;
        myLineOffsets1 = lineOffsets1;
        myLineOffsets2 = lineOffsets2;
        myMasterSide = masterSide;
    }

    protected UnifiedFragmentBuilder(Document document1, Document document2, Side masterSide) {
        this(
            document1.getImmutableCharSequence(),
            document2.getImmutableCharSequence(),
            LineOffsetsUtil.create(document1),
            LineOffsetsUtil.create(document2),
            masterSide
        );
    }

    protected void finishDocuments() {
        processEquals(myLineOffsets1.getLineCount() - 1, myLineOffsets2.getLineCount() - 1);
    }

    protected int processEquals(int endLine1, int endLine2) {
        int startLine1 = myLastProcessedLine1 + 1;
        int startLine2 = myLastProcessedLine2 + 1;
        myLastProcessedLine1 = endLine1;
        myLastProcessedLine2 = endLine2;

        appendTextMaster(startLine1, startLine2, endLine1, endLine2);
        return myTotalLines;
    }

    protected BlockLineRange processChanged(Range fragment) {
        processEquals(fragment.start1() - 1, fragment.start2() - 1);

        int startLine1 = fragment.start1();
        int endLine1 = fragment.end1() - 1;
        int lines1 = endLine1 - startLine1;

        int startLine2 = fragment.start2();
        int endLine2 = fragment.end2() - 1;
        int lines2 = endLine2 - startLine2;

        int linesBefore = myTotalLines;

        if (lines1 >= 0) {
            int startOffset1 = myLineOffsets1.getLineStart(startLine1);
            int endOffset1 = myLineOffsets1.getLineEnd(endLine1);
            appendText(Side.LEFT, startOffset1, endOffset1, lines1, lines2, startLine1, -1);
        }

        int linesBetween = myTotalLines;

        if (lines2 >= 0) {
            int startOffset2 = myLineOffsets2.getLineStart(startLine2);
            int endOffset2 = myLineOffsets2.getLineEnd(endLine2);
            appendText(Side.RIGHT, startOffset2, endOffset2, lines2, lines2, -1, startLine2);
        }

        int linesAfter = myTotalLines;

        myLastProcessedLine1 = endLine1;
        myLastProcessedLine2 = endLine2;

        return new BlockLineRange(linesBefore, linesBetween, linesAfter);
    }

    protected void reportChange(UnifiedDiffChange change) {
        myChanges.add(change);
        if (!change.isSkipped()) {
            myChangedLines.add(new LineRange(change.getLine1(), change.getLine2()));
        }
    }

    private void appendTextMaster(int startLine1, int startLine2, int endLine1, int endLine2) {
        // The slave-side line matching might be incomplete for non-fair line fragments (@see FairDiffIterable)
        // If it ever became an issue, it could be fixed by explicit fair by-line comparing of "equal" regions

        int lines1 = endLine1 - startLine1;
        int lines2 = endLine2 - startLine2;
        if (myMasterSide.select(lines1, lines2) >= 0) {
            int startOffset = myMasterSide.isLeft() ? myLineOffsets1.getLineStart(startLine1) : myLineOffsets2.getLineStart(startLine2);
            int endOffset = myMasterSide.isLeft() ? myLineOffsets1.getLineEnd(endLine1) : myLineOffsets2.getLineEnd(endLine2);

            appendText(myMasterSide, startOffset, endOffset, lines1, lines2, startLine1, startLine2);
        }
    }

    private void appendText(Side side, int offset1, int offset2, int lines1, int lines2, int startLine1, int startLine2) {
        int lines = side.select(lines1, lines2);
        boolean notEmpty = lines >= 0;

        int appendix = notEmpty ? 1 : 0;
        if (startLine1 != -1) {
            myConvertorBuilder.put1(myTotalLines, startLine1, lines + appendix);
        }
        if (startLine2 != -1) {
            myConvertorBuilder.put2(myTotalLines, startLine2, lines + appendix);
        }

        if (notEmpty) {
            LineOffsets lineOffsets = side.selectNotNull(myLineOffsets1, myLineOffsets2);
            CharSequence text = side.selectNotNull(myText1, myText2);

            int newline = lineOffsets.getTextLength() > offset2 + 1 ? 1 : 0;
            TextRange base = new TextRange(myTextBuilder.length(), myTextBuilder.length() + offset2 - offset1 + newline);
            TextRange changed = new TextRange(offset1, offset2 + newline);
            myRanges.add(new HighlightRange(side, base, changed));

            myTextBuilder.append(text.subSequence(offset1, offset2));
            myTextBuilder.append('\n');

            myTotalLines += lines + 1;
        }
    }

    public static Range asLineRange(LineFragment fragment) {
        return new Range(fragment.getStartLine1(), fragment.getEndLine1(), fragment.getStartLine2(), fragment.getEndLine2());
    }

    protected static class BlockLineRange {
        public final int blockStart;
        public final int insertedStart;
        public final int blockEnd;

        public BlockLineRange(int blockStart, int insertedStart, int blockEnd) {
            this.blockStart = blockStart;
            this.insertedStart = insertedStart;
            this.blockEnd = blockEnd;
        }
    }
}
