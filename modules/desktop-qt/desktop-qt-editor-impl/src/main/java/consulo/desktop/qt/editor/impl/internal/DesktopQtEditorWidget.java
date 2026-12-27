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
import consulo.codeEditor.ContentFoldRegionRenderer;
import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.SelectionModel;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseEventArea;
import consulo.desktop.qt.ui.impl.DesktopQtInputDetails;
import consulo.desktop.qt.ui.impl.DesktopQtKeymapWidget;
import consulo.desktop.qt.ui.impl.QtComponentDelegate;
import consulo.document.DocCommandGroupId;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.localize.LocalizeValue;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.cursor.StandardCursors;
import consulo.ui.event.ComponentEvent;
import consulo.ui.event.details.KeyCode;
import consulo.undoRedo.CommandProcessor;
import io.qt.core.QCoreApplication;
import io.qt.core.QEvent;
import io.qt.core.QPoint;
import io.qt.core.QRect;
import io.qt.core.QSize;
import io.qt.core.QTimer;
import io.qt.core.Qt;
import io.qt.gui.QCursor;
import io.qt.gui.QFocusEvent;
import io.qt.gui.QHelpEvent;
import io.qt.gui.QKeyEvent;
import io.qt.gui.QMouseEvent;
import io.qt.gui.QPaintEvent;
import io.qt.gui.QPainter;
import io.qt.gui.QResizeEvent;
import io.qt.widgets.QAbstractScrollArea;
import io.qt.widgets.QApplication;
import io.qt.widgets.QScrollBar;
import io.qt.widgets.QSizePolicy;
import io.qt.widgets.QToolTip;
import io.qt.widgets.QWidget;

import java.awt.Point;
import java.util.function.IntConsumer;

/**
 * The editor surface itself: a scroll area whose viewport is painted by the editor rather than by child widgets.
 * <p>
 * Unlike the awt frontend - where {@code EditorComponentImpl} is a plain {@code JComponent} sized to the whole
 * document and a separate {@code JScrollPane} moves it around - qt keeps the surface viewport-sized and applies the
 * scroll offset while painting. The awt painter already expresses that translation through its own y shift, so the
 * paint code ports across unchanged.
 *
 * @author VISTALL
 * @since 2026-08-16
 */
public class DesktopQtEditorWidget extends QAbstractScrollArea implements DesktopQtKeymapWidget {
    private static int ourKeyPressDepth;

    private final DesktopQtEditorImpl myEditor;
    private final DesktopQtEditorPainter myPainter;
    private final DesktopQtEditorKeyHandler myKeyHandler;
    private final DesktopQtEditorGutterWidget myGutter;
    private final DesktopQtEditorLinkNavigation myLinkNavigation;
    private final QTimer myCaretBlinkTimer;

    private int myTextHeight;
    private int myRequiredTextHeight;

    private boolean myCaretBlinkOn = true;
    private boolean mySelecting;
    private boolean myDoubleClicked;
    // the press went to a hint which answered it: its release is the hint's too, not a gesture of the text
    private boolean myInlayPressed;
    private boolean myOverFoldLink;

    /**
     * Where the current selection is being dragged from. Negative when there is nothing to extend.
     */
    private int mySelectionAnchor = -1;

    public DesktopQtEditorWidget(QWidget parent, DesktopQtEditorImpl editor) {
        super(parent);
        myEditor = editor;
        myPainter = new DesktopQtEditorPainter(editor);
        myKeyHandler = new DesktopQtEditorKeyHandler(editor);
        myGutter = new DesktopQtEditorGutterWidget(this, editor);
        myLinkNavigation = new DesktopQtEditorLinkNavigation(editor);

        viewport().setAutoFillBackground(false);
        viewport().setCursor(new QCursor(Qt.CursorShape.IBeamCursor));
        // moves with no button held are what a ctrl hover is made of
        viewport().setMouseTracking(true);
        setFrameShape(Shape.NoFrame);
        setFocusPolicy(Qt.FocusPolicy.StrongFocus);
        setSizePolicy(QSizePolicy.Policy.Expanding, QSizePolicy.Policy.Expanding);

        myCaretBlinkTimer = new QTimer(this);
        // qt reports a full on-off cycle, so each half of it is one toggle
        myCaretBlinkTimer.setInterval(Math.max(100, QApplication.cursorFlashTime() / 2));
        myCaretBlinkTimer.timeout.connect(this::toggleCaretBlink);
        myCaretBlinkTimer.start();
    }

