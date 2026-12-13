/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.diff.internal;

import consulo.application.Application;
import consulo.application.progress.ProgressIndicator;
import consulo.codeEditor.*;
import consulo.dataContext.DataProvider;
import consulo.diff.DiffComputer;
import consulo.diff.DiffContext;
import consulo.diff.DiffTool;
import consulo.diff.DiffUserDataKeys;
import consulo.diff.SuppressiveDiffTool;
import consulo.diff.comparison.ByWord;
import consulo.diff.comparison.ComparisonManager;
import consulo.diff.comparison.ComparisonPolicy;
import consulo.diff.content.DiffContent;
import consulo.diff.content.FileContent;
import consulo.diff.localize.DiffLocalize;
import consulo.diff.fragment.DiffFragment;
import consulo.diff.fragment.LineFragment;
import consulo.diff.fragment.MergeLineFragment;
import consulo.diff.request.ContentDiffRequest;
import consulo.diff.request.DiffRequest;
import consulo.diff.util.*;
import consulo.document.Document;
import consulo.document.DocumentReference;
import consulo.document.DocumentReferenceManager;
import consulo.document.FileDocumentManager;
import consulo.document.event.DocumentEvent;
import consulo.document.internal.DocumentEx;
import consulo.document.util.TextRange;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.image.Image;
import consulo.undoRedo.*;
import consulo.undoRedo.builder.RunnableCommandBuilder;
import consulo.undoRedo.internal.builder.WrappableRunnableCommandBuilder;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.dataholder.Key;
import consulo.util.dataholder.UserDataHolder;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ThreeState;
import consulo.virtualFileSystem.ReadonlyStatusHandler;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

public class DiffImplUtil {
    private static final Logger LOG = Logger.getInstance(DiffImplUtil.class);

    public static final String DIFF_CONFIG = "diff.xml";

    //
    // Editor
    //

    public static boolean isDiffEditor(Editor editor) {
        return editor.getEditorKind() == EditorKind.DIFF;
    }

    public static void setFoldingModelSupport(EditorEx editor) {
        editor.getSettings().setFoldingOutlineShown(true);
        editor.getSettings().setAutoCodeFoldingEnabled(false);
        editor.getColorsScheme().setAttributes(EditorColors.FOLDED_TEXT_ATTRIBUTES, null);
    }

    public static EditorEx createEditor(Document document, @Nullable Project project, boolean isViewer) {
        return createEditor(document, project, isViewer, false);
    }

    public static EditorEx createEditor(Document document, @Nullable Project project, boolean isViewer, boolean enableFolding) {
        EditorFactory factory = EditorFactory.getInstance();
        EditorEx editor = (EditorEx) (isViewer
            ? factory.createViewer(document, project, EditorKind.DIFF)
            : factory.createEditor(document, project, EditorKind.DIFF));

        editor.getSettings().setShowIntentionBulb(false);
        editor.getMarkupModel().setErrorStripeVisible(true);
        editor.getGutterComponentEx().setShowDefaultGutterPopup(false);

        if (enableFolding) {
            setFoldingModelSupport(editor);
        }
        else {
            editor.getSettings().setFoldingOutlineShown(false);
            editor.getFoldingModel().setFoldingEnabled(false);
        }

        return editor;
    }

    public static boolean isMirrored(Editor editor) {
        return editor instanceof EditorEx editorEx && editorEx.getVerticalScrollbarOrientation() == EditorEx.VERTICAL_SCROLLBAR_LEFT;
    }

    //
    // Scrolling
    //

    public static void moveCaret(@Nullable Editor editor, int line) {
        if (editor == null) {
            return;
        }
        editor.getCaretModel().removeSecondaryCarets();
        editor.getCaretModel().moveToLogicalPosition(new LogicalPosition(line, 0));
    }

    public static void scrollEditor(@Nullable Editor editor, int line, boolean animated) {
        scrollEditor(editor, line, 0, animated);
    }

    public static void scrollEditor(@Nullable Editor editor, int line, int column, boolean animated) {
        if (editor == null) {
            return;
        }
        editor.getCaretModel().removeSecondaryCarets();
        editor.getCaretModel().moveToLogicalPosition(new LogicalPosition(line, column));
        scrollToCaret(editor, animated);
    }

    public static void scrollToCaret(@Nullable Editor editor, boolean animated) {
        if (editor == null) {
            return;
        }
        if (!animated) {
            editor.getScrollingModel().disableAnimation();
        }
        editor.getScrollingModel().scrollToCaret(ScrollType.CENTER);
        if (!animated) {
            editor.getScrollingModel().enableAnimation();
        }
    }

