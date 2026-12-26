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

import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.VisualPosition;
import consulo.codeEditor.impl.LogicalPositionCache;
import consulo.desktop.qt.editor.impl.internal.DesktopQtEditorVisualLines.Piece;
import consulo.desktop.qt.editor.impl.internal.DesktopQtEditorVisualLines.Segment;
import consulo.document.Document;
import org.jspecify.annotations.Nullable;

import java.awt.Point;
import java.awt.geom.Point2D;
import java.util.List;

/**
 * Translation between the four coordinate spaces the platform speaks: character offset, logical position,
 * visual position and pixels.
 * <p>
 * The boundary mirrors awt's {@code EditorCoordinateMapper} because plugins compute against these coordinates: a logical
 * column counts the document, a tab reaching to the next multiple of the tab size, and a visual one counts what is drawn.
 * Soft wraps are not consulted, and a column past the end of a line is not kept.
 *
 * @author VISTALL
 * @since 2026-08-16
 */
public class DesktopQtEditorCoordinateMapper {
    private final DesktopQtEditorImpl myEditor;
    private final DesktopQtEditorVisualLines myVisualLines;

    public DesktopQtEditorCoordinateMapper(DesktopQtEditorImpl editor, DesktopQtEditorVisualLines visualLines) {
        myEditor = editor;
        myVisualLines = visualLines;
    }

    public LogicalPosition offsetToLogicalPosition(int offset) {
        Document document = myEditor.getDocument();

        int clamped = Math.max(0, Math.min(offset, document.getTextLength()));
        int line = document.getLineNumber(clamped);

        return new LogicalPosition(line, offsetToLogicalColumn(line, clamped));
    }

    private int offsetToLogicalColumn(int line, int offset) {
        Document document = myEditor.getDocument();

        return LogicalPositionCache.calcColumn(
            document.getImmutableCharSequence(),
            document.getLineStartOffset(line),
            0,
            offset,
            myEditor.getFontMetrics().getTabSize()
        );
    }

    /**
     * A column inside a tab answers the offset of the tab.
     */
    public int logicalPositionToOffset(LogicalPosition position) {
        Document document = myEditor.getDocument();

        int line = Math.max(0, Math.min(position.line, document.getLineCount() - 1));

        return LogicalPositionCache.calcOffset(
            document.getImmutableCharSequence(),
            Math.max(0, position.column),
            0,
            document.getLineStartOffset(line),
            document.getLineEndOffset(line),
            myEditor.getFontMetrics().getTabSize()
        );
    }

    /**
     * A logical position sits on the visual line of whatever is actually shown for it: a position inside a
     * collapsed region is not on screen at all, so it answers the line the placeholder is on. A column inside a tab stays inside
     * of it, there is just no offset for it.
     */
    public VisualPosition logicalToVisualPosition(LogicalPosition position) {
        int offset = logicalPositionToOffset(position);
        int visualLine = myVisualLines.logicalToVisualLine(position.line);
        List<Piece> pieces = myVisualLines.getColumnPieces(visualLine);

        int column = offsetToVisualColumn(pieces, offset);

        Piece tab = tabAt(pieces, offset);
        if (tab != null) {
            int inside = position.column - offsetToLogicalColumn(myEditor.getDocument().getLineNumber(offset), offset);
            column += Math.max(0, Math.min(inside, tab.columns() - 1));
        }

        return new VisualPosition(visualLine, column);
    }

    private static @Nullable Piece tabAt(List<Piece> pieces, int offset) {
        for (Piece piece : pieces) {
            if (piece.tab() && piece.segment().startOffset() == offset) {
                return piece;
            }
        }
        return null;
    }

    public LogicalPosition visualToLogicalPosition(VisualPosition position) {
        List<Piece> pieces = myVisualLines.getColumnPieces(clampVisualLine(position.line));

        for (Piece piece : pieces) {
            if (piece.tab() && position.column > piece.column() && position.column < piece.endColumn()) {
                LogicalPosition start = offsetToLogicalPosition(piece.segment().startOffset());
                int tabSize = myEditor.getFontMetrics().getTabSize();
                int columns = tabSize - start.column % tabSize;

                return new LogicalPosition(start.line, start.column + Math.min(position.column - piece.column(), columns - 1));
            }
        }

        return offsetToLogicalPosition(visualPositionToOffset(position, pieces));
    }

