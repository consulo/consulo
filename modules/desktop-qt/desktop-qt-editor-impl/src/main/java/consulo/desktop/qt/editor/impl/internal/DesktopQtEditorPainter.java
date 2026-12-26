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

import consulo.codeEditor.Caret;
import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.VisualPosition;
import consulo.codeEditor.impl.CaretData;
import consulo.codeEditor.impl.EditorLineMarkerPresentationContext;
import consulo.codeEditor.impl.IterationState;
import consulo.codeEditor.markup.LineFramePresentation;
import consulo.codeEditor.markup.LineSeparatorPresentation;
import consulo.codeEditor.markup.LineSeparatorPresentationProvider;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.codeEditor.markup.SeparatorPlacement;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.EffectType;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesEffectsBuilder;
import consulo.codeEditor.HighlighterIterator;
import consulo.document.Document;
import consulo.ui.color.ColorValue;
import consulo.desktop.qt.editor.impl.internal.gutter.QtLineSeparatorBounds;
import consulo.desktop.qt.editor.impl.internal.gutter.QtLineSeparatorPresentationPainter;
import consulo.desktop.qt.ui.impl.TargetQt;
import io.qt.core.QPointF;
import io.qt.core.Qt;
import io.qt.core.QRect;
import io.qt.core.QRectF;
import io.qt.gui.QBrush;
import io.qt.gui.QColor;
import io.qt.gui.QPainterPath;
import io.qt.gui.QPen;
import io.qt.gui.QPainter;
import io.qt.gui.QPalette;
import io.qt.widgets.QApplication;
import org.jspecify.annotations.Nullable;

import java.awt.Point;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Draws the visible text of the editor.
 * <p>
 * The awt {@code EditorPainter} runs sixteen ordered phases over a whole visible-line range; this is the first two
 * of them - backgrounds then text - done per line. The ordering matters and is kept: every background in a line is
 * laid down before any glyph of that line, so a highlighter that starts mid-line cannot paint over the character
 * that precedes it. {@link IterationState} is shared with awt rather than reimplemented, since it lives in the
 * frontend-neutral base and already merges lexer, markup, selection and caret-row attributes.
 *
 * @author VISTALL
 * @since 2026-08-16
 */
public class DesktopQtEditorPainter {
    private static final int CARET_WIDTH = 2;

    private final DesktopQtEditorImpl myEditor;

    public DesktopQtEditorPainter(DesktopQtEditorImpl editor) {
        myEditor = editor;
    }

    public void paint(QPainter painter, QRect clip, int scrollX, int scrollY, boolean paintCarets) {
        Document document = myEditor.getDocument();
        DesktopQtEditorFontMetrics metrics = myEditor.getFontMetrics();

        painter.fillRect(clip, TargetQt.to(myEditor.getBackgroundColor()));

        int lineHeight = metrics.getLineHeight();
        DesktopQtEditorRowLayout rowLayout = myEditor.getRowLayout();
        int firstLine = Math.max(0, rowLayout.yToVisualLine(clip.top() + scrollY));
        int lastLine = Math.min(myEditor.getVisualLines().getVisualLineCount() - 1, rowLayout.yToVisualLine(clip.bottom() + scrollY));

        if (lastLine >= firstLine) {
            CaretData caretData = CaretData.createCaretData(document, myEditor.getCaretModel());

            // the caret row reaches the right edge of the editor, while the attributes iteration only knows about
            // the text - so the band is laid down first and every background of the line then paints over it
            ColorValue caretRowColor = caretRowBackground();
            Set<Integer> caretRows = caretRowColor == null ? Set.of() : caretRows();

            List<LineCells> lineCells = new ArrayList<>(lastLine - firstLine + 1);
            for (int line = firstLine; line <= lastLine; line++) {
                int y = rowLayout.visualLineToY(line) - scrollY;

                if (myEditor.getContentFolds().regionAt(line) != null) {
                    lineCells.add(new LineCells(List.of(), null));
                    continue;
                }

                if (caretRows.contains(line)) {
                    painter.fillRect(clip.left(), y, clip.width(), lineHeight, TargetQt.to(caretRowColor));
                }

                LineCells cells = collectCells(line, caretData);
                lineCells.add(cells);
                paintLineBackground(painter, cells, y, -scrollX, clip);
            }

            paintLineSeparators(painter, clip, scrollY);

            for (int line = firstLine; line <= lastLine; line++) {
                CustomFoldRegion contentRegion = myEditor.getContentFolds().regionAt(line);
                if (contentRegion != null) {
                    myEditor.getContentFolds().paint(painter, contentRegion, rowLayout.visualLineToY(line) - scrollY, scrollX);
                    continue;
                }

                paintLineText(painter, lineCells.get(line - firstLine).cells(), rowLayout.visualLineToY(line) - scrollY, -scrollX, clip);
            }

            paintBorderEffects(painter, firstLine, lastLine, scrollX, scrollY);
        }

        paintLineFrames(painter, scrollX, scrollY);

        paintPlaceholder(painter, scrollX, scrollY);

        if (paintCarets) {
            paintCarets(painter, scrollX, scrollY);
        }
    }