    public static LogicalPosition getCaretPosition(@Nullable Editor editor) {
        return editor != null ? editor.getCaretModel().getLogicalPosition() : new LogicalPosition(0, 0);
    }

    //
    // Icons
    //

    public static Image getArrowIcon(Side sourceSide) {
        return sourceSide.select(PlatformIconGroup.diffArrowright(), PlatformIconGroup.diffArrow());
    }

    public static Image getArrowDownIcon(Side sourceSide) {
        return sourceSide.select(PlatformIconGroup.diffArrowright(), PlatformIconGroup.diffArrowleftdown());
    }

    //
    // UI
    //

    public static void addActionBlock(DefaultActionGroup group, AnAction... actions) {
        addActionBlock(group, Arrays.asList(actions));
    }

    public static void addActionBlock(DefaultActionGroup group, @Nullable List<? extends AnAction> actions) {
        if (actions == null || actions.isEmpty()) {
            return;
        }
        group.addSeparator();

        AnAction[] children = group.getChildren(null);
        for (AnAction action : actions) {
            if (!ArrayUtil.contains(action, children)) {
                group.add(action);
            }
        }
    }

    public static String getSettingsConfigurablePath() {
        return "Settings | Tools | Diff";
    }

    public static String createTooltipText(String text, @Nullable String appendix) {
        StringBuilder result = new StringBuilder();
        result.append("<html><body>");
        result.append(text);
        if (appendix != null) {
            result.append("<br><div style='margin-top: 5px'><font size='2'>");
            result.append(appendix);
            result.append("</font></div>");
        }
        result.append("</body></html>");
        return result.toString();
    }

    public static String createNotificationText(String text, @Nullable String appendix) {
        StringBuilder result = new StringBuilder();
        result.append("<html><body>");
        result.append(text);
        if (appendix != null) {
            result.append("<br><span style='color:gray'><small>");
            result.append(appendix);
            result.append("</small></span>");
        }
        result.append("</body></html>");
        return result.toString();
    }

    public static List<LineFragment> compare(
        DiffRequest request,
        CharSequence text1,
        CharSequence text2,
        DiffConfig config,
        ProgressIndicator indicator
    ) {
        indicator.checkCanceled();

        DiffComputer diffComputer = request.getUserData(DiffUserDataKeys.CUSTOM_DIFF_COMPUTER);

        List<LineFragment> fragments;
        if (diffComputer != null) {
            fragments = diffComputer.compute(text1, text2, config.policy, config.innerFragments, indicator);
        }
        else {
            if (config.innerFragments) {
                fragments = ComparisonManager.getInstance().compareLinesInner(text1, text2, config.policy, indicator);
            }
            else {
                fragments = ComparisonManager.getInstance().compareLines(text1, text2, config.policy, indicator);
            }
        }

        indicator.checkCanceled();
        return ComparisonManager.getInstance()
            .processBlocks(fragments, text1, text2, config.policy, config.squashFragments, config.trimFragments);
    }