    public int offsetToVisualLine(int offset) {
        return myVisualLines.offsetToVisualLine(offset);
    }

    public int visualLineStartOffset(int visualLine) {
        Document document = myEditor.getDocument();

        if (visualLine < 0) {
            return 0;
        }
        if (visualLine >= myVisualLines.getVisualLineCount()) {
            return document.getTextLength();
        }
        return myVisualLines.visualLineStartOffset(visualLine);
    }

    private int clampVisualLine(int visualLine) {
        return Math.max(0, Math.min(visualLine, myVisualLines.getVisualLineCount() - 1));
    }

    /**
     * Columns are counted along what is drawn, so a collapsed region costs the length of its placeholder rather
     * than the length of the text it hides, and a tab as many as it is wide.
     */
    private int offsetToVisualColumn(List<Piece> pieces, int offset) {
        CharSequence text = myEditor.getDocument().getCharsSequence();
        int column = 0;

        for (Piece piece : pieces) {
            Segment segment = piece.segment();

            // a hint owns no offset of its own, so an offset never resolves into one - it is stepped over
            if (!segment.isInlay() && offset < segment.endOffset()) {
                // an offset buried inside a collapsed region has no column of its own - the placeholder is one
                // thing, so the caret goes to its near end
                return segment.isFold() || offset <= segment.startOffset()
                    ? piece.column()
                    : piece.column() + Character.codePointCount(text, segment.startOffset(), offset);
            }

            column = piece.endColumn();
        }

        return column;
    }

    private int visualPositionToOffset(VisualPosition position, List<Piece> pieces) {
        int offset = myVisualLines.visualLineStartOffset(clampVisualLine(position.line));

        for (Piece piece : pieces) {
            Segment segment = piece.segment();

            // a region standing for whole lines has no columns at all, and the row belongs to where it starts
            if (segment.fold() instanceof CustomFoldRegion) {
                return segment.startOffset();
            }

            if (position.column < piece.endColumn()) {
                return segment.isFold() || segment.isInlay() || piece.tab()
                    ? segment.startOffset()
                    : Character.offsetByCodePoints(
                        myEditor.getDocument().getCharsSequence(),
                        segment.startOffset(),
                        Math.max(0, position.column - piece.column())
                    );
            }

            offset = segment.endOffset();
        }

        // past the last piece of the line, so the columns beyond it are virtual space after its end
        return offset;
    }

    public Point visualPositionToXY(VisualPosition position) {
        int x = (int) Math.round(columnToX(position.line, position.column));

        return new Point(x, myEditor.getRowLayout().visualLineToY(position.line));
    }

    public Point2D visualPositionToPoint2D(VisualPosition position) {
        return new Point2D.Double(columnToX(position.line, position.column), myEditor.getRowLayout().visualLineToY(position.line));
    }

    public Point logicalPositionToXY(LogicalPosition position) {
        return visualPositionToXY(logicalToVisualPosition(position));
    }

    public VisualPosition xyToVisualPosition(Point p) {
        int visualLine = clampVisualLine(myEditor.getRowLayout().yToVisualLine(p.y));

        return new VisualPosition(visualLine, xToColumn(visualLine, p.x, myEditor.getSettings().isCaretInsideTabs()));
    }

    /**
     * The offset nearest to the point. A tab has one on each side of it and none inside, so the nearer side is taken.
     */
    public int xyToOffset(Point p) {
        int visualLine = clampVisualLine(myEditor.getRowLayout().yToVisualLine(p.y));
        VisualPosition position = new VisualPosition(visualLine, xToColumn(visualLine, p.x, false));

        return visualPositionToOffset(position, myVisualLines.getColumnPieces(visualLine));
    }