    /**
     * The text half of the frames around lines - from the left of the text to the right of the viewport, less the room
     * a scrollbar takes.
     */
    private void paintLineFrames(QPainter painter, int scrollX, int scrollY) {
        DesktopQtEditorWidget surface = myEditor.getSurface();
        if (surface == null) {
            return;
        }
        int right = surface.viewport().width() - 15;
        int lineHeight = myEditor.getLineHeight();
        Document document = myEditor.getDocument();
        DesktopQtEditorRowLayout rowLayout = myEditor.getRowLayout();
        DesktopQtEditorVisualLines visualLines = myEditor.getVisualLines();

        for (MarkupModelEx markupModel : List.of(myEditor.getFilteredDocumentMarkupModel(), myEditor.getMarkupModel())) {
            for (RangeHighlighter highlighter : markupModel.getAllHighlighters()) {
                LineFramePresentation presentation = highlighter.getLineFramePresentation();
                if (presentation == null || !highlighter.isValid()) {
                    continue;
                }
                int startLine = visualLines.logicalToVisualLine(document.getLineNumber(highlighter.getStartOffset()));
                int endLine = visualLines.logicalToVisualLine(document.getLineNumber(highlighter.getEndOffset()));
                int top = rowLayout.visualLineToY(startLine) - scrollY;
                int bottom = rowLayout.visualLineToY(endLine) + lineHeight - scrollY;
                DesktopQtLineFramePainter.paint(painter, TargetQt.to(presentation.color()), -scrollX, top, right, bottom, false);
            }
        }
    }

    private void paintPlaceholder(QPainter painter, int scrollX, int scrollY) {
        CharSequence placeholder = myEditor.getPlaceholder();
        if (placeholder == null || placeholder.isEmpty() || myEditor.getDocument().getTextLength() != 0) {
            return;
        }

        DesktopQtEditorFontMetrics metrics = myEditor.getFontMetrics();

        painter.setFont(metrics.getFont());
        painter.setPen(QApplication.palette().color(QPalette.ColorRole.PlaceholderText));
        painter.drawText(new QPointF(-scrollX, metrics.getAscent() - scrollY), placeholder.toString());
    }

    private void paintLineBackground(QPainter painter, LineCells lineCells, int y, double startX, QRect clip) {
        int lineHeight = myEditor.getFontMetrics().getLineHeight();
        int endX = clip.left() + clip.width();

        double x = startX;
        for (Cell cell : lineCells.cells()) {
            Run run = cell.run();

            if (run != null && run.background() != null && isInClip(cell, startX, clip)) {
                painter.fillRect(new QRectF(startX + cell.x(), y, cell.width(), lineHeight), TargetQt.to(run.background()));
            }

            x = startX + cell.endX();
        }

        ColorValue pastLineEnd = lineCells.pastLineEndBackground();
        if (pastLineEnd != null && x < endX) {
            painter.fillRect(new QRectF(x, y, endX - x, lineHeight), TargetQt.to(pastLineEnd));
        }
    }