    public static @Nullable MergeInnerDifferences compareThreesideInner(
        List<CharSequence> chunks,
        ComparisonPolicy comparisonPolicy,
        ProgressIndicator indicator
    ) {
        if (chunks.get(0) == null && chunks.get(1) == null && chunks.get(2) == null) {
            return null; // ---
        }

        if (comparisonPolicy == ComparisonPolicy.IGNORE_WHITESPACES) {
            if (isChunksEquals(chunks.get(0), chunks.get(1), comparisonPolicy) &&
                isChunksEquals(chunks.get(0), chunks.get(2), comparisonPolicy)) {
                // whitespace-only changes, ex: empty lines added/removed
                return new MergeInnerDifferences(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
            }
        }

        if (chunks.get(0) == null && chunks.get(1) == null ||
            chunks.get(0) == null && chunks.get(2) == null ||
            chunks.get(1) == null && chunks.get(2) == null) { // =--, -=-, --=
            return null;
        }

        if (chunks.get(0) != null && chunks.get(1) != null && chunks.get(2) != null) { // ===
            List<DiffFragment> fragments1 = ByWord.compare(chunks.get(1), chunks.get(0), comparisonPolicy, indicator);
            List<DiffFragment> fragments2 = ByWord.compare(chunks.get(1), chunks.get(2), comparisonPolicy, indicator);

            List<TextRange> left = new ArrayList<>();
            List<TextRange> base = new ArrayList<>();
            List<TextRange> right = new ArrayList<>();

            for (DiffFragment wordFragment : fragments1) {
                base.add(new TextRange(wordFragment.getStartOffset1(), wordFragment.getEndOffset1()));
                left.add(new TextRange(wordFragment.getStartOffset2(), wordFragment.getEndOffset2()));
            }

            for (DiffFragment wordFragment : fragments2) {
                base.add(new TextRange(wordFragment.getStartOffset1(), wordFragment.getEndOffset1()));
                right.add(new TextRange(wordFragment.getStartOffset2(), wordFragment.getEndOffset2()));
            }

            return new MergeInnerDifferences(left, base, right);
        }

        // ==-, =-=, -==
        ThreeSide side1 = chunks.get(0) != null ? ThreeSide.LEFT : ThreeSide.BASE;
        ThreeSide side2 = chunks.get(2) != null ? ThreeSide.RIGHT : ThreeSide.BASE;
        CharSequence chunk1 = side1.select(chunks);
        CharSequence chunk2 = side2.select(chunks);

        List<DiffFragment> wordConflicts = ByWord.compare(chunk1, chunk2, comparisonPolicy, indicator);

        List<List<TextRange>> textRanges = ThreeSide.map(side -> {
            if (side == side1) {
                return ContainerUtil.map(wordConflicts, fragment -> new TextRange(fragment.getStartOffset1(), fragment.getEndOffset1()));
            }
            if (side == side2) {
                return ContainerUtil.map(wordConflicts, fragment -> new TextRange(fragment.getStartOffset2(), fragment.getEndOffset2()));
            }
            return null;
        });

        return new MergeInnerDifferences(textRanges.get(0), textRanges.get(1), textRanges.get(2));
    }

    private static boolean isChunksEquals(
        @Nullable CharSequence chunk1,
        @Nullable CharSequence chunk2,
        ComparisonPolicy comparisonPolicy
    ) {
        if (chunk1 == null) {
            chunk1 = "";
        }
        if (chunk2 == null) {
            chunk2 = "";
        }
        return ComparisonManager.getInstance().isEquals(chunk1, chunk2, comparisonPolicy);
    }

    public static <T> int[] getSortedIndexes(List<T> values, Comparator<T> comparator) {
        List<Integer> indexes = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            indexes.add(i);
        }

        ContainerUtil.sort(indexes, (i1, i2) -> {
            T val1 = values.get(indexes.get(i1));
            T val2 = values.get(indexes.get(i2));
            return comparator.compare(val1, val2);
        });

        return ArrayUtil.toIntArray(indexes);
    }

    public static int[] invertIndexes(int[] indexes) {
        int[] inverted = new int[indexes.length];
        for (int i = 0; i < indexes.length; i++) {
            inverted[indexes[i]] = i;
        }
        return inverted;
    }

    //
    // Document modification
    //

    public static BitSet getSelectedLines(Editor editor) {
        Document document = editor.getDocument();
        int totalLines = getLineCount(document);
        BitSet lines = new BitSet(totalLines + 1);

        for (Caret caret : editor.getCaretModel().getAllCarets()) {
            if (caret.hasSelection()) {
                int line1 = editor.offsetToLogicalPosition(caret.getSelectionStart()).line;
                int line2 = editor.offsetToLogicalPosition(caret.getSelectionEnd()).line;
                lines.set(line1, line2 + 1);
                if (caret.getSelectionEnd() == document.getTextLength()) {
                    lines.set(totalLines);
                }
            }
            else {
                lines.set(caret.getLogicalPosition().line);
                if (caret.getOffset() == document.getTextLength()) {
                    lines.set(totalLines);
                }
            }
        }

        return lines;
    }

    public static boolean isSelectedByLine(int line, int line1, int line2) {
        return line1 == line2 && line == line1
            || line >= line1 && line < line2;
    }

    public static boolean isSelectedByLine(BitSet selected, int line1, int line2) {
        if (line1 == line2) {
            return selected.get(line1);
        }
        else {
            int next = selected.nextSetBit(line1);
            return next != -1 && next < line2;
        }
    }

    private static void deleteLines(Document document, int line1, int line2) {
        TextRange range = getLinesRange(document, line1, line2);
        int offset1 = range.getStartOffset();
        int offset2 = range.getEndOffset();

        if (offset1 > 0) {
            offset1--;
        }
        else if (offset2 < document.getTextLength()) {
            offset2++;
        }
        document.deleteString(offset1, offset2);
    }

    private static void insertLines(Document document, int line, CharSequence text) {
        if (line == getLineCount(document)) {
            document.insertString(document.getTextLength(), "\n" + text);
        }
        else {
            document.insertString(document.getLineStartOffset(line), text + "\n");
        }
    }

