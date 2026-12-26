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
package consulo.desktop.awt.editor.impl.internal.documentation.render;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.Editor;
import consulo.codeEditor.RealEditor;
import consulo.codeEditor.VisualPosition;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseListener;
import consulo.codeEditor.event.EditorMouseMotionListener;
import consulo.codeEditor.event.VisibleAreaEvent;
import consulo.codeEditor.event.VisibleAreaListener;
import consulo.codeEditor.impl.FontInfo;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.language.editor.impl.internal.documentation.render.DocRenderFrontend;
import consulo.language.editor.impl.internal.documentation.render.DocRenderItem;
import consulo.language.editor.impl.internal.documentation.render.DocRenderItemImpl;
import consulo.language.editor.impl.internal.documentation.render.DocRenderItemManager;
import consulo.language.editor.impl.internal.documentation.render.DocRenderItemUpdater;
import consulo.language.editor.impl.internal.documentation.render.DocRenderer;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.util.Collection;

/**
 * Renders the comments with a swing html pane, which also takes the mouse and the selection.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.AWT)
public class DesktopAWTDocRenderFrontend implements DocRenderFrontend {
    @Override
    public DocRenderer createRenderer(DocRenderItem item) {
        return new DesktopAWTDocRenderer(item);
    }

    @Override
    public boolean isGutterIconShownOnHover() {
        return true;
    }

    @Override
    @RequiredUIAccess
    public void clearCaches(Editor editor) {
        DesktopAWTDocRenderer.clearCachedLoadingPane(editor);
    }

    @Override
    @RequiredUIAccess
    public void install(Editor editor, Disposable parentDisposable) {
        DocRenderSelectionManager selectionManager = new DocRenderSelectionManager(editor);
        Disposer.register(parentDisposable, selectionManager);
        DocRenderMouseEventBridge mouseEventBridge = new DocRenderMouseEventBridge(selectionManager);
        editor.addEditorMouseListener(mouseEventBridge, parentDisposable);
        editor.addEditorMouseMotionListener(mouseEventBridge);
        Disposer.register(parentDisposable, () -> editor.removeEditorMouseMotionListener(mouseEventBridge));
        IconVisibilityController iconVisibilityController = new IconVisibilityController();
        editor.addEditorMouseListener(iconVisibilityController, parentDisposable);
        editor.addEditorMouseMotionListener(iconVisibilityController);
        Disposer.register(parentDisposable, () -> editor.removeEditorMouseMotionListener(iconVisibilityController));
        editor.getScrollingModel().addVisibleAreaListener(iconVisibilityController, parentDisposable);
        Disposer.register(parentDisposable, iconVisibilityController);
        editor.getScrollingModel().addVisibleAreaListener(new MyVisibleAreaListener(editor), parentDisposable);
    }

    private static final class MyVisibleAreaListener implements VisibleAreaListener {
        private int lastWidth;
        private AffineTransform lastFrcTransform;

        MyVisibleAreaListener(Editor editor) {
            lastWidth = DesktopAWTDocRenderer.calcWidth(editor);
            lastFrcTransform = getTransform(editor);
        }

        @Override
        public void visibleAreaChanged(VisibleAreaEvent e) {
            if (e.getNewRectangle().isEmpty()) {
                return; // ignore switching between tabs
            }
            Editor editor = e.getEditor();
            int newWidth = DesktopAWTDocRenderer.calcWidth(editor);
            AffineTransform transform = getTransform(editor);
            if (newWidth != lastWidth || !transform.equals(lastFrcTransform)) {
                lastWidth = newWidth;
                lastFrcTransform = transform;
                DocRenderItemUpdater.updateRenderers(editor, false);
            }
        }

        private static AffineTransform getTransform(Editor editor) {
            return FontInfo.getFontRenderContext(editor.getContentComponent()).getTransform();
        }
    }

    private static final class IconVisibilityController
        implements EditorMouseListener, EditorMouseMotionListener, VisibleAreaListener, Disposable {
        private DocRenderItem myCurrentItem;
        private Editor myQueuedEditor;

        @Override
        public void mouseMoved(EditorMouseEvent e) {
            doUpdate(e.getEditor(), e);
        }

        @Override
        public void mouseExited(EditorMouseEvent e) {
            doUpdate(e.getEditor(), e);
        }

        @Override
        public void visibleAreaChanged(VisibleAreaEvent e) {
            RealEditor editor = (RealEditor) e.getEditor();
            if (editor.isCursorHidden()) {
                return;
            }
            if (myQueuedEditor == null) {
                myQueuedEditor = editor;
                // delay update: multiple visible area updates within same EDT event will cause only one icon update,
                // and we'll not observe the item in inconsistent state during toggling
                SwingUtilities.invokeLater(() -> {
                    if (myQueuedEditor != null && !myQueuedEditor.isDisposed()) {
                        doUpdate(myQueuedEditor, null);
                    }
                    myQueuedEditor = null;
                });
            }
        }

        private void doUpdate(Editor editor, @Nullable EditorMouseEvent event) {
            int y = 0;
            int offset = -1;
            if (event == null) {
                PointerInfo info = MouseInfo.getPointerInfo();
                if (info != null) {
                    Point screenPoint = info.getLocation();
                    Component component = editor.getComponent();
                    Point componentPoint = new Point(screenPoint);
                    SwingUtilities.convertPointFromScreen(componentPoint, component);
                    if (new Rectangle(component.getSize()).contains(componentPoint)) {
                        Point editorPoint = new Point(screenPoint);
                        SwingUtilities.convertPointFromScreen(editorPoint, editor.getContentComponent());
                        y = editorPoint.y;
                        offset = editor.visualPositionToOffset(new VisualPosition(editor.yToVisualLine(y), 0));
                    }
                }
            }
            else {
                y = event.getMouseEvent().getY();
                offset = event.getOffset();
            }
            DocRenderItem item = offset < 0 ? null : findItem(editor, y, offset);
            if (item != myCurrentItem) {
                if (myCurrentItem != null) {
                    myCurrentItem.setIconVisible(false);
                }
                myCurrentItem = item;
                if (myCurrentItem != null) {
                    myCurrentItem.setIconVisible(true);
                }
            }
        }

        @Override
        public void dispose() {
            myCurrentItem = null;
            myQueuedEditor = null;
        }

        private static @Nullable DocRenderItem findItem(Editor editor, int y, int neighborOffset) {
            Document document = editor.getDocument();
            int lineNumber = document.getLineNumber(neighborOffset);
            int searchStartOffset = document.getLineStartOffset(Math.max(0, lineNumber - 1));
            int searchEndOffset = document.getLineEndOffset(lineNumber);
            Collection<DocRenderItemImpl> items = DocRenderItemManager.getInstance().getItems(editor);
            if (items == null) {
                return null;
            }
            for (DocRenderItemImpl item : items) {
                RangeHighlighter highlighter = item.getHighlighter();
                if (highlighter.isValid()
                    && highlighter.getStartOffset() <= searchEndOffset
                    && highlighter.getEndOffset() >= searchStartOffset) {
                    int itemStartY = 0;
                    int itemEndY = 0;
                    CustomFoldRegion foldRegion = item.getFoldRegion();
                    if (foldRegion == null) {
                        RealEditor realEditor = (RealEditor) editor;
                        itemStartY = editor.visualLineToY(realEditor.offsetToVisualLine(highlighter.getStartOffset(), false));
                        itemEndY = editor.visualLineToY(realEditor.offsetToVisualLine(highlighter.getEndOffset(), true))
                            + editor.getLineHeight();
                    }
                    else {
                        Point location = foldRegion.getLocation();
                        if (location != null) {
                            itemStartY = location.y;
                            itemEndY = itemStartY + foldRegion.getHeightInPixels();
                        }
                    }
                    if (y >= itemStartY && y < itemEndY) {
                        return item;
                    }
                    break;
                }
            }
            return null;
        }
    }
}
