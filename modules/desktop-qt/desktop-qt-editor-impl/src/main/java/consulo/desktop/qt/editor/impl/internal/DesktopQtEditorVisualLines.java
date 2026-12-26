/*
 * Copyright 2013-2026 consulo.io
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
package consulo.desktop.qt.editor.impl.internal;

import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.FoldingModelEx;
import consulo.document.Document;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What a line looks like once collapsed regions are taken out of it - the layer that makes a visual line a
 * different thing from a logical one.
 * <p>
 * A collapsed region hides everything between its ends and shows a placeholder instead, so the lines it spans
 * become one visual line and the text of that line is no longer a plain slice of the document. Both the painter
 * and the coordinate mapper have to agree about that, exactly, or the caret lands somewhere the glyphs are not -
 * so they share this rather than each working it out.
 * <p>
 * Inlays and soft wraps belong here too when their turn comes; they change the same mapping in the same way.
 *
 * @author VISTALL
 * @since 2026-08-16
 */
public class DesktopQtEditorVisualLines {
    /**
     * A stretch of a visual line drawn in one piece: either a slice of the document, or the placeholder standing
     * in for a collapsed region.
     *
     * @param fold the region this stands for, null for ordinary text
     */
    public record Segment(
        int startOffset,
        int endOffset,
        @Nullable FoldRegion fold,
        DesktopQtEditorInlays.@Nullable Rendered inlay
    ) {
        public Segment(int startOffset, int endOffset, @Nullable FoldRegion fold) {
            this(startOffset, endOffset, fold, null);
        }

        public boolean isFold() {
            return fold != null;
        }

        public boolean isInlay() {
            return inlay != null;
        }

        public CharSequence text(CharSequence documentText) {
            if (inlay != null) {
                return "";
            }

            return fold != null ? placeholderText(fold) : documentText.subSequence(startOffset, endOffset);
        }
    }

    /**
     * A segment put in its place in the row. A tab is a piece of its own: how far it reaches depends on where it starts.
     *
     * @param x       from the start of the row
     * @param column  the visual column it starts at
     * @param columns how many visual columns it takes. A hint counts as one however wide it is drawn, which is what the awt
     *                fragment iterator does - the caret steps over it in a single move rather than through the middle of it
     */
    public record Piece(Segment segment, boolean tab, double x, double width, int column, int columns) {
        public double endX() {
            return x + width;
        }

        public int endColumn() {
            return column + columns;
        }
    }

    /**
     * The placeholder as it is drawn, a line break or a tab of it is one space.
     */
    public static String placeholderText(FoldRegion region) {
        return region.getPlaceholderText().replace('\n', ' ').replace('\t', ' ');
    }

    private final DesktopQtEditorImpl myEditor;

    public DesktopQtEditorVisualLines(DesktopQtEditorImpl editor) {
        myEditor = editor;
    }

    /**
     * How many rows the document occupies once folding is applied.
     */
    public int getVisualLineCount() {
        Document document = myEditor.getDocument();

        return logicalToVisualLine(document.getLineCount() - 1) + 1;
    }

    public int logicalToVisualLine(int logicalLine) {
        Document document = myEditor.getDocument();

        int line = Math.max(0, Math.min(logicalLine, document.getLineCount() - 1));

        return offsetToVisualLine(document.getLineStartOffset(line));
    }

    /**
     * The row an offset is shown on. A line the folding hid answers the row of the region covering it, and the
     * count of hidden lines is taken at that region's own offset rather than at the start of its line - a line
     * can carry the end of one collapsed region and the start of the next, and measuring from the line start
     * would drop the first of them.
     */
    public int offsetToVisualLine(int offset) {
        Document document = myEditor.getDocument();

        int position = Math.max(0, Math.min(offset, document.getTextLength()));

        FoldRegion region = myEditor.getFoldingModel().getCollapsedRegionAtOffset(position);
        if (region != null && position > region.getStartOffset()) {
            position = region.getStartOffset();
        }

        return document.getLineNumber(position) - myEditor.getFoldingModel().getFoldedLinesCountBefore(position);
    }