    private static void replaceLines(Document document, int line1, int line2, CharSequence text) {
        TextRange currentTextRange = getLinesRange(document, line1, line2);
        int offset1 = currentTextRange.getStartOffset();
        int offset2 = currentTextRange.getEndOffset();

        document.replaceString(offset1, offset2, text);
    }

    public static void applyModification(Document document, int line1, int line2, List<? extends CharSequence> newLines) {
        if (line1 == line2 && newLines.isEmpty()) {
            return;
        }
        if (line1 == line2) {
            insertLines(document, line1, StringUtil.join(newLines, "\n"));
        }
        else if (newLines.isEmpty()) {
            deleteLines(document, line1, line2);
        }
        else {
            replaceLines(document, line1, line2, StringUtil.join(newLines, "\n"));
        }
    }

    public static void applyModification(Document document1, int line1, int line2, Document document2, int oLine1, int oLine2) {
        if (line1 == line2 && oLine1 == oLine2) {
            return;
        }
        if (line1 == line2) {
            insertLines(document1, line1, getLinesContent(document2, oLine1, oLine2));
        }
        else if (oLine1 == oLine2) {
            deleteLines(document1, line1, line2);
        }
        else {
            replaceLines(document1, line1, line2, getLinesContent(document2, oLine1, oLine2));
        }
    }

    public static String applyModification(CharSequence text,
                                           LineOffsets lineOffsets,
                                           CharSequence otherText,
                                           LineOffsets otherLineOffsets,
                                           List<? extends Range> ranges) {
        return new Object() {
            private final StringBuilder myStringBuilder = new StringBuilder();
            private boolean myIsEmpty = true;

            public String execute() {
                int lastLine = 0;

                for (Range range : ranges) {
                    CharSequence newChunkContent = DiffRangeUtil.getLinesContent(otherText, otherLineOffsets, range.start2(), range.end2());

                    appendOriginal(lastLine, range.start1());
                    append(newChunkContent, range.end2() - range.start2());

                    lastLine = range.end1();
                }

                appendOriginal(lastLine, lineOffsets.getLineCount());

                return myStringBuilder.toString();
            }

            private void appendOriginal(int start, int end) {
                append(DiffRangeUtil.getLinesContent(text, lineOffsets, start, end), end - start);
            }

            private void append(CharSequence content, int lineCount) {
                if (lineCount > 0 && !myIsEmpty) {
                    myStringBuilder.append('\n');
                }
                myStringBuilder.append(content);
                myIsEmpty &= lineCount == 0;
            }
        }.execute();
    }

    public static void clearLineModificationFlags(Document document, int startLine, int endLine) {
        if (document.getTextLength() == 0) {
            return;  // empty document has no lines
        }
        if (startLine == endLine) {
            return;
        }
        ((DocumentEx) document).clearLineModificationFlags(startLine, endLine);
    }

    public static CharSequence getLinesContent(Document document, int line1, int line2) {
        TextRange otherRange = getLinesRange(document, line1, line2);
        return document.getImmutableCharSequence().subSequence(otherRange.getStartOffset(), otherRange.getEndOffset());
    }

    /**
     * Return affected range, without non-internal newlines
     * <p/>
     * we consider '\n' not as a part of line, but a separator between lines
     * ex: if last line is not empty, the last symbol will not be '\n'
     */
    public static TextRange getLinesRange(Document document, int line1, int line2) {
        return getLinesRange(document, line1, line2, false);
    }

    public static TextRange getLinesRange(Document document, int line1, int line2, boolean includeNewline) {
        if (line1 == line2) {
            int lineStartOffset = line1 < getLineCount(document) ? document.getLineStartOffset(line1) : document.getTextLength();
            return new TextRange(lineStartOffset, lineStartOffset);
        }
        else {
            int startOffset = document.getLineStartOffset(line1);
            int endOffset = document.getLineEndOffset(line2 - 1);
            if (includeNewline && endOffset < document.getTextLength()) {
                endOffset++;
            }
            return new TextRange(startOffset, endOffset);
        }
    }

    public static int getOffset(Document document, int line, int column) {
        if (line < 0) {
            return 0;
        }
        if (line >= getLineCount(document)) {
            return document.getTextLength();
        }

        int start = document.getLineStartOffset(line);
        int end = document.getLineEndOffset(line);
        return Math.min(start + column, end);
    }

    public static int getLineCount(Document document) {
        return Math.max(document.getLineCount(), 1);
    }

