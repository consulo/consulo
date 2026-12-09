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
package consulo.desktop.awt.editor.impl.internal.inlay;

import consulo.codeEditor.ContentInlayRenderer;
import consulo.codeEditor.DefaultLanguageHighlighterColors;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayContent;
import consulo.codeEditor.InlayContentSegment;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseEventArea;
import consulo.codeEditor.event.EditorMouseListener;
import consulo.codeEditor.event.EditorMouseMotionListener;
import consulo.codeEditor.impl.EditorSettingsExternalizable;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.EditorFontType;
import consulo.colorScheme.TextAttributes;
import consulo.desktop.awt.editor.impl.internal.DesktopEditorImpl;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.cursor.StandardCursors;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.image.Image;
import consulo.ui.image.ImageEffects;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The inlays given by their content alone ({@link ContentInlayRenderer}) in the awt editor: measured and drawn here as
 * a rounded chip with their images and texts, the way the other frontends draw them, and clicked - a click on a part
 * which answers one goes to the renderer.
 *
 * @author VISTALL
 * @since 2026-12-10
 */
public class DesktopEditorContentInlays implements EditorMouseListener, EditorMouseMotionListener {
    private static final int ARC = 8;
    private static final int VERTICAL_INSET = 1;
    private static final float SMALLER_FONT_SCALE = 0.9f;

    private final DesktopEditorImpl myEditor;
    private boolean myHandCursor;

    public DesktopEditorContentInlays(DesktopEditorImpl editor) {
        myEditor = editor;
        editor.addEditorMouseListener(this);
        editor.addEditorMouseMotionListener(this);
    }

    public int widthOf(InlayContent content) {
        return 2 * (ContentInlayRenderer.MARGIN + ContentInlayRenderer.PADDING) + contentWidth(content);
    }

    private int contentWidth(InlayContent content) {
        int width = 0;
        for (InlayContentSegment segment : content.segments()) {
            width += segmentWidth(segment, content.smallerFont());
        }
        return width;
    }

    private int segmentWidth(InlayContentSegment segment, boolean smaller) {
        Image image = segment.image();
        int width = image == null ? 0 : scaled(image).getWidth();
        if (!segment.text().isEmpty()) {
            width += myEditor.getContentComponent().getFontMetrics(hintFont(smaller)).stringWidth(segment.text());
        }
        return width;
    }