    private void paintLineSeparators(QPainter painter, QRect clip, int scrollY) {
        Document document = myEditor.getDocument();
        DesktopQtEditorRowLayout rowLayout = myEditor.getRowLayout();
        DesktopQtEditorVisualLines visualLines = myEditor.getVisualLines();

        for (MarkupModelEx markupModel : List.of(myEditor.getFilteredDocumentMarkupModel(), myEditor.getMarkupModel())) {
            for (RangeHighlighter highlighter : markupModel.getAllHighlighters()) {
                LineSeparatorPresentationProvider provider = highlighter.getLineSeparatorPresentationProvider();
                if (provider == null || !highlighter.isValid()) {
                    continue;
                }

                LineSeparatorPresentation presentation = provider.buildPresentation(new EditorLineMarkerPresentationContext(myEditor, highlighter));
                if (presentation == null) {
                    continue;
                }

                QtLineSeparatorPresentationPainter<LineSeparatorPresentation> separatorPainter =
                    QtLineSeparatorPresentationPainter.findPainter(presentation);
                if (separatorPainter == null) {
                    continue;
                }

                boolean isTop = highlighter.getLineSeparatorPlacement() == SeparatorPlacement.TOP;
                int logicalLine = document.getLineNumber(isTop ? highlighter.getStartOffset() : highlighter.getEndOffset());
                int visualLine = visualLines.logicalToVisualLine(logicalLine);
                int y = (isTop ? rowLayout.visualLineAreaStartY(visualLine) : rowLayout.visualLineAreaEndY(visualLine)) - 1 - scrollY;
                if (y < clip.top() - myEditor.getLineHeight() || y > clip.bottom() + myEditor.getLineHeight()) {
                    continue;
                }

                QtLineSeparatorBounds bounds = new QtLineSeparatorBounds(
                    clip.left(),
                    clip.left() + clip.width(),
                    y,
                    isTop ? SeparatorPlacement.TOP : SeparatorPlacement.BOTTOM
                );
                separatorPainter.paint(presentation, myEditor, painter, bounds);
            }
        }
    }

    /**
     * Whether anything of the cell can be seen - a line with thousands of tabs is as many cells, and a repaint of it shows a few.
     * A glyph may reach out of its cell a little.
     */
    private boolean isInClip(Cell cell, double startX, QRect clip) {
        int overhang = myEditor.getFontMetrics().getLineHeight();
        return startX + cell.endX() >= clip.left() - overhang && startX + cell.x() <= clip.left() + clip.width() + overhang;
    }

    private void paintLineText(QPainter painter, List<Cell> cells, int y, double startX, QRect clip) {
        DesktopQtEditorFontMetrics metrics = myEditor.getFontMetrics();
        EditorColorsScheme scheme = myEditor.getColorsScheme();

        CharSequence text = myEditor.getDocument().getCharsSequence();

        int lineHeight = metrics.getLineHeight();
        int baseline = y + metrics.getAscent();

        for (Cell cell : cells) {
            if (!isInClip(cell, startX, clip)) {
                continue;
            }

            Run run = cell.run();
            // the x must stay fractional. iteration splits a line at the caret, so rounding each chunk's origin
            // would make the glyphs after the caret jump by a pixel every time the caret moved through the line
            double x = startX + cell.x();

            if (run == null) {
                myEditor.getInlays().paint(painter, cell.inlay(), x, y, lineHeight);
                continue;
            }

            if (cell.tab()) {
                continue;
            }

            ColorValue foreground = run.foreground();
            painter.setFont(metrics.getFont(run.fontType()));
            painter.setPen(TargetQt.to(foreground == null ? scheme.getDefaultForeground() : foreground));

            painter.drawText(new QPointF(x, baseline), run.text(text).toString());
        }

        // effects last: an error is drawn as an underline and nothing else, so it has to survive the glyphs
        for (Cell cell : cells) {
            Run run = cell.run();

            if (run != null && isInClip(cell, startX, clip)) {
                paintEffect(painter, startX + cell.x(), startX + cell.endX(), baseline, run.effectColor(), run.effectType());
            }
        }
    }

    private void paintEffect(
        QPainter painter,
        double xFrom,
        double xTo,
        int baseline,
        @Nullable ColorValue color,
        @Nullable EffectType type
    ) {
        if (color == null || type == null || xTo <= xFrom) {
            return;
        }

        DesktopQtEditorFontMetrics metrics = myEditor.getFontMetrics();

        QColor qColor = TargetQt.to(color);
        int descent = Math.max(1, metrics.getDescent());

        switch (type) {
            case LINE_UNDERSCORE -> fillLine(painter, xFrom, xTo, baseline + 1, 1, qColor);
            case BOLD_LINE_UNDERSCORE -> fillLine(painter, xFrom, xTo, baseline + 1, Math.min(2, descent), qColor);
            case STRIKEOUT -> fillLine(painter, xFrom, xTo, baseline - metrics.getAscent() / 3, 1, qColor);
            case BOLD_DOTTED_LINE -> paintDotted(painter, xFrom, xTo, baseline + 1, qColor);
            case WAVE_UNDERSCORE -> paintWave(painter, xFrom, xTo, baseline + 1, descent, qColor);
            default -> {
            }
        }
    }