    public static LocalizeValue getStatusText(int totalCount, int excludedCount, ThreeState isContentsEqual) {
        if (totalCount == 0 && isContentsEqual == ThreeState.NO) {
            return DiffLocalize.diffAllDifferencesIgnoredText();
        }
        LocalizeValue message = DiffLocalize.diffCountDifferencesStatusText(totalCount - excludedCount);
        if (excludedCount > 0) {
            message = LocalizeValue.join(
                message,
                LocalizeValue.space(),
                DiffLocalize.diffInactiveCountDifferencesStatusText(excludedCount)
            );
        }
        return message;
    }

    public static int lineToY(Editor editor, int line) {
        Document document = editor.getDocument();
        if (line >= getLineCount(document)) {
            int y = lineToY(editor, getLineCount(document) - 1);
            return y + editor.getLineHeight() * (line - getLineCount(document) + 1);
        }
        return editor.logicalPositionToXY(editor.offsetToLogicalPosition(document.getLineStartOffset(line))).y;
    }

    public static List<String> getLines(Document document) {
        return getLines(document, 0, getLineCount(document));
    }

    public static List<String> getLines(Document document, int startLine, int endLine) {
        if (startLine < 0 || startLine > endLine || endLine > getLineCount(document)) {
            throw new IndexOutOfBoundsException(String.format(
                "Wrong line range: [%d, %d); lineCount: '%d'",
                startLine,
                endLine,
                document.getLineCount()
            ));
        }

        List<String> result = new ArrayList<>();
        for (int i = startLine; i < endLine; i++) {
            int start = document.getLineStartOffset(i);
            int end = document.getLineEndOffset(i);
            result.add(document.getText(new TextRange(start, end)));
        }
        return result;
    }

    //
    // Updating ranges on change
    //

    public static LineRange getAffectedLineRange(DocumentEvent e) {
        int line1 = e.getDocument().getLineNumber(e.getOffset());
        int line2 = e.getDocument().getLineNumber(e.getOffset() + e.getOldLength()) + 1;
        return new LineRange(line1, line2);
    }

    public static int countLinesShift(DocumentEvent e) {
        return StringUtil.countNewLines(e.getNewFragment()) - StringUtil.countNewLines(e.getOldFragment());
    }

    public static UpdatedLineRange updateRangeOnModification(int start, int end, int changeStart, int changeEnd, int shift) {
        return updateRangeOnModification(start, end, changeStart, changeEnd, shift, false);
    }

    public static UpdatedLineRange updateRangeOnModification(
        int start,
        int end,
        int changeStart,
        int changeEnd,
        int shift,
        boolean greedy
    ) {
        if (end <= changeStart) { // change before
            return new UpdatedLineRange(start, end, false);
        }
        if (start >= changeEnd) { // change after
            return new UpdatedLineRange(start + shift, end + shift, false);
        }

        if (start <= changeStart && end >= changeEnd) { // change inside
            return new UpdatedLineRange(start, end + shift, false);
        }

        // range is damaged. We don't know new boundaries.
        // But we can try to return approximate new position
        int newChangeEnd = changeEnd + shift;

        if (start >= changeStart && end <= changeEnd) { // fully inside change
            return greedy ? new UpdatedLineRange(changeStart, newChangeEnd, true) :
                new UpdatedLineRange(newChangeEnd, newChangeEnd, true);
        }

        if (start < changeStart) { // bottom boundary damaged
            return greedy ? new UpdatedLineRange(start, newChangeEnd, true) :
                new UpdatedLineRange(start, changeStart, true);
        }
        else { // top boundary damaged
            return greedy ? new UpdatedLineRange(changeStart, end + shift, true) :
                new UpdatedLineRange(newChangeEnd, end + shift, true);
        }
    }

    public static class UpdatedLineRange {
        public final int startLine;
        public final int endLine;
        public final boolean damaged;

        public UpdatedLineRange(int startLine, int endLine, boolean damaged) {
            this.startLine = startLine;
            this.endLine = endLine;
            this.damaged = damaged;
        }
    }

    //
    // Types
    //

    public static TextDiffType getLineDiffType(LineFragment fragment) {
        boolean left = fragment.getStartLine1() != fragment.getEndLine1();
        boolean right = fragment.getStartLine2() != fragment.getEndLine2();
        return getDiffType(left, right);
    }

    public static TextDiffType getDiffType(DiffFragment fragment) {
        boolean left = fragment.getEndOffset1() != fragment.getStartOffset1();
        boolean right = fragment.getEndOffset2() != fragment.getStartOffset2();
        return getDiffType(left, right);
    }