    /**
     * The first logical line shown on a visual line. Every line a collapsed region swallowed answers the visual
     * line of the region's own first line, so the search takes the earliest logical line that gets there.
     */
    public int visualToLogicalLine(int visualLine) {
        Document document = myEditor.getDocument();

        int lastLine = document.getLineCount() - 1;
        if (visualLine <= 0) {
            return 0;
        }
        if (visualLine >= getVisualLineCount()) {
            return lastLine;
        }

        int low = 0;
        int high = lastLine;

        while (low < high) {
            int middle = (low + high) >>> 1;

            if (logicalToVisualLine(middle) < visualLine) {
                low = middle + 1;
            }
            else {
                high = middle;
            }
        }

        return low;
    }

    public int visualLineStartOffset(int visualLine) {
        Document document = myEditor.getDocument();

        return document.getLineStartOffset(visualToLogicalLine(visualLine));
    }

    /**
     * Where the row ends in the document. A row covers every logical line from its own up to the one before the
     * next row starts, so this needs no walk over the regions in between - the collapsed ones are exactly what
     * makes that span longer than one line.
     */
    public int visualLineEndOffset(int visualLine) {
        Document document = myEditor.getDocument();

        int lastLine = document.getLineCount() - 1;
        int endLine = visualLine + 1 >= getVisualLineCount() ? lastLine : visualToLogicalLine(visualLine + 1) - 1;

        return document.getLineEndOffset(Math.max(0, Math.min(endLine, lastLine)));
    }

    /**
     * The pieces a visual line is drawn from, left to right. Walking the document from the start of the line, a
     * collapsed region is replaced by one placeholder segment and the walk resumes after it - which is what
     * pulls the lines the region spans onto this one.
     */
    public List<Segment> getSegments(int visualLine) {
        Document document = myEditor.getDocument();

        List<Segment> text = new ArrayList<>();

        int offset = visualLineStartOffset(visualLine);
        int textLength = document.getTextLength();

        while (true) {
            int lineEnd = document.getLineEndOffset(document.getLineNumber(Math.min(offset, textLength)));

            FoldRegion fold = nextCollapsedRegion(offset, lineEnd);
            if (fold == null) {
                if (offset < lineEnd) {
                    text.add(new Segment(offset, lineEnd, null));
                }
                break;
            }

            if (fold.getStartOffset() > offset) {
                text.add(new Segment(offset, fold.getStartOffset(), null));
            }

            text.add(new Segment(fold.getStartOffset(), fold.getEndOffset(), fold));

            offset = fold.getEndOffset();
        }

        return withInlays(visualLine, text);
    }

    /**
     * The segments of a visual line laid out left to right, the same way the painter lays out its cells.
     */
    public List<Piece> getPieces(int visualLine) {
        return getPieces(visualLine, Integer.MAX_VALUE);
    }

    /**
     * The same pieces for whoever only asks about columns. A width matters to them for the tab after it alone, so what stands
     * behind the last tab is not measured and its {@code x} and {@code width} mean nothing.
     */
    public List<Piece> getColumnPieces(int visualLine) {
        CharSequence text = myEditor.getDocument().getCharsSequence();

        int lastTab = visualLineEndOffset(visualLine) - 1;
        int start = visualLineStartOffset(visualLine);
        while (lastTab >= start && text.charAt(lastTab) != '\t') {
            lastTab--;
        }
        return getPieces(visualLine, lastTab);
    }

    /**
     * @param measureBefore the offset from which on nothing is measured
     */
    private List<Piece> getPieces(int visualLine, int measureBefore) {
        CharSequence text = myEditor.getDocument().getCharsSequence();
        DesktopQtEditorFontMetrics metrics = myEditor.getFontMetrics();

        List<Piece> pieces = new ArrayList<>();
        for (Segment segment : getSegments(visualLine)) {
            if (segment.isInlay()) {
                addPiece(pieces, segment, segment.inlay().width(), 1);
                continue;
            }

            if (segment.isFold()) {
                CharSequence placeholder = segment.text(text);
                double width = segment.startOffset() < measureBefore ? metrics.getTextWidth(placeholder) : 0;
                addPiece(pieces, segment, width, Character.codePointCount(placeholder, 0, placeholder.length()));
                continue;
            }

            int start = segment.startOffset();
            for (int i = start; i < segment.endOffset(); i++) {
                if (text.charAt(i) == '\t') {
                    addTextPiece(pieces, text, start, i, metrics, measureBefore);

                    double x = endX(pieces);
                    double width = metrics.getNextTabStop(x) - x;
                    pieces.add(new Piece(new Segment(i, i + 1, null), true, x, width, endColumn(pieces), metrics.getTabColumns(width)));

                    start = i + 1;
                }
            }
            addTextPiece(pieces, text, start, segment.endOffset(), metrics, measureBefore);
        }
        return pieces;
    }