    private static void fillLine(QPainter painter, double xFrom, double xTo, double y, int thickness, QColor color) {
        painter.fillRect(new QRectF(xFrom, y, xTo - xFrom, thickness), color);
    }

    private static void paintDotted(QPainter painter, double xFrom, double xTo, double y, QColor color) {
        for (double x = xFrom; x < xTo; x += 4) {
            painter.fillRect(new QRectF(x, y, Math.min(2, xTo - x), 2), color);
        }
    }

    /**
     * The squiggle an error is drawn with. The wave is kept inside the descent so it cannot reach into the line
     * below, and its period is fixed in pixels rather than derived from the font, the way awt's effect painter
     * does it.
     */
    private static void paintWave(QPainter painter, double xFrom, double xTo, double y, int descent, QColor color) {
        double height = Math.max(2, Math.min(3, descent));
        double period = 4;

        QPainterPath path = new QPainterPath();
        path.moveTo(xFrom, y + height);

        boolean up = true;
        for (double x = xFrom; x < xTo; x += period / 2) {
            double next = Math.min(x + period / 2, xTo);
            path.lineTo(next, up ? y : y + height);
            up = !up;
        }

        painter.save();
        painter.setRenderHint(QPainter.RenderHint.Antialiasing, true);
        painter.setBrush(new QBrush(Qt.BrushStyle.NoBrush));
        painter.setPen(new QPen(color, 1.0));
        painter.drawPath(path);
        painter.restore();
    }

    /**
     * The frames - a boxed effect belongs to the whole range it was given, not to the runs the line happens to be cut
     * into, so it is drawn once per range after the text rather than run by run.
     */
    private void paintBorderEffects(QPainter painter, int firstLine, int lastLine, int scrollX, int scrollY) {
        DesktopQtEditorVisualLines visualLines = myEditor.getVisualLines();
        int startOffset = visualLines.visualLineStartOffset(firstLine);
        int endOffset = visualLines.visualLineEndOffset(lastLine);
        EditorColorsScheme scheme = myEditor.getColorsScheme();

        HighlighterIterator iterator = myEditor.getHighlighter().createIterator(startOffset);
        while (!iterator.atEnd() && iterator.getStart() < endOffset) {
            TextAttributesEffectsBuilder.EffectDescriptor border = getBorderDescriptor(iterator.getTextAttributes());
            if (border != null) {
                paintBorderEffect(painter, iterator.getStart(), iterator.getEnd(), border, scrollX, scrollY);
            }
            iterator.advance();
        }

        for (MarkupModelEx markupModel : List.of(myEditor.getFilteredDocumentMarkupModel(), myEditor.getMarkupModel())) {
            markupModel.processRangeHighlightersOverlappingWith(startOffset, endOffset, highlighter -> {
                TextAttributesEffectsBuilder.EffectDescriptor border = getBorderDescriptor(highlighter.getTextAttributes(scheme));
                if (border != null) {
                    paintBorderEffect(
                        painter,
                        highlighter.getAffectedAreaStartOffset(),
                        highlighter.getAffectedAreaEndOffset(),
                        border,
                        scrollX,
                        scrollY
                    );
                }
                return true;
            });
        }
    }

    private static TextAttributesEffectsBuilder.@Nullable EffectDescriptor getBorderDescriptor(@Nullable TextAttributes attributes) {
        return attributes == null || !attributes.hasEffects()
            ? null
            : TextAttributesEffectsBuilder.create(attributes).getEffectDescriptor(TextAttributesEffectsBuilder.EffectSlot.FRAME_SLOT);
    }