    public static TextDiffType getDiffType(boolean hasDeleted, boolean hasInserted) {
        if (hasDeleted && hasInserted) {
            return TextDiffType.MODIFIED;
        }
        else if (hasDeleted) {
            return TextDiffType.DELETED;
        }
        else if (hasInserted) {
            return TextDiffType.INSERTED;
        }
        else {
            LOG.error("Diff fragment should not be empty");
            return TextDiffType.MODIFIED;
        }
    }

    public static MergeConflictType getMergeType(Predicate<ThreeSide> emptiness, BiPredicate<ThreeSide, ThreeSide> equality) {
        boolean isLeftEmpty = emptiness.test(ThreeSide.LEFT);
        boolean isBaseEmpty = emptiness.test(ThreeSide.BASE);
        boolean isRightEmpty = emptiness.test(ThreeSide.RIGHT);
        assert !isLeftEmpty || !isBaseEmpty || !isRightEmpty;

        if (isBaseEmpty) {
            if (isLeftEmpty) { // --=
                return new MergeConflictType(TextDiffType.INSERTED, false, true);
            }
            else if (isRightEmpty) { // =--
                return new MergeConflictType(TextDiffType.INSERTED, true, false);
            }
            else { // =-=
                boolean equalModifications = equality.test(ThreeSide.LEFT, ThreeSide.RIGHT);
                return new MergeConflictType(equalModifications ? TextDiffType.INSERTED : TextDiffType.CONFLICT);
            }
        }
        else if (isLeftEmpty && isRightEmpty) { // -=-
            return new MergeConflictType(TextDiffType.DELETED);
        }
        else { // -==, ==-, ===
            boolean unchangedLeft = equality.test(ThreeSide.BASE, ThreeSide.LEFT);
            boolean unchangedRight = equality.test(ThreeSide.BASE, ThreeSide.RIGHT);
            assert !unchangedLeft || !unchangedRight;

            if (unchangedLeft) {
                return new MergeConflictType(isRightEmpty ? TextDiffType.DELETED : TextDiffType.MODIFIED, false, true);
            }
            if (unchangedRight) {
                return new MergeConflictType(isLeftEmpty ? TextDiffType.DELETED : TextDiffType.MODIFIED, true, false);
            }

            boolean equalModifications = equality.test(ThreeSide.LEFT, ThreeSide.RIGHT);
            return new MergeConflictType(equalModifications ? TextDiffType.MODIFIED : TextDiffType.CONFLICT);
        }
    }

    public static MergeConflictType getLineMergeType(
        MergeLineFragment fragment,
        List<? extends Document> documents,
        ComparisonPolicy policy
    ) {
        return getMergeType(
            (side) -> isLineMergeIntervalEmpty(fragment, side),
            (side1, side2) -> compareLineMergeContents(fragment, documents, policy, side1, side2)
        );
    }

    private static boolean compareLineMergeContents(
        MergeLineFragment fragment,
        List<? extends Document> documents,
        ComparisonPolicy policy,
        ThreeSide side1,
        ThreeSide side2
    ) {
        int start1 = fragment.getStartLine(side1);
        int end1 = fragment.getEndLine(side1);
        int start2 = fragment.getStartLine(side2);
        int end2 = fragment.getEndLine(side2);

        if (end2 - start2 != end1 - start1) {
            return false;
        }

        Document document1 = side1.select(documents);
        Document document2 = side2.select(documents);

        for (int i = 0; i < end1 - start1; i++) {
            int line1 = start1 + i;
            int line2 = start2 + i;

            CharSequence content1 = getLinesContent(document1, line1, line1 + 1);
            CharSequence content2 = getLinesContent(document2, line2, line2 + 1);
            if (!ComparisonManager.getInstance().isEquals(content1, content2, policy)) {
                return false;
            }
        }

        return true;
    }

    private static boolean isLineMergeIntervalEmpty(MergeLineFragment fragment, ThreeSide side) {
        return fragment.getStartLine(side) == fragment.getEndLine(side);
    }

    //
    // Writable
    //

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    public static <R> RunnableCommandBuilder<R, ? extends RunnableCommandBuilder> newWriteCommand() {
        RunnableCommandBuilder<R, ? extends RunnableCommandBuilder> commandBuilder =
            CommandProcessor.getInstance().<R>newCommand()
                .inWriteAction();

        return ((WrappableRunnableCommandBuilder<R, ?>) commandBuilder).innerWrap(runnable -> {
            CommandDescriptor descriptor = commandBuilder.build(runnable);
            if (!makeWritable(descriptor.project(), descriptor.document())) {
                VirtualFile file = FileDocumentManager.getInstance().getFile(descriptor.document());
                LOG.warn("Document is read-only" + (file != null ? ": " + file.getPresentableName() : ""));
                return;
            }
            runnable.run();
        });
    }