    private static void addTextPiece(
        List<Piece> pieces,
        CharSequence text,
        int start,
        int end,
        DesktopQtEditorFontMetrics metrics,
        int measureBefore
    ) {
        if (start < end) {
            addPiece(
                pieces,
                new Segment(start, end, null),
                start < measureBefore ? metrics.getTextWidth(text.subSequence(start, end)) : 0,
                Character.codePointCount(text, start, end)
            );
        }
    }

    private static void addPiece(List<Piece> pieces, Segment segment, double width, int columns) {
        pieces.add(new Piece(segment, false, endX(pieces), width, endColumn(pieces), columns));
    }

    private static double endX(List<Piece> pieces) {
        return pieces.isEmpty() ? 0 : pieces.get(pieces.size() - 1).endX();
    }

    private static int endColumn(List<Piece> pieces) {
        return pieces.isEmpty() ? 0 : pieces.get(pieces.size() - 1).endColumn();
    }

    /**
     * Puts the hints of the row in among its text. A hint sits between two characters, so a piece met across one
     * is cut at it - the same cut the painter makes, off the same widths, or the caret would land somewhere the
     * glyphs are not.
     */
    private List<Segment> withInlays(int visualLine, List<Segment> text) {
        int lineStart = visualLineStartOffset(visualLine);
        int lineEnd = visualLineEndOffset(visualLine);

        DesktopQtEditorInlays inlays = myEditor.getInlays();

        List<DesktopQtEditorInlays.Rendered> inline = inlays.inlineIn(lineStart, lineEnd);
        List<DesktopQtEditorInlays.Rendered> afterEnd = inlays.afterLineEndIn(lineStart, lineEnd);

        if (inline.isEmpty() && afterEnd.isEmpty()) {
            return text;
        }

        List<Segment> segments = new ArrayList<>(text.size() + inline.size() + afterEnd.size());

        int next = 0;

        for (Segment segment : text) {
            while (next < inline.size() && inline.get(next).inlay().getOffset() <= segment.startOffset()) {
                segments.add(inlaySegment(inline.get(next++)));
            }

            if (segment.isFold()) {
                segments.add(segment);
                continue;
            }

            int cut = segment.startOffset();

            while (next < inline.size() && inline.get(next).inlay().getOffset() < segment.endOffset()) {
                int offset = inline.get(next).inlay().getOffset();

                if (offset > cut) {
                    segments.add(new Segment(cut, offset, null));
                    cut = offset;
                }

                segments.add(inlaySegment(inline.get(next++)));
            }

            if (cut < segment.endOffset()) {
                segments.add(new Segment(cut, segment.endOffset(), null));
            }
        }

        while (next < inline.size()) {
            segments.add(inlaySegment(inline.get(next++)));
        }

        for (DesktopQtEditorInlays.Rendered rendered : afterEnd) {
            segments.add(inlaySegment(rendered));
        }

        return segments;
    }

    private static Segment inlaySegment(DesktopQtEditorInlays.Rendered rendered) {
        int offset = rendered.inlay().getOffset();

        return new Segment(offset, offset, null, rendered);
    }

    /**
     * The first collapsed region starting inside {@code [offset, lineEnd]}, or null when the rest of the line is
     * plain text. The bound is inclusive because a region may begin exactly at the line end and still fold the
     * break that follows it.
     * <p>
     * Read off the fold tree's cached array of collapsed top level regions, entered at the index the tree itself
     * reports for the offset, so this costs a step or two rather than a pass over every region in the file.
     */
    private @Nullable FoldRegion nextCollapsedRegion(int offset, int lineEnd) {
        FoldingModelEx foldingModel = (FoldingModelEx) myEditor.getFoldingModel();

        FoldRegion[] topLevel = foldingModel.fetchTopLevel();
        if (topLevel == null) {
            return null;
        }

        // the tree answers with the index of the last region before the offset, so the search starts after it
        int index = Math.max(0, foldingModel.getLastCollapsedRegionBefore(offset));

        for (int i = index; i < topLevel.length; i++) {
            FoldRegion region = topLevel[i];

            int start = region.getStartOffset();
            if (start > lineEnd) {
                return null;
            }

            if (start >= offset && region.isValid() && !region.isExpanded() && region.getEndOffset() > start) {
                return region;
            }
        }

        return null;
    }
}