    private void paintBorderEffect(
        QPainter painter,
        int startOffset,
        int endOffset,
        TextAttributesEffectsBuilder.EffectDescriptor border,
        int scrollX,
        int scrollY
    ) {
        Document document = myEditor.getDocument();
        int textLength = document.getTextLength();
        int start = Math.max(0, Math.min(startOffset, textLength));
        int end = Math.max(start, Math.min(endOffset, textLength));

        FoldRegion foldRegion = myEditor.getFoldingModel().getCollapsedRegionAtOffset(start);
        if (foldRegion != null && end <= foldRegion.getEndOffset()) {
            return;
        }

        int startLine = document.getLineNumber(start);
        int endLine = document.getLineNumber(end);
        if (startLine + 1 == endLine && start == document.getLineStartOffset(startLine) && end == document.getLineStartOffset(endLine)) {
            end = document.getLineEndOffset(startLine);
        }

        DesktopQtEditorVisualLines visualLines = myEditor.getVisualLines();
        DesktopQtEditorRowLayout rowLayout = myEditor.getRowLayout();
        VisualPosition startPosition = myEditor.offsetToVisualPosition(start);
        VisualPosition endPosition = myEditor.offsetToVisualPosition(end);

        boolean rounded = border.effectType == EffectType.ROUNDED_BOX;
        int margin = border.effectType == EffectType.SLIGHTLY_WIDER_BOX ? 1 : 0;
        QColor color = TargetQt.to(border.effectColor);
        int lineHeight = myEditor.getLineHeight();

        for (int line = startPosition.line; line <= endPosition.line; line++) {
            VisualPosition from = line == startPosition.line ? startPosition : new VisualPosition(line, 0);
            VisualPosition to = line == endPosition.line
                ? endPosition
                : myEditor.offsetToVisualPosition(visualLines.visualLineEndOffset(line));

            double xFrom = myEditor.visualPositionToXY(from).x - scrollX - margin;
            double xTo = myEditor.visualPositionToXY(to).x - scrollX + 1 + margin;
            // a hint right after the range - the options gear after a name being typed - is drawn after the text
            // the box frames, and stays out of it
            if (line == endPosition.line) {
                xTo -= trailingInlaysWidth(end);
            }
            int y = rowLayout.visualLineToY(line) - scrollY;

            paintBox(painter, xFrom, xTo, y, lineHeight, color, rounded);
        }
    }

    private double trailingInlaysWidth(int offset) {
        double width = 0;
        for (DesktopQtEditorInlays.Rendered rendered : myEditor.getInlays().inlineIn(offset, offset)) {
            if (rendered.inlay().getOffset() == offset && rendered.inlay().isRelatedToPrecedingText()) {
                width += rendered.width();
            }
        }
        return width;
    }

    private static void paintBox(QPainter painter, double xFrom, double xTo, int y, int height, QColor color, boolean rounded) {
        painter.save();
        painter.setRenderHint(QPainter.RenderHint.Antialiasing, rounded);
        painter.setBrush(new QBrush(Qt.BrushStyle.NoBrush));
        painter.setPen(new QPen(color, 1.0));
        QRectF rect = new QRectF(xFrom, y, Math.max(0, xTo - xFrom - 1), height - 1);
        if (rounded) {
            painter.drawRoundedRect(rect, 2, 2);
        }
        else {
            painter.drawRect(rect);
        }
        painter.restore();
    }

    /**
     * A stretch of the line that is drawn in one go.
     */
    private record Run(
        int startOffset,
        int endOffset,
        @Nullable ColorValue foreground,
        @Nullable ColorValue background,
        int fontType,
        @Nullable String placeholder,
        @Nullable ColorValue effectColor,
        @Nullable EffectType effectType
    ) {
        CharSequence text(CharSequence documentText) {
            return placeholder != null ? placeholder : documentText.subSequence(startOffset, endOffset);
        }

        Run slice(int from, int to) {
            return new Run(from, to, foreground, background, fontType, null, effectColor, effectType);
        }
    }

    /**
     * The runs of a whole visual line. Folding is not unpicked here: {@link IterationState} is asked to honour
     * fold regions and then walks them itself, off the fold tree's own cached top level array, reporting each
     * collapsed region as a single segment whose merged attributes already carry the placeholder styling - and
     * the selection or caret row over it, which attributes read straight off the scheme would have lost.
     */
    /**
     * One piece of a row as it is laid out left to right: either a run of the text, or a hint standing between
     * two characters of it. The three passes over a row all walk the same cells, so a hint cannot advance the
     * glyphs by one amount and the backgrounds by another.
     */
    private record LineCells(List<Cell> cells, @Nullable ColorValue pastLineEndBackground) {
    }

    /**
     * @param tab whether the run is a single tab - nothing is drawn for it but its background and its effect
     * @param x   from the start of the row, the scrolling not included
     */
    private record Cell(@Nullable Run run, DesktopQtEditorInlays.@Nullable Rendered inlay, boolean tab, double x, double width) {
        double endX() {
            return x + width;
        }
    }