    @RequiredUIAccess
    public static boolean executeWriteCommand(@Nullable Project project,
                                              Document document,
                                              LocalizeValue commandName,
                                              @Nullable String commandGroupId,
                                              UndoConfirmationPolicy confirmationPolicy,
                                              boolean underBulkUpdate,
                                              boolean shouldRecordCommandForActiveDocument,
                                              Runnable task) {
        if (!makeWritable(project, document)) {
            VirtualFile file = FileDocumentManager.getInstance().getFile(document);
            String warning = "Document is read-only";
            if (file != null) {
                warning += ": " + file.getPresentableName();
                if (!file.isValid()) {
                    warning += " (invalid)";
                }
            }
            LOG.warn(warning);
            return false;
        }

        CommandProcessor.getInstance().newCommand()
            .project(project)
            .document(document)
            .name(commandName)
            .groupId(commandGroupId)
            .undoConfirmationPolicy(confirmationPolicy)
            .shouldRecordActionForActiveDocument(shouldRecordCommandForActiveDocument)
            .inWriteAction()
            .inBulkUpdateIf(underBulkUpdate)
            .run(task);
        return true;
    }

    @Deprecated(forRemoval = true)
    @RequiredUIAccess
    public static void executeWriteCommand(
        @Nullable Project project,
        Document document,
        @Nullable String commandName,
        @Nullable String commandGroupId,
        UndoConfirmationPolicy confirmationPolicy,
        boolean underBulkUpdate,
        Runnable task
    ) {
        CommandProcessor.getInstance().newCommand()
            .project(project)
            .document(document)
            .name(LocalizeValue.ofNullable(commandName))
            .groupId(commandGroupId)
            .undoConfirmationPolicy(confirmationPolicy)
            .inWriteAction()
            .inBulkUpdateIf(underBulkUpdate)
            .run(task);
    }

    @Deprecated(forRemoval = true)
    @RequiredUIAccess
    public static void executeWriteCommand(Document document, @Nullable Project project, @Nullable String commandName, Runnable task) {
        CommandProcessor.getInstance().newCommand()
            .project(project)
            .document(document)
            .name(LocalizeValue.ofNullable(commandName))
            .inWriteAction()
            .run(task);
    }

    public static boolean isEditable(Editor editor) {
        return !editor.isViewer() && canMakeWritable(editor.getDocument());
    }

    public static boolean canMakeWritable(Document document) {
        if (document.isWritable()) {
            return true;
        }
        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        return file != null && file.isValid() && file.isInLocalFileSystem() && !file.isWritable();
    }

    @RequiredUIAccess
    public static boolean makeWritable(@Nullable Project project, Document document) {
        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        if (file == null || !file.isValid()) {
            return document.isWritable();
        }
        return makeWritable(project, file) && document.isWritable();
    }

    @RequiredUIAccess
    public static boolean makeWritable(@Nullable Project project, VirtualFile file) {
        if (project == null) {
            project = ProjectManager.getInstance().getDefaultProject();
        }
        return !ReadonlyStatusHandler.getInstance(project).ensureFilesWritable(file).hasReadonlyFiles();
    }

    public static void putNonundoableOperation(@Nullable Project project, Document document) {
        UndoManager undoManager = project != null ? ProjectUndoManager.getInstance(project) : ApplicationUndoManager.getInstance();
        if (undoManager != null) {
            DocumentReference ref = DocumentReferenceManager.getInstance().create(document);
            undoManager.nonundoableActionPerformed(ref, false);
        }
    }

    /**
     * Difference with {@link VirtualFileUtil#markDirtyAndRefresh} is that refresh from VirtualFileUtil
     * will be performed with ModalityState.NON_MODAL.
     */
    public static void markDirtyAndRefresh(boolean async, boolean recursive, boolean reloadChildren, VirtualFile... files) {
        ModalityState modalityState = Application.get().getDefaultModalityState();
        VirtualFileUtil.markDirty(recursive, reloadChildren, files);
        RefreshQueue.getInstance().refresh(async, recursive, null, modalityState, files);
    }

    public static <T> UserDataHolderBase createUserDataHolder(Key<T> key, @Nullable T value) {
        UserDataHolderBase holder = new UserDataHolderBase();
        holder.putUserData(key, value);
        return holder;
    }

    public static boolean isUserDataFlagSet(Key<Boolean> key, UserDataHolder... holders) {
        for (UserDataHolder holder : holders) {
            if (holder == null) {
                continue;
            }
            Boolean data = holder.getUserData(key);
            if (data != null) {
                return data;
            }
        }
        return false;
    }