    public void paint(Inlay<?> inlay, ContentInlayRenderer renderer, Graphics2D g, Rectangle2D region) {
        InlayContent content = renderer.getContent(inlay);
        EditorColorsScheme scheme = myEditor.getColorsScheme();
        int lineHeight = myEditor.getLineHeight();
        double x = region.getX();
        int y = (int) region.getY();

        Graphics2D graphics = (Graphics2D) g.create();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            double chipX = x + ContentInlayRenderer.MARGIN;
            double chipWidth = Math.max(0, region.getWidth() - 2 * ContentInlayRenderer.MARGIN);
            ColorValue background = backgroundOf(scheme, content);
            if (background != null) {
                graphics.setColor(TargetAWT.to(background));
                graphics.fill(new RoundRectangle2D.Double(chipX, y + VERTICAL_INSET, chipWidth, lineHeight - 2 * VERTICAL_INSET, ARC, ARC));
            }

            Font font = hintFont(content.smallerFont());
            graphics.setFont(font);
            int baseline = y + myEditor.getAscent();
            int cursor = (int) Math.round(chipX) + ContentInlayRenderer.PADDING;
            for (InlayContentSegment segment : content.segments()) {
                Image image = segment.image();
                if (image != null) {
                    Image drawn = scaled(image);
                    TargetAWT.to(drawn).paintIcon(myEditor.getContentComponent(), graphics, cursor, y + (lineHeight - drawn.getHeight()) / 2);
                    cursor += drawn.getWidth();
                }

                if (!segment.text().isEmpty()) {
                    TextAttributes attributes = attributesOf(scheme, segment);
                    ColorValue foreground = attributes == null ? null : attributes.getForegroundColor();
                    graphics.setColor(TargetAWT.to(foreground == null ? scheme.getDefaultForeground() : foreground));
                    graphics.drawString(segment.text(), cursor, baseline);
                    cursor += graphics.getFontMetrics(font).stringWidth(segment.text());
                }
            }
        }
        finally {
            graphics.dispose();
        }
    }

    /**
     * The chip is one colour, taken from the first run which names one.
     */
    private @Nullable ColorValue backgroundOf(EditorColorsScheme scheme, InlayContent content) {
        for (InlayContentSegment segment : content.segments()) {
            TextAttributes attributes = attributesOf(scheme, segment);
            if (attributes != null && attributes.getBackgroundColor() != null) {
                return attributes.getBackgroundColor();
            }
        }
        return null;
    }

    private static @Nullable TextAttributes attributesOf(EditorColorsScheme scheme, InlayContentSegment segment) {
        TextAttributes attributes = segment.attributesKey() == null ? null : scheme.getAttributes(segment.attributesKey());
        return attributes != null ? attributes : scheme.getAttributes(DefaultLanguageHighlighterColors.INLINE_PARAMETER_HINT);
    }

    /**
     * The font of a hint: the interface font unless the settings ask for the editor one - a hint is not code.
     */
    private Font hintFont(boolean smaller) {
        Font editorFont = TargetAWT.to(myEditor.getColorsScheme().getFont(EditorFontType.PLAIN));
        Font base = EditorSettingsExternalizable.getInstance().isUseEditorFontInInlays()
            ? editorFont
            : UIUtil.getLabelFont().deriveFont((float) editorFont.getSize());
        return smaller ? base.deriveFont(base.getSize2D() * SMALLER_FONT_SCALE) : base;
    }

    /**
     * An image taller than the line is drawn as high as the line.
     */
    private Image scaled(Image image) {
        int limit = Math.max(1, myEditor.getLineHeight() - 2 * VERTICAL_INSET);
        if (image.getHeight() <= limit) {
            return image;
        }
        int width = Math.max(1, Math.round(image.getWidth() * (float) limit / image.getHeight()));
        return ImageEffects.resize(image, width, limit);
    }

    /**
     * Which run of the content is under the pointer, or -1 when the pointer is on the margin or the padding.
     */
    private int segmentAt(Inlay<?> inlay, ContentInlayRenderer renderer, int xInInlay) {
        InlayContent content = renderer.getContent(inlay);
        int cursor = ContentInlayRenderer.MARGIN + ContentInlayRenderer.PADDING;
        int index = 0;
        for (InlayContentSegment segment : content.segments()) {
            int width = segmentWidth(segment, content.smallerFont());
            if (xInInlay >= cursor && xInInlay < cursor + width) {
                return index;
            }
            cursor += width;
            index++;
        }
        return -1;
    }

    @Override
    @RequiredUIAccess
    public void mouseClicked(EditorMouseEvent e) {
        if (e.isConsumed() || e.getArea() != EditorMouseEventArea.EDITING_AREA || !(e.getInlay() instanceof Inlay<?> inlay)
            || !(inlay.getRenderer() instanceof ContentInlayRenderer renderer)) {
            return;
        }

        int segment = segmentAt(inlay, renderer, e.getMouseEvent());
        boolean controlDown = isControlDown(e.getMouseEvent());
        if (segment >= 0 && renderer.hasClickAction(inlay, segment) && (controlDown || renderer.hasPlainClickAction(inlay, segment))) {
            e.consume();
            renderer.handleClick(inlay, segment, e, controlDown);
        }
    }

    @Override
    @RequiredUIAccess
    public void mouseMoved(EditorMouseEvent e) {
        boolean handCursor = false;
        if (e.getArea() == EditorMouseEventArea.EDITING_AREA && e.getInlay() instanceof Inlay<?> inlay
            && inlay.getRenderer() instanceof ContentInlayRenderer renderer) {
            int segment = segmentAt(inlay, renderer, e.getMouseEvent());
            handCursor = segment >= 0 && renderer.hasClickAction(inlay, segment)
                && (isControlDown(e.getMouseEvent()) || renderer.hasPlainClickAction(inlay, segment));
        }
        if (handCursor != myHandCursor) {
            myHandCursor = handCursor;
            myEditor.setCustomCursor(DesktopEditorContentInlays.class, handCursor ? StandardCursors.HAND : null);
        }
    }

    private int segmentAt(Inlay<?> inlay, ContentInlayRenderer renderer, MouseEvent event) {
        Rectangle bounds = inlay.getBounds();
        return bounds == null ? -1 : segmentAt(inlay, renderer, event.getX() - bounds.x);
    }

    private static boolean isControlDown(MouseEvent event) {
        return event.isControlDown() || event.isMetaDown();
    }
}
