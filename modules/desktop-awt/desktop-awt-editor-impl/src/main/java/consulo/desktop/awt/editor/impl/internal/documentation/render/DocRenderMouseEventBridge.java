// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.documentation.render;

import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.CustomFoldRegionRenderer;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseEventArea;
import consulo.codeEditor.event.EditorMouseListener;
import consulo.codeEditor.event.EditorMouseMotionListener;
import consulo.ui.ex.awt.internal.GuiUtils;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import org.jspecify.annotations.Nullable;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;

final class DocRenderMouseEventBridge implements EditorMouseListener, EditorMouseMotionListener {
    private final DocRenderSelectionManager mySelectionManager;
    private DesktopAWTDocRenderer.EditorInlineHtmlPane myMouseOverPane;
    private DesktopAWTDocRenderer.EditorInlineHtmlPane myDragPane;

    DocRenderMouseEventBridge(DocRenderSelectionManager selectionManager) {
        mySelectionManager = selectionManager;
    }

    @Override
    public void mouseMoved(EditorMouseEvent event) {
        if (event.getArea() != EditorMouseEventArea.EDITING_AREA) {
            return;
        }

        DesktopAWTDocRenderer.EditorInlineHtmlPane currentPane = redispatchEvent(event, MouseEvent.MOUSE_MOVED, null);
        if (currentPane == null) {
            restoreCursor();
        }
        else {
            ((EditorEx) event.getEditor()).setCustomCursor(DocRenderMouseEventBridge.class, TargetAWT.from(currentPane.getCursor()));
            if (currentPane != myMouseOverPane) {
                if (myMouseOverPane != null) {
                    dispatchMouseExitEvent(myMouseOverPane);
                }
                myMouseOverPane = currentPane;
            }
        }
    }

    @Override
    public void mouseDragged(EditorMouseEvent e) {
        if (e.getArea() != EditorMouseEventArea.EDITING_AREA) {
            return;
        }

        checkPaneSelection(redispatchEvent(e, MouseEvent.MOUSE_DRAGGED, myDragPane));
        if (myDragPane != null) {
            e.consume();
        }
    }

    @Override
    public void mouseExited(EditorMouseEvent event) {
        if (event.getArea() != EditorMouseEventArea.EDITING_AREA) {
            return;
        }

        restoreCursor();
    }

    @Override
    public void mousePressed(EditorMouseEvent event) {
        if (event.getArea() != EditorMouseEventArea.EDITING_AREA) {
            return;
        }

        myDragPane = redispatchEvent(event, MouseEvent.MOUSE_PRESSED, null);
        checkPaneSelection(myDragPane);
    }

    @Override
    public void mouseReleased(EditorMouseEvent event) {
        if (event.getArea() != EditorMouseEventArea.EDITING_AREA) {
            return;
        }

        checkPaneSelection(redispatchEvent(event, MouseEvent.MOUSE_RELEASED, null));
        myDragPane = null;
    }

    @Override
    public void mouseClicked(EditorMouseEvent event) {
        if (event.getArea() != EditorMouseEventArea.EDITING_AREA) {
            return;
        }

        checkPaneSelection(redispatchEvent(event, MouseEvent.MOUSE_CLICKED, null));
    }

    private void restoreCursor() {
        if (myMouseOverPane != null) {
            dispatchMouseExitEvent(myMouseOverPane);
            ((EditorEx) myMouseOverPane.getEditor()).setCustomCursor(DocRenderMouseEventBridge.class, null);
            myMouseOverPane = null;
        }
    }

    private void checkPaneSelection(@Nullable DesktopAWTDocRenderer.EditorInlineHtmlPane pane) {
        if (pane != null && pane.hasSelection()) {
            mySelectionManager.setPaneWithSelection(pane);
        }
    }

    private static @Nullable DesktopAWTDocRenderer.EditorInlineHtmlPane redispatchEvent(EditorMouseEvent event,
                                                                             // we need a separately passed eventId because EditorImpl dispatches MOUSE_RELEASED
                                                                             // events to both 'mouseReleased' and 'mouseClicked' methods in listeners
                                                                             int eventId,
                                                                             @Nullable DesktopAWTDocRenderer.EditorInlineHtmlPane targetPane) {
        MouseEvent mouseEvent = event.getMouseEvent();
        Point mousePoint = mouseEvent.getPoint();
        Editor editor = event.getEditor();
        FoldRegion foldRegion = event.getCollapsedFoldRegion();
        if (foldRegion instanceof CustomFoldRegion cfr) {
            CustomFoldRegionRenderer r = cfr.getRenderer();
            if (r instanceof DesktopAWTDocRenderer renderer) {
                Rectangle relativeBounds =
                    renderer.getEditorPaneBoundsWithinRenderer(cfr.getWidthInPixels(), cfr.getHeightInPixels());
                Point location = cfr.getLocation();
                assert location != null;
                int x = mousePoint.x - location.x - relativeBounds.x;
                int y = mousePoint.y - location.y - relativeBounds.y;
                if (x >= 0 && x < relativeBounds.width && y >= 0 && y < relativeBounds.height) {
                    DesktopAWTDocRenderer.EditorInlineHtmlPane editorInlineHtmlPane =
                        renderer.getRendererComponent(editor, relativeBounds.width, null);
                    if (eventId != MouseEvent.MOUSE_DRAGGED || targetPane == editorInlineHtmlPane) {
                        int button = mouseEvent.getButton();
                        dispatchEvent(editorInlineHtmlPane, new MouseEvent(editorInlineHtmlPane, eventId, 0,
                            mouseEvent.getModifiersEx(), x, y,
                            mouseEvent.getClickCount(), false,
                            // hack to process middle-button clicks (JEditorPane ignores them)
                            button == MouseEvent.BUTTON2 ? MouseEvent.BUTTON1 : button));
                        return editorInlineHtmlPane;
                    }
                }
            }
        }
        return null;
    }

    private static void dispatchEvent(DesktopAWTDocRenderer.EditorInlineHtmlPane editorInlineHtmlPane, MouseEvent event) {
        editorInlineHtmlPane.doWithRepaintTracking(() -> GuiUtils.processEvent(editorInlineHtmlPane, event));
    }

    private static void dispatchMouseExitEvent(DesktopAWTDocRenderer.EditorInlineHtmlPane editorInlineHtmlPane) {
        dispatchEvent(editorInlineHtmlPane,
            new MouseEvent(editorInlineHtmlPane, MouseEvent.MOUSE_EXITED, 0, 0, 0, 0, 0, false));
    }
}