    public DesktopQtEditorGutterWidget getGutter() {
        return myGutter;
    }

    /**
     * Takes the room the gutter and the error strip need out of the viewport and puts them in it. Called whenever
     * anything either width depends on moves - the line count growing a digit widens the gutter, and the text has
     * to step aside for that.
     */
    public void updateSideAreas() {
        int gutterWidth = myGutter.preferredWidth();

        boolean mirrored = myEditor.isMirrored();
        int left = mirrored ? 0 : gutterWidth;
        int right = mirrored ? gutterWidth : 0;
        if (viewportMargins().left() != left || viewportMargins().right() != right) {
            setViewportMargins(left, 0, right, 0);
        }

        QRect viewportRect = viewport().geometry();

        int gutterX = mirrored ? viewportRect.right() + 1 : viewportRect.left() - gutterWidth;
        myGutter.setGeometry(gutterX, viewportRect.top(), gutterWidth, viewportRect.height());
        myGutter.setVisible(gutterWidth > 0);
        myGutter.update();
    }

    public void updateMirrored() {
        setLayoutDirection(myEditor.isMirrored() ? Qt.LayoutDirection.RightToLeft : Qt.LayoutDirection.LeftToRight);
        viewport().setLayoutDirection(Qt.LayoutDirection.LeftToRight);
        horizontalScrollBar().setLayoutDirection(Qt.LayoutDirection.LeftToRight);
        myGutter.setLayoutDirection(Qt.LayoutDirection.LeftToRight);
        updateSideAreas();
        myGutter.update();
        viewport().update();
    }

    public void updateGutter() {
        myGutter.update();
    }

    public void updateScrollRanges() {
        Document document = myEditor.getDocument();

        int lineHeight = myEditor.getLineHeight();
        // rows on screen, not lines in the file - a collapsed region takes several of the second and one of the first,
        // and a component inlay adds the room of its component
        int documentHeight = myEditor.getRowLayout().getContentHeight();
        int viewportHeight = viewport().height();

        verticalScrollBar().setSingleStep(lineHeight);
        verticalScrollBar().setPageStep(viewportHeight);
        verticalScrollBar().setRange(0, Math.max(0, documentHeight - viewportHeight));

        int documentWidth = myEditor.getDocumentWidth();
        int viewportWidth = viewport().width();

        horizontalScrollBar().setSingleStep((int) Math.ceil(myEditor.getFontMetrics().getSpaceWidth()));
        horizontalScrollBar().setPageStep(viewportWidth);
        horizontalScrollBar().setRange(0, Math.max(0, documentWidth - viewportWidth));

        applyFitContentHeight();
    }

    /**
     * An editor which fits its content is at least as tall as its rows, with the horizontal scroll bar under them while
     * they are wider than it; the container it stands in scrolls it.
     */
    void applyFitContentHeight() {
        if (!myEditor.isFitContentHeight() || isDisposed()) {
            return;
        }
        setVerticalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff);

