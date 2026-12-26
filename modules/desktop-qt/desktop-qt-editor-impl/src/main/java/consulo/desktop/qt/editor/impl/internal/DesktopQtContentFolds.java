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

import consulo.codeEditor.*;
import consulo.codeEditor.impl.EditorScrollingPositionKeeper;
import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.desktop.qt.ui.impl.TargetQt;
import consulo.ui.color.ColorValue;
import io.qt.core.QPointF;
import io.qt.core.QRect;
import io.qt.core.QTimer;
import io.qt.gui.QAbstractTextDocumentLayout;
import io.qt.gui.QColor;
import io.qt.gui.QPainter;
import io.qt.gui.QPalette;
import io.qt.gui.QTextDocument;
import io.qt.widgets.QApplication;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

/**
 * Draws the fold regions which only say what they show - see {@link ContentFoldRegionRenderer}. The content is laid out as
 * a rich text document at the width of the editor, and the row of the region gets as much room as the document takes.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class DesktopQtContentFolds {
    private static final int MIN_WIDTH = 350;
    private static final int MAX_WIDTH = 680;

    private static final int LEFT_INSET = 14;
    private static final int RIGHT_INSET = 12;
    private static final int TOP_BOTTOM_INSETS = 2;
    private static final int TOP_BOTTOM_MARGINS = 4;
    private static final int GUIDE_WIDTH = 2;

    /**
     * What a document was laid out from; it is laid out again only when one of these changed.
     */
    private record LayoutKey(String html, String css, String font, int startX, int width) {
    }

    private record Rendered(LayoutKey key, FoldRegionContent content, QTextDocument document) {
    }

    private final DesktopQtEditorImpl myEditor;
    private final Map<CustomFoldRegion, Rendered> myRendered = new LinkedHashMap<>();

    private boolean myLayingOut;
    private boolean myLayoutScheduled;

    public DesktopQtContentFolds(DesktopQtEditorImpl editor) {
        myEditor = editor;
    }

    /**
     * The region of this kind a row stands for, or null for an ordinary row.
     */
    public @Nullable CustomFoldRegion regionAt(int visualLine) {
        if (myRendered.isEmpty()) {
            return null;
        }
        int offset = myEditor.getVisualLines().visualLineStartOffset(visualLine);
        return myEditor.getFoldingModel().getCollapsedRegionAtOffset(offset) instanceof CustomFoldRegion region
            && myRendered.containsKey(region) ? region : null;
    }

    public void scheduleLayout() {
        if (myLayoutScheduled || myLayingOut) {
            return;
        }
        myLayoutScheduled = true;
        QTimer.singleShot(0, () -> {
            myLayoutScheduled = false;
            if (!myEditor.isDisposed()) {
                layout();
            }
        });
    }

    private void layout() {
        DesktopQtEditorWidget surface = myEditor.getSurface();
        if (surface == null) {
            return;
        }

        List<CustomFoldRegion> regions = new ArrayList<>();
        FoldRegion[] topLevel = ((FoldingModelEx) myEditor.getFoldingModel()).fetchTopLevel();
        if (topLevel != null) {
            for (FoldRegion region : topLevel) {
                if (region instanceof CustomFoldRegion custom && custom.isValid() && custom.getRenderer() instanceof ContentFoldRegionRenderer) {
                    regions.add(custom);
                }
            }
        }

        if (regions.isEmpty() && myRendered.isEmpty()) {
            return;
        }

        myLayingOut = true;
        try {
            Set<CustomFoldRegion> gone = new HashSet<>(myRendered.keySet());
            regions.forEach(gone::remove);
            for (CustomFoldRegion region : gone) {
                myRendered.remove(region).document().dispose();
            }

            int width = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, surface.viewport().width()));

            List<CustomFoldRegion> resized = new ArrayList<>();
            boolean changed = !gone.isEmpty();

            for (CustomFoldRegion region : regions) {
                ContentFoldRegionRenderer renderer = (ContentFoldRegionRenderer) region.getRenderer();
                FoldRegionContent content = renderer.getContent(region);
                LayoutKey key = new LayoutKey(
                    content.html(),
                    css(content),
                    QApplication.font().toString(),
                    startX(content),
                    width
                );

                Rendered rendered = myRendered.get(region);
                if (rendered == null || !rendered.key().equals(key)) {
                    if (rendered != null) {
                        rendered.document().dispose();
                    }
                    rendered = new Rendered(key, content, createDocument(key));
                    myRendered.put(region, rendered);
                    changed = true;
                }

                int height = (int) Math.ceil(rendered.document().size().height()) + 2 * (TOP_BOTTOM_INSETS + TOP_BOTTOM_MARGINS);
                if (renderer.calcWidthInPixels(region) != width || renderer.calcHeightInPixels(region) != height) {
                    renderer.setContentSize(width, height);
                    resized.add(region);
                }
            }

            if (!resized.isEmpty()) {
                EditorScrollingPositionKeeper keeper = new EditorScrollingPositionKeeper(myEditor);
                keeper.savePosition();
                resized.forEach(CustomFoldRegion::update);
                myEditor.getRowLayout().invalidate();
                surface.updateScrollRanges();
                keeper.restorePosition(false);
                myEditor.getComponentInlays().scheduleLayout();
            }

            if (changed || !resized.isEmpty()) {
                surface.viewport().update();
                surface.updateGutter();
            }
        }
        finally {
            myLayingOut = false;
        }
    }

    private int startX(FoldRegionContent content) {
        int offset = content.indentOffset();
        return offset < 0 ? 0 : myEditor.visualPositionToXY(myEditor.offsetToVisualPosition(offset)).x;
    }

    private static QTextDocument createDocument(LayoutKey key) {
        QTextDocument document = new QTextDocument();
        document.setDocumentMargin(0);
        document.setDefaultFont(QApplication.font());
        document.setDefaultStyleSheet(key.css());
        document.setHtml(key.html());
        document.setTextWidth(Math.max(1, key.width() - key.startX() - LEFT_INSET - RIGHT_INSET));
        return document;
    }

    private String css(FoldRegionContent content) {
        ColorValue text = textColor(content);

        ColorValue link = color(content.linkColorKey());
        String css = "a {color: " + name(link == null ? text : link) + "; text-decoration: none}";

        TextAttributes code = attributes(content.codeKey());
        if (code != null) {
            ColorValue foreground = code.getForegroundColor();
            ColorValue background = code.getBackgroundColor();
            css += "code {color: " + name(foreground == null ? text : foreground)
                + (background == null ? "" : "; background-color: " + name(background)) + "}";
        }
        return css;
    }

    private static String name(ColorValue color) {
        return TargetQt.to(color).name(QColor.NameFormat.HexRgb);
    }

    private ColorValue textColor(FoldRegionContent content) {
        TextAttributes attributes = attributes(content.textKey());
        ColorValue color = attributes == null ? null : attributes.getForegroundColor();
        return color == null ? myEditor.getColorsScheme().getDefaultForeground() : color;
    }

    private @Nullable TextAttributes attributes(TextAttributesKey key) {
        return myEditor.getColorsScheme().getAttributes(key);
    }

    private @Nullable ColorValue color(@Nullable EditorColorKey key) {
        EditorColorsScheme scheme = myEditor.getColorsScheme();
        return key == null ? null : scheme.getColor(key);
    }

    /**
     * Draws the content of a region with the top of its row at {@code y}.
     */
    public void paint(QPainter painter, CustomFoldRegion region, int y, int scrollX) {
        Rendered rendered = myRendered.get(region);
        if (rendered == null) {
            return;
        }

        int x = rendered.key().startX() - scrollX;
        int top = y + TOP_BOTTOM_MARGINS;
        int height = region.getHeightInPixels() - 2 * TOP_BOTTOM_MARGINS;

        ColorValue guide = color(rendered.content().guideColorKey());
        if (guide != null) {
            painter.fillRect(new QRect(x, top, GUIDE_WIDTH, height), TargetQt.to(guide));
        }

        QAbstractTextDocumentLayout.PaintContext context = new QAbstractTextDocumentLayout.PaintContext();
        QPalette palette = new QPalette(QApplication.palette());
        palette.setColor(QPalette.ColorRole.Text, TargetQt.to(textColor(rendered.content())));
        context.setPalette(palette);

        painter.save();
        painter.translate(x + LEFT_INSET, top + TOP_BOTTOM_INSETS);
        rendered.document().documentLayout().draw(painter, context);
        painter.restore();
    }

    /**
     * @param point in the coordinates of the document, the scroll offset included
     */
    public @Nullable CustomFoldRegion regionAt(Point point) {
        if (myRendered.isEmpty()) {
            return null;
        }
        int visualLine = myEditor.getRowLayout().yToVisualLine(point.y);
        if (visualLine >= myEditor.getVisualLines().getVisualLineCount()) {
            return null;
        }
        CustomFoldRegion region = regionAt(visualLine);
        if (region == null) {
            return null;
        }
        int top = myEditor.getRowLayout().visualLineToY(visualLine);
        return point.y >= top && point.y < top + region.getHeightInPixels() ? region : null;
    }

    public @Nullable String linkAt(CustomFoldRegion region, Point point) {
        Rendered rendered = myRendered.get(region);
        if (rendered == null) {
            return null;
        }
        int visualLine = myEditor.getVisualLines().offsetToVisualLine(region.getStartOffset());
        int top = myEditor.getRowLayout().visualLineToY(visualLine);
        String href = rendered.document().documentLayout().anchorAt(new QPointF(
            point.x - rendered.key().startX() - LEFT_INSET,
            point.y - top - TOP_BOTTOM_MARGINS - TOP_BOTTOM_INSETS
        ));
        return href == null || href.isEmpty() ? null : href;
    }

    public void dispose() {
        myRendered.values().forEach(rendered -> rendered.document().dispose());
        myRendered.clear();
    }
}