    /**
     * Puts the cells of a row next to each other as they come, a tab reaching to its stop - which only the place it starts at
     * tells, so a run is cut at its tabs.
     */
    private static class RowCells {
        private final DesktopQtEditorFontMetrics myMetrics;
        private final CharSequence myDocumentText;
        private final List<Cell> myCells = new ArrayList<>();

        private double myX;

        RowCells(DesktopQtEditorFontMetrics metrics, CharSequence documentText) {
            myMetrics = metrics;
            myDocumentText = documentText;
        }

        void add(DesktopQtEditorInlays.Rendered inlay) {
            add(null, inlay, false, inlay.width());
        }

        void add(Run run) {
            if (run.placeholder() != null) {
                addText(run);
                return;
            }

            int start = run.startOffset();
            for (int i = start; i < run.endOffset(); i++) {
                if (myDocumentText.charAt(i) == '\t') {
                    if (start < i) {
                        addText(run.slice(start, i));
                    }
                    add(run.slice(i, i + 1), null, true, myMetrics.getNextTabStop(myX) - myX);
                    start = i + 1;
                }
            }

            if (start < run.endOffset()) {
                addText(start == run.startOffset() ? run : run.slice(start, run.endOffset()));
            }
        }

        private void addText(Run run) {
            add(run, null, false, myMetrics.getTextWidth(run.text(myDocumentText), run.fontType()));
        }

        private void add(@Nullable Run run, DesktopQtEditorInlays.@Nullable Rendered inlay, boolean tab, double width) {
            myCells.add(new Cell(run, inlay, tab, myX, width));
            myX += width;
        }
    }

    /**
     * The row cut into the pieces it is drawn from. A hint sits between two characters, so a run met across one
     * is split at it - otherwise the hint would be drawn over the glyphs rather than between them.
     */
    private LineCells collectCells(int visualLine, CaretData caretData) {
        DesktopQtEditorVisualLines visualLines = myEditor.getVisualLines();

        int lineStart = visualLines.visualLineStartOffset(visualLine);
        int lineEnd = visualLines.visualLineEndOffset(visualLine);

        IterationState state = createIterationState(lineStart, lineEnd, caretData);
        List<Run> runs = collectRuns(state);
        ColorValue pastLineEndBackground = state.getPastLineEndBackgroundAttributes().getBackgroundColor();

        List<DesktopQtEditorInlays.Rendered> inlines = myEditor.getInlays().inlineIn(lineStart, lineEnd);
        List<DesktopQtEditorInlays.Rendered> afterEnd = myEditor.getInlays().afterLineEndIn(lineStart, lineEnd);

        RowCells cells = new RowCells(myEditor.getFontMetrics(), myEditor.getDocument().getCharsSequence());

        int next = 0;

        for (Run run : runs) {
            int from = run.startOffset();

            // a placeholder stands for a whole collapsed region and cannot be cut, so hints inside it are skipped
            while (next < inlines.size() && inlines.get(next).inlay().getOffset() <= from) {
                cells.add(inlines.get(next++));
            }

            if (run.placeholder() != null) {
                cells.add(run);
                continue;
            }

            int cut = from;

            while (next < inlines.size() && inlines.get(next).inlay().getOffset() < run.endOffset()) {
                int offset = inlines.get(next).inlay().getOffset();

                if (offset > cut) {
                    cells.add(run.slice(cut, offset));
                    cut = offset;
                }

                cells.add(inlines.get(next++));
            }

            if (cut < run.endOffset()) {
                cells.add(run.slice(cut, run.endOffset()));
            }
        }

        while (next < inlines.size()) {
            cells.add(inlines.get(next++));
        }

        for (DesktopQtEditorInlays.Rendered rendered : afterEnd) {
            cells.add(rendered);
        }

        return new LineCells(cells.myCells, pastLineEndBackground);
    }