        int height = myEditor.getRowLayout().getContentHeight() + frameWidth() * 2;
        QScrollBar bar = horizontalScrollBar();
        if (bar.maximum() > bar.minimum()) {
            height += bar.sizeHint().height();
        }
        if (minimumHeight() != height) {
            setMinimumHeight(height);
        }
    }

    /**
     * Repaints the band a range of lines occupies and nothing else, the counterpart of the awt {@code doRepaint}.
     * <p>
     * The whole surface is one widget, so a repaint that named no range would redraw every visible line - which
     * is what made a selection drag or a highlighting pass crawl. Qt coalesces the regions of several
     * {@code update} calls before the next paint, so asking often is cheap.
     */
    public void repaintLines(int startLine, int endLine) {
        int lineHeight = myEditor.getLineHeight();
        int scrollY = verticalScrollBar().value();

        DesktopQtEditorRowLayout rowLayout = myEditor.getRowLayout();
        int y = rowLayout.visualLineToY(Math.min(startLine, endLine)) - scrollY;
        int height = rowLayout.visualLineToY(Math.max(startLine, endLine)) + lineHeight - scrollY - y;

        // a caret sits at the very edge of its line and an underline may sit just below it, so the band is
        // stretched by a pixel on each side rather than clipping either away
        viewport().update(0, y - 1, viewport().width(), height + 2);
        myGutter.update(0, y - 1, myGutter.width(), height + 2);
    }

    /**
     * Puts the caret back on and restarts its cycle, without saying what to redraw - the caller repaints the
     * lines it touched. A blink that reset the timer and repainted everything would undo the incremental repaint.
     */
    public void restartCaretBlink() {
        myCaretBlinkOn = true;
        myCaretBlinkTimer.start();
    }

    private void toggleCaretBlink() {
        myCaretBlinkOn = !myCaretBlinkOn;

        repaintCarets();
    }

    /**
     * Redraws only the rows the carets are on. The blink fires twice a second forever, so repainting the whole
     * surface for it kept the editor busy even while nothing was happening.
     */
    public void repaintCarets() {
        for (Caret caret : myEditor.getCaretModel().getAllCarets()) {
            int line = caret.getLogicalPosition().line;

            repaintLines(line, line);
        }
    }

    /**
     * A scroll area asks for room enough to show a couple of hundred pixels of its content and refuses to go below
     * what its frame and scroll bars occupy. Either would be answered by the container growing, which is backwards
     * here: it is the window that decides how much of the document is on screen, and the surface scrolls to the
     * rest. So the surface names no size of its own and takes whatever the layout has left.
     */
    @Override
    public QSize sizeHint() {
        return new QSize(0, myTextHeight);
    }

    @Override
    public QSize minimumSizeHint() {
        return new QSize(0, isInsideScrollArea() ? myTextHeight : Math.min(myTextHeight, myRequiredTextHeight));
    }

    /**
     * Asks for the room of the whole text. What scrolls the editor together with its neighbours has to give all of it,
     * without such a parent the editor can be made smaller and scrolls the text itself - otherwise a long text would push
     * the window out of the screen.
     *
     * @param height         height of the whole text
     * @param requiredHeight what is needed at least when nothing around the editor scrolls
     */
    void setTextHeight(int height, int requiredHeight) {
        if (myTextHeight != height || myRequiredTextHeight != requiredHeight) {
            myTextHeight = height;
            myRequiredTextHeight = requiredHeight;
            updateGeometry();
        }
    }

    private boolean isInsideScrollArea() {
        QWidget widget = this;
        while (!widget.isWindow()) {
            widget = widget.parentWidget();
            if (widget == null) {
                return false;
            }
            if (widget instanceof QAbstractScrollArea area && area.verticalScrollBarPolicy() != Qt.ScrollBarPolicy.ScrollBarAlwaysOff) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void resizeEvent(QResizeEvent event) {
        super.resizeEvent(event);

        updateSideAreas();
        updateScrollRanges();
        myEditor.getContentFolds().scheduleLayout();

        fireVisibleAreaChanged();
    }

    @Override
    protected void scrollContentsBy(int dx, int dy) {
        viewport().update();

        // the strip scrolls with the text vertically and stays put horizontally
        if (dy != 0) {
            myGutter.update();
        }

        fireVisibleAreaChanged();
    }

    private void fireVisibleAreaChanged() {
        myEditor.getComponentInlays().layout();

        if (myEditor.getScrollingModel() instanceof DesktopQtCodeEditorScrollingModelImpl scrollingModel) {
            scrollingModel.fireVisibleAreaChanged();
        }
    }

    @Override
    protected void mousePressEvent(QMouseEvent event) {
        if (viewport().childAt(event.pos()) != null) {
            event.accept();
            return;
        }

        if (event.button() == Qt.MouseButton.RightButton) {
            // the menu is built out of the data context, so the caret has to have reached the click before the
            // handlers are asked. a click inside the selection is meant for it and leaves the caret alone
            EditorMouseEvent pressed = editingAreaEvent(event);
            runAtOffsetAfterPendingInput(offsetAt(event), offset -> {
                placeCaretForContextMenu(offset);
                myEditor.fireMousePressed(pressed);
            });

            event.accept();
            return;
        }

        if (event.button() == Qt.MouseButton.LeftButton && myEditor.getLineFrameResize().pressed(documentPoint(event).y)) {
            event.accept();
            return;
        }

        // a hint answers the click itself when it says it does, and the caret must not move to a place it has no
        // offset for - it stands between two characters rather than on one
        DesktopQtEditorCoordinateMapper.InlayHit hit = myEditor.inlayAt(documentPoint(event));
        if (hit != null && event.button() == Qt.MouseButton.LeftButton && clickInlay(event, hit)) {
            myInlayPressed = true;
            event.accept();
            return;
        }

        if (event.button() == Qt.MouseButton.LeftButton && clickFoldLink(event)) {
            myInlayPressed = true;
            event.accept();
            return;
        }

        if (event.button() != Qt.MouseButton.LeftButton) {
            super.mousePressEvent(event);
            return;
        }

        int offset = offsetAt(event);

        // ctrl click follows the reference rather than moving the caret to it, but never the one behind a hint
        if (hit == null && isNavigationModifier(event.modifiers())) {
            runAtOffsetAfterPendingInput(offset, myLinkNavigation::navigateTo);

            event.accept();
            return;
        }

        boolean extendSelection = event.modifiers().testFlag(Qt.KeyboardModifier.ShiftModifier);
        EditorMouseEvent pressed = editingAreaEvent(event);
        // the moves which follow are a drag even while the press still waits behind input typed before it
        mySelecting = true;
        runAtOffsetAfterPendingInput(offset, pressOffset -> {
            if (extendSelection) {
                // shift keeps whatever the selection was anchored to, so a click extends the run rather than starting one
                if (mySelectionAnchor < 0) {
                    mySelectionAnchor = myEditor.getCaretModel().getOffset();
                }
            }
            else {
                mySelectionAnchor = pressOffset;
                myEditor.getSelectionModel().removeSelection();
            }

            moveCaretTo(pressOffset);

            myEditor.fireMousePressed(pressed);
        });

        // qt keeps sending moves to whoever took the press, and dropping the press would hand the drag to the
        // scroll area instead
        event.accept();
    }

    @Override
    protected void mouseMoveEvent(QMouseEvent event) {
        DesktopQtLineFrameResize lineFrameResize = myEditor.getLineFrameResize();
        if (lineFrameResize.dragged(documentPoint(event).y)) {
            event.accept();
            return;
        }

        if (!mySelecting) {
            updateLinkUnderPointer(event);
            lineFrameResize.moved(viewport(), event, documentPoint(event).y);

            super.mouseMoveEvent(event);
            return;
        }

        runAtOffsetAfterPendingInput(offsetAt(event), this::moveCaretTo);

        event.accept();
    }

    /**
     * Underlines whatever ctrl is held over, and takes the underline away as soon as it is not. The platform
     * does this from its own mouse motion listener in the awt frontend, which reads the modifiers off an awt
     * event - so the frontend drives it here instead, the way the web one does.
     */
    /**
     * A press or a move of the pointer over the text, in the shape the platform listens for.
     */
    private EditorMouseEvent editingAreaEvent(QMouseEvent event) {
        int offset = offsetAt(event);
        // a hint owns no offset of its own, so the offset under it is the one of the character it stands before -
        // resolving that would underline the code after the hint as though the pointer were over it
        boolean overText = offset >= 0 && myEditor.inlayAt(documentPoint(event)) == null;
        LogicalPosition logicalPosition = myEditor.offsetToLogicalPosition(Math.max(offset, 0));

        return new EditorMouseEvent(
            myEditor,
            DesktopQtInputDetails.mouse(viewport(), event),
            event.button() == Qt.MouseButton.RightButton,
            EditorMouseEventArea.EDITING_AREA,
            Math.max(offset, 0),
            logicalPosition,
            myEditor.logicalToVisualPosition(logicalPosition),
            overText,
            null,
            null,
            null
        );
    }

    @RequiredUIAccess
    private boolean clickInlay(QMouseEvent event, DesktopQtEditorCoordinateMapper.InlayHit hit) {
        EditorMouseEvent inlayEvent = inlayEvent(event, hit.inlay().inlay());
        return myEditor.getInlays().click(hit.inlay(), hit.xInInlay(), inlayEvent, isNavigationModifier(event.modifiers()));
    }

    @RequiredUIAccess
    private boolean clickFoldLink(QMouseEvent event) {
        Point point = documentPoint(event);
        CustomFoldRegion region = myEditor.getContentFolds().regionAt(point);
        String href = region == null ? null : myEditor.getContentFolds().linkAt(region, point);
        if (href == null || !(region.getRenderer() instanceof ContentFoldRegionRenderer renderer)) {
            return false;
        }

        renderer.handleLinkClick(
            region,
            href,
            new ComponentEvent<>(myEditor.getUIComponent(), DesktopQtInputDetails.mouse(uiComponentWidget(), event))
        );
        return true;
    }

    private EditorMouseEvent inlayEvent(QMouseEvent event, Inlay<?> inlay) {
        int offset = inlay.getOffset();
        LogicalPosition logicalPosition = myEditor.offsetToLogicalPosition(offset);

        return new EditorMouseEvent(
            myEditor,
            DesktopQtInputDetails.mouse(uiComponentWidget(), event),
            false,
            EditorMouseEventArea.EDITING_AREA,
            offset,
            logicalPosition,
            myEditor.logicalToVisualPosition(logicalPosition),
            false,
            null,
            inlay,
            null
        );
    }

    private QWidget uiComponentWidget() {
        Component component = myEditor.getUIComponent();
        QWidget widget = component instanceof QtComponentDelegate<?> delegate ? delegate.toQtComponent() : null;
        return widget != null && !widget.isDisposed() ? widget : viewport();
    }

    private void updateLinkUnderPointer(QMouseEvent event) {
        Point point = documentPoint(event);
        CustomFoldRegion region = myEditor.getContentFolds().regionAt(point);
        boolean overFoldLink = region != null && myEditor.getContentFolds().linkAt(region, point) != null;
        if (overFoldLink != myOverFoldLink) {
            myOverFoldLink = overFoldLink;
            myEditor.setCustomCursor(DesktopQtContentFolds.class, overFoldLink ? StandardCursors.HAND : null);
        }

        DesktopQtEditorCoordinateMapper.InlayHit hit = myEditor.inlayAt(documentPoint(event));
        myEditor.getInlays().updateCursor(
            hit == null ? null : hit.inlay(),
            hit == null ? 0 : hit.xInInlay(),
            isNavigationModifier(event.modifiers())
        );

        myEditor.fireMouseMoved(editingAreaEvent(event));
    }

    @Override
    protected boolean viewportEvent(QEvent event) {
        if (event.type() == QEvent.Type.Leave) {
            myEditor.getLineFrameResize().exited();
        }
        if (event.type() == QEvent.Type.ToolTip && event instanceof QHelpEvent help) {
            if (myEditor.getLineFrameResize().isTooltipShown()) {
                return true;
            }
            DesktopQtEditorCoordinateMapper.InlayHit hit = myEditor.inlayAt(documentPoint(help.pos()));
            LocalizeValue tooltip = hit == null ? LocalizeValue.empty() : myEditor.getInlays().tooltipAt(hit.inlay(), hit.xInInlay());
            if (tooltip.isNotEmpty()) {
                QToolTip.showText(help.globalPos(), tooltip.get(), viewport());
                return true;
            }

            QToolTip.hideText();
        }
        return super.viewportEvent(event);
    }

    /**
     * Control everywhere but on a mac, where the same gesture is made with command.
     */
    private static boolean isNavigationModifier(Qt.KeyboardModifiers modifiers) {
        return Platform.current().os().isMac()
            ? modifiers.testFlag(Qt.KeyboardModifier.MetaModifier)
            : modifiers.testFlag(Qt.KeyboardModifier.ControlModifier);
    }

    @Override
    protected void mouseReleaseEvent(QMouseEvent event) {
        mySelecting = false;

        if (myInlayPressed) {
            myInlayPressed = false;
            event.accept();
            return;
        }

        if (myEditor.getLineFrameResize().released()) {
            event.accept();
            return;
        }

        EditorMouseEvent released = editingAreaEvent(event);
        boolean leftButton = event.button() == Qt.MouseButton.LeftButton;
        DesktopQtEditorKeyHandler.runAfterPendingStrokes(UIAccess.current(), () -> {
            myEditor.fireMouseReleased(released);

            if (leftButton) {
                int clickCount = myDoubleClicked ? 2 : 1;
                myDoubleClicked = false;
                myEditor.fireSelectionMouseReleased(clickCount);
            }
        });

        super.mouseReleaseEvent(event);
    }

    @Override
    protected void mouseDoubleClickEvent(QMouseEvent event) {
        if (event.button() != Qt.MouseButton.LeftButton) {
            super.mouseDoubleClickEvent(event);
            return;
        }

        // the word the click landed on is the whole selection, so a drag going on from here starts over rather
        // than stretching what the first click of the double click anchored
        mySelecting = false;
        runAtOffsetAfterPendingInput(offsetAt(event), offset -> {
            EditorSettings settings = myEditor.getSettings();

            moveCaretInCommand(() -> myEditor.getCaretModel().moveToOffset(offset));
            myEditor.getCaretModel().getCurrentCaret()
                .selectWordAtCaret(settings.isMouseClickSelectionHonorsCamelWords() && settings.isCamelWords());

            mySelectionAnchor = -1;
            myDoubleClicked = true;

            restartCaretBlink();
        });

        event.accept();
    }

    private void placeCaretForContextMenu(int offset) {
        SelectionModel selectionModel = myEditor.getSelectionModel();

        if (selectionModel.hasSelection() && offset >= selectionModel.getSelectionStart() && offset <= selectionModel.getSelectionEnd()) {
            return;
        }

        selectionModel.removeSelection();
        mySelectionAnchor = offset;

        moveCaretInCommand(() -> myEditor.getCaretModel().moveToOffset(offset));

        restartCaretBlink();
    }

    /**
     * Moving the caret inside a command is what tells the daemon to run again: it restarts on the command
     * finishing, and the pass which highlights the symbol under the caret reads the offset when it is built. A
     * caret moved outside a command leaves that highlight on whatever it was over before.
     */
    private void moveCaretInCommand(Runnable move) {
        Project project = myEditor.getProject();

        CommandProcessor.getInstance().newCommand()
            .project(project)
            .document(myEditor.getDocument())
            .groupId(DocCommandGroupId.noneGroupId(myEditor.getDocument()))
            .run(move);
    }

    private void moveCaretTo(int offset) {
        moveCaretInCommand(() -> doMoveCaretTo(offset));
    }

    private void doMoveCaretTo(int offset) {
        myEditor.getCaretModel().moveToOffset(offset);

        if (mySelectionAnchor >= 0 && mySelectionAnchor != offset) {
            myEditor.getSelectionModel().setSelection(mySelectionAnchor, offset);
        }
        else if (mySelectionAnchor == offset) {
            // the caret selects a region which cannot be expanded when it arrives at one, which is not what a click asks for
            myEditor.getSelectionModel().removeSelection();
        }

        restartCaretBlink();
    }

    private Point documentPoint(QMouseEvent event) {
        return documentPoint(event.pos());
    }

    Point documentPoint(QPoint point) {
        return new Point(point.x() + horizontalScrollBar().value(), point.y() + verticalScrollBar().value());
    }

    /**
     * Applies a pointer event at {@code offset} after the keys typed before it, which may still wait - moving the caret first
     * would put them where the pointer went. The offset is the one of the text on the screen, so it is kept on that character
     * while the waiting keys change the text before it.
     */
    private void runAtOffsetAfterPendingInput(int offset, IntConsumer action) {
        if (!DesktopQtEditorKeyHandler.isInputPending()) {
            action.accept(offset);
            return;
        }

        RangeMarker marker = myEditor.getDocument().createRangeMarker(offset, offset);
        DesktopQtEditorKeyHandler.runAfterPendingStrokes(UIAccess.current(), () -> {
            try {
                if (!myEditor.isDisposed()) {
                    action.accept(marker.isValid() ? marker.getStartOffset() : Math.min(offset, myEditor.getDocument().getTextLength()));
                }
            }
            finally {
                marker.dispose();
            }
        });
    }

    private int offsetAt(QMouseEvent event) {
        return myEditor.xyToOffset(documentPoint(event));
    }

    @Override
    protected boolean focusNextPrevChild(boolean next) {
        return false;
    }

    @Override
    protected void keyPressEvent(QKeyEvent event) {
        if (ourKeyPressDepth > 0) {
            QCoreApplication.postEvent(this, event.clone());
            event.accept();
            return;
        }

        ourKeyPressDepth++;
        try {
            if (myKeyHandler.handle(event)) {
                event.accept();
                restartCaretBlink();
                return;
            }

            KeyCode keyCode = DesktopQtInputDetails.keyCode(event, DesktopQtInputDetails.modifiers(event.modifiers()));
            if (keyCode != null) {
                myEditor.fireKeyNotConsumed(keyCode);
            }

            super.keyPressEvent(event);
        }
        finally {
            ourKeyPressDepth--;
        }
    }

    @Override
    protected void focusInEvent(QFocusEvent event) {
        super.focusInEvent(event);

        if (event.reason() != Qt.FocusReason.PopupFocusReason) {
            myEditor.fireFocusChanged(true);
        }
    }

    @Override
    protected void focusOutEvent(QFocusEvent event) {
        super.focusOutEvent(event);

        if (event.reason() != Qt.FocusReason.PopupFocusReason) {
            myEditor.fireFocusChanged(false);
        }
    }

    @Override
    protected void keyReleaseEvent(QKeyEvent event) {
        int key = event.key();
        if (key == Qt.Key.Key_Control.value() || key == Qt.Key.Key_Meta.value()) {
            QPoint point = viewport().mapFromGlobal(QCursor.pos());
            DesktopQtEditorCoordinateMapper.InlayHit hit = viewport().rect().contains(point) ? myEditor.inlayAt(documentPoint(point)) : null;
            myEditor.getInlays().updateCursor(
                hit == null ? null : hit.inlay(),
                hit == null ? 0 : hit.xInInlay(),
                isNavigationModifier(event.modifiers())
            );
        }

        super.keyReleaseEvent(event);
    }

    @Override
    protected void paintEvent(QPaintEvent event) {
        QPainter painter = new QPainter(viewport());
        try {
            myPainter.paint(
                painter,
                event.rect(),
                horizontalScrollBar().value(),
                verticalScrollBar().value(),
                myCaretBlinkOn && myEditor.isCaretVisible()
            );
        }
        finally {
            painter.end();
        }
    }
}