    public static <T> T getUserData(@Nullable UserDataHolder first, @Nullable UserDataHolder second, Key<T> key) {
        if (first != null) {
            T data = first.getUserData(key);
            if (data != null) {
                return data;
            }
        }
        if (second != null) {
            T data = second.getUserData(key);
            if (data != null) {
                return data;
            }
        }
        return null;
    }

    public static @Nullable VirtualFile getVirtualFile(ContentDiffRequest request, Side currentSide) {
        List<DiffContent> contents = request.getContents();
        if (currentSide.select(contents) instanceof FileContent content1) {
            return content1.getFile();
        }
        if (currentSide.other().select(contents) instanceof FileContent content2) {
            return content2.getFile();
        }
        return null;
    }

    public static @Nullable VirtualFile getVirtualFile(ContentDiffRequest request, ThreeSide currentSide) {
        List<DiffContent> contents = request.getContents();
        if (currentSide.select(contents) instanceof FileContent content1) {
            return content1.getFile();
        }
        if (ThreeSide.BASE.select(contents) instanceof FileContent content2) {
            return content2.getFile();
        }
        return null;
    }

    public static @Nullable Object getData(@Nullable DataProvider provider, @Nullable DataProvider fallbackProvider, Key<?> dataId) {
        if (provider != null) {
            Object data = provider.getData(dataId);
            if (data != null) {
                return data;
            }
        }
        if (fallbackProvider != null) {
            Object data = fallbackProvider.getData(dataId);
            if (data != null) {
                return data;
            }
        }
        return null;
    }

    public static DiffSettingsHolder.DiffSettings getDiffSettings(DiffContext context) {
        DiffSettingsHolder.DiffSettings settings = context.getUserData(DiffSettingsHolder.KEY);
        if (settings == null) {
            settings = DiffSettingsHolder.DiffSettings.getSettings(context.getUserData(DiffUserDataKeys.PLACE));
            context.putUserData(DiffSettingsHolder.KEY, settings);
        }
        return settings;
    }

    //
    // Tools
    //

    public static <T extends DiffTool> List<T> filterSuppressedTools(List<T> tools) {
        if (tools.size() < 2) {
            return tools;
        }

        List<Class<? extends DiffTool>> suppressedTools = new ArrayList<>();
        for (T tool : tools) {
            try {
                if (tool instanceof SuppressiveDiffTool suppressiveDiffTool) {
                    suppressedTools.addAll(suppressiveDiffTool.getSuppressedTools());
                }
            }
            catch (Throwable e) {
                LOG.error(e);
            }
        }

        if (suppressedTools.isEmpty()) {
            return tools;
        }

        List<T> filteredTools = ContainerUtil.filter(tools, tool -> !suppressedTools.contains(tool.getClass()));
        return filteredTools.isEmpty() ? tools : filteredTools;
    }

    public static @Nullable DiffTool findToolSubstitutor(DiffTool tool, DiffContext context, DiffRequest request) {
        return Application.get().getExtensionPoint(DiffToolSubstitutor.class).computeSafeIfAny(substitutor -> {
            DiffTool replacement = substitutor.getReplacement(tool, context, request);
            if (replacement == null) {
                return null;
            }

            boolean canShow = replacement.canShow(context, request);
            if (!canShow) {
                LOG.error("DiffTool substitutor returns invalid tool");
                return null;
            }

            return replacement;
        });
    }

    public static boolean isFromShortcut(AnActionEvent e) {
        String place = e.getPlace();
        return ActionPlaces.KEYBOARD_SHORTCUT.equals(place) || ActionPlaces.MOUSE_SHORTCUT.equals(place);
    }

    public static int lineToOffset(Editor editor, int line) {
        Document document = editor.getDocument();
        return line == getLineCount(document) ? document.getTextLength() : document.getLineStartOffset(line);
    }

    //
    // Helpers
    //

    public static class DiffConfig {
        public final ComparisonPolicy policy;
        public final boolean innerFragments;
        public final boolean squashFragments;
        public final boolean trimFragments;

        public DiffConfig(ComparisonPolicy policy, boolean innerFragments, boolean squashFragments, boolean trimFragments) {
            this.policy = policy;
            this.innerFragments = innerFragments;
            this.squashFragments = squashFragments;
            this.trimFragments = trimFragments;
        }

        public DiffConfig(IgnorePolicy ignorePolicy, HighlightPolicy highlightPolicy) {
            this(ignorePolicy.getComparisonPolicy(), highlightPolicy.isFineFragments(), highlightPolicy.isShouldSquash(),
                ignorePolicy.isShouldTrimChunks()
            );
        }
    }
}