    public LogicalPosition xyToLogicalPosition(Point p) {
        return visualToLogicalPosition(xyToVisualPosition(p));
    }

    /**
     * Measured along the pieces the line is drawn from, so a placeholder is as wide as the text of it rather than
     * as wide as what it hides.
     */
    private double columnToX(int visualLine, int column) {
        if (column <= 0 || visualLine < 0 || visualLine >= myVisualLines.getVisualLineCount()) {
            return 0;
        }

        double x = 0;
        int consumed = 0;

        for (Piece piece : myVisualLines.getPieces(visualLine)) {
            if (column < piece.endColumn()) {
                return piece.x() + widthOfColumns(piece, column - piece.column());
            }

            x = piece.endX();
            consumed = piece.endColumn();
        }

        // a caret past the end of the line still has to land somewhere, so the columns beyond it are spaces
        return x + (column - consumed) * myEditor.getFontMetrics().getSpaceWidth();
    }

    /**
     * How far into the piece its column stands.
     */
    private double widthOfColumns(Piece piece, int columns) {
        // a hint is one column wide and indivisible, so a column landing on it sits at its left edge
        if (columns <= 0 || piece.segment().isInlay()) {
            return 0;
        }

        DesktopQtEditorFontMetrics metrics = myEditor.getFontMetrics();
        if (piece.tab()) {
            return Math.min(piece.width(), columns * metrics.getSpaceWidth());
        }

        CharSequence text = piece.segment().text(myEditor.getDocument().getCharsSequence());
        return metrics.getTextWidth(text.subSequence(0, Character.offsetByCodePoints(text, 0, columns)));
    }

    /**
     * The column whose left edge is the nearest to the point - the caret snaps to the nearer character boundary.
     */
    private int xToColumn(int visualLine, int x, boolean insideTabs) {
        if (x <= 0) {
            return 0;
        }

        double endX = 0;
        int endColumn = 0;

        for (Piece piece : myVisualLines.getPieces(visualLine)) {
            if (x < piece.endX()) {
                return piece.column() + columnsAt(piece, x - piece.x(), insideTabs);
            }

            endX = piece.endX();
            endColumn = piece.endColumn();
        }

        return endColumn + (int) Math.round((x - endX) / myEditor.getFontMetrics().getSpaceWidth());
    }

    private int columnsAt(Piece piece, double x, boolean insideTabs) {
        // a tab and a hint are stepped over in one go
        if (piece.tab()) {
            return insideTabs
                ? Math.min(piece.columns(), (int) Math.round(x / myEditor.getFontMetrics().getSpaceWidth()))
                : x > piece.width() / 2 ? piece.columns() : 0;
        }
        if (piece.segment().isInlay()) {
            return x < piece.width() / 2 ? 0 : piece.columns();
        }

        // the last column standing left of the point
        int low = 0;
        int high = piece.columns();
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (widthOfColumns(piece, middle) <= x) {
                low = middle;
            }
            else {
                high = middle - 1;
            }
        }

        if (low == piece.columns()) {
            return low;
        }
        return x < (widthOfColumns(piece, low) + widthOfColumns(piece, low + 1)) / 2 ? low : low + 1;
    }

    /**
     * The hint under a point, together with how far into it the point is, or null when the point is over text.
     * Walks the pieces of the row exactly as {@link #columnToX} does, so what is hit is what was drawn.
     */
    public @Nullable InlayHit inlayAt(Point p) {
        for (Piece piece : myVisualLines.getPieces(clampVisualLine(myEditor.getRowLayout().yToVisualLine(p.y)))) {
            if (piece.segment().isInlay() && p.x >= piece.x() && p.x < piece.endX()) {
                return new InlayHit(piece.segment().inlay(), p.x - piece.x());
            }
        }

        return null;
    }

    /**
     * @param xInInlay how far into the hint the point is, which is what names the run that was hit
     */
    public record InlayHit(DesktopQtEditorInlays.Rendered inlay, double xInInlay) {
    }
}