    /**
     * The line cut into the fewest pieces that still draw correctly.
     * <p>
     * {@link IterationState} hands out one lexer token at a time, so an operator like {@code ->} arrives as two
     * segments even though nothing about them differs. Drawing each on its own would be two {@code drawText}
     * calls with a shaping run each, and a ligature cannot form across those - which is why the arrow of a
     * coding font never appeared. Neighbours that would be drawn identically are therefore welded back together,
     * which also cuts the number of draw calls per line by an order of magnitude.
     */
    private List<Run> collectRuns(IterationState state) {
        List<Run> runs = new ArrayList<>();

        for (; !state.atEnd(); state.advance()) {
            TextAttributes attributes = state.getMergedAttributes();

            ColorValue foreground = attributes.getForegroundColor();
            ColorValue background = myEditor.getBackgroundColor(attributes);
            int fontType = attributes.getFontType();
            ColorValue effectColor = attributes.getEffectColor();
            EffectType effectType = effectColor == null ? null : attributes.getEffectType();

            FoldRegion fold = state.getCurrentFold();
            if (fold != null) {
                runs.add(new Run(
                    state.getStartOffset(),
                    state.getEndOffset(),
                    foreground,
                    background,
                    fontType,
                    DesktopQtEditorVisualLines.placeholderText(fold),
                    effectColor,
                    effectType
                ));
                continue;
            }

            Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);

            if (last != null && last.placeholder() == null
                && last.endOffset() == state.getStartOffset()
                && last.fontType() == fontType
                && Objects.equals(last.foreground(), foreground)
                && Objects.equals(last.background(), background)
                && Objects.equals(last.effectColor(), effectColor)
                && last.effectType() == effectType) {
                runs.set(
                    runs.size() - 1,
                    new Run(last.startOffset(), state.getEndOffset(), foreground, background, fontType, null, effectColor, effectType)
                );
            }
            else {
                runs.add(new Run(
                    state.getStartOffset(), state.getEndOffset(), foreground, background, fontType, null, effectColor, effectType
                ));
            }
        }

        return runs;
    }

    /**
     * The colour the row of a caret is washed with, or null when the setting is off. Read from the caret model
     * rather than from the scheme so that the band and the attributes {@link IterationState} merges into the text
     * of the same row cannot disagree.
     */
    private @Nullable ColorValue caretRowBackground() {
        return myEditor.isRendererMode() ? null : myEditor.getCaretModel().getTextAttributes().getBackgroundColor();
    }

    private Set<Integer> caretRows() {
        Set<Integer> lines = new HashSet<>();
        for (Caret caret : myEditor.getCaretModel().getAllCarets()) {
            lines.add(caret.getVisualPosition().line);
        }
        return lines;
    }

    private IterationState createIterationState(int startOffset, int endOffset, CaretData caretData) {
        // folds on: the state then reports a collapsed region as one segment instead of the text under it
        return new IterationState(myEditor, startOffset, endOffset, caretData, false, false, true, false);
    }

    /**
     * A tab after a placeholder is wider on the screen than in the document, and a caret inside of it stands at columns the
     * logical position has none for. A caret at a hint is left to the logical position, the visual one is past the hint already.
     */
    private VisualPosition shownPosition(Caret caret) {
        VisualPosition position = myEditor.logicalToVisualPosition(caret.getLogicalPosition());
        if (!myEditor.getSettings().isCaretInsideTabs()) {
            return position;
        }

        int offset = caret.getOffset();
        CharSequence text = myEditor.getDocument().getCharsSequence();
        VisualPosition visual = caret.getVisualPosition();
        boolean insideTab = offset < text.length() && text.charAt(offset) == '\t'
            && visual.line == position.line && visual.column > position.column
            && myEditor.getInlayModel().getInlineElementsInRange(offset, offset).isEmpty();
        if (!insideTab) {
            return position;
        }
        // the tab may have become narrower since the caret was put there
        int lastColumn = myEditor.offsetToVisualPosition(offset + 1).column - 1;
        return new VisualPosition(position.line, Math.max(position.column, Math.min(visual.column, lastColumn)));
    }

    private void paintCarets(QPainter painter, int scrollX, int scrollY) {
        ColorValue caretColor = myEditor.getColorsScheme().getColor(EditorColors.CARET_COLOR);
        if (caretColor == null) {
            caretColor = myEditor.getColorsScheme().getDefaultForeground();
        }

        int lineHeight = myEditor.getLineHeight();
        QColor color = TargetQt.to(caretColor);

        for (Caret caret : myEditor.getCaretModel().getAllCarets()) {
            Point point = myEditor.visualPositionToXY(shownPosition(caret));

            painter.fillRect(new QRect(point.x - scrollX, point.y - scrollY, CARET_WIDTH, lineHeight), color);
        }
    }
}
