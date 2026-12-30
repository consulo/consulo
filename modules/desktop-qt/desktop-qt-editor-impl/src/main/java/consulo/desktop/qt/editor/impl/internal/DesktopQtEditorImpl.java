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

import consulo.codeEditor.markup.RangeHighlighter;
import consulo.codeEditor.markup.LineMarkerPresentationProvider;
import consulo.codeEditor.markup.EditorGutterArea;
import consulo.codeEditor.ComponentInlayRenderer;
import consulo.codeEditor.impl.internal.inspection.InspectionWidgetActions;
import consulo.language.editor.highlight.EmptyEditorHighlighter;
import consulo.application.Application;
import consulo.codeEditor.*;
import consulo.codeEditor.event.*;
import consulo.codeEditor.impl.*;
import consulo.codeEditor.impl.internal.floating.EditorFloatingToolbarInstaller;
import consulo.codeEditor.impl.internal.floating.EditorSelectionHoverTracker;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.EditorSelectionGestureListener;
import consulo.codeEditor.internal.EditorSelectionGestureSupport;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.desktop.qt.editor.impl.internal.floating.DesktopQtEditorFloatingToolbar;
import consulo.desktop.qt.ui.impl.action.DesktopQtActionContextMenu;
import consulo.desktop.qt.ui.impl.base.DesktopQtAwtBridgeComponent;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.document.util.TextRange;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.event.CodeStyleSettingsChangeEvent;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.event.details.KeyCode;
import consulo.util.collection.Lists;
import consulo.desktop.qt.ui.impl.QtComponentDelegate;
import io.qt.core.QPoint;
import io.qt.core.Qt;
import io.qt.gui.QCursor;
import consulo.ui.cursor.Cursor;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.CustomActionsSchema;
import consulo.util.lang.StringUtil;
import org.intellij.lang.annotations.MagicConstant;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2026-08-16
 */
public class DesktopQtEditorImpl extends CodeEditorBase implements RealEditor, CaretPixelLocationProvider, EditorSelectionGestureSupport {
    private static final Logger LOG = Logger.getInstance(DesktopQtEditorImpl.class);

    private final java.util.Map<Object, Cursor> myCustomCursors = new java.util.LinkedHashMap<>();
    private final DesktopQtLineFrameResize myLineFrameResize = new DesktopQtLineFrameResize(this);
    private final DesktopQtEditorComponent myComponent;

    private final List<Consumer<KeyCode>> myKeyNotConsumedListeners = Lists.newLockFreeCopyOnWriteList();
    private final List<EditorSelectionGestureListener> mySelectionGestureListeners = Lists.newLockFreeCopyOnWriteList();

    private @Nullable EditorHeaderSlot myHeaderSlot;

    private @Nullable DockLayout myRootLayout;

    private @Nullable DesktopQtEditorFloatingToolbar myEditorFloatingToolbar;
    private @Nullable DesktopQtEditorInspectionToolbar myInspectionToolbar;

    private boolean myContextMenuInstalled;

    private final DesktopQtEditorGutterComponentImpl myGutterComponent;

    private final DesktopQtEditorFontMetrics myFontMetrics = new DesktopQtEditorFontMetrics(this);

    private final DesktopQtEditorVisualLines myVisualLines = new DesktopQtEditorVisualLines(this);

    private final DesktopQtEditorInlays myInlays = new DesktopQtEditorInlays(this);

    private final DesktopQtEditorCoordinateMapper myCoordinateMapper = new DesktopQtEditorCoordinateMapper(this, myVisualLines);

    private boolean myCaretVisible = true;

    private int myVerticalScrollbarOrientation = VERTICAL_SCROLLBAR_RIGHT;


    /**
     * Negative means "remeasure". Measuring the whole document is linear in its length, so it must not happen once
     * per repaint - the layout cache that would make it incremental is the next piece of the view layer.
     */
    private int myDocumentWidth = -1;

    private final DesktopQtEditorRowLayout myRowLayout = new DesktopQtEditorRowLayout(this);

    private final DesktopQtComponentInlays myComponentInlays = new DesktopQtComponentInlays(this);

    private final DesktopQtContentFolds myContentFolds = new DesktopQtContentFolds(this);

    private final AtomicBoolean mySideAreasUpdateScheduled = new AtomicBoolean();

    public DesktopQtEditorImpl(Document document, boolean viewer, @Nullable Project project, EditorKind kind) {
        super(document, viewer, project, kind);

        myComponent = new DesktopQtEditorComponent(this);
        myComponent.putUserData(UiDataProvider.KEY, this::uiDataSnapshot);
        myComponent.whenBound(widget -> {
            recreateEditorFloatingToolbar();
            recreateInspectionToolbar();
        });
        myComponent.whenBound(widget -> {
            myComponentInlays.bound();
            myContentFolds.scheduleLayout();
        });

        // a component inlay sits at an offset, which an edit or a fold moves to another row
        document.addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                myRowLayout.invalidate();
                myComponentInlays.scheduleLayout();
            }
        }, getDisposable());
        getFoldingModel().addListener(new FoldingListener() {
            @Override
            public void onFoldProcessingEnd() {
                myRowLayout.invalidate();
                myComponentInlays.scheduleLayout();
                myContentFolds.scheduleLayout();
            }
        }, getDisposable());
        if (project != null) {
            CodeStyleSettingsManager.getInstance(project)
                .addListener(event -> project.getUIAccess().giveIfNeed(() -> codeStyleSettingsChanged(project, event)), getDisposable());
        }
        Disposer.register(getDisposable(), myComponentInlays::dispose);
        Disposer.register(getDisposable(), myContentFolds::dispose);
        getScrollingModel().addVisibleAreaListener(event -> {
            java.awt.Rectangle oldRectangle = event.getOldRectangle();
            if (oldRectangle != null) {
                myLineFrameResize.scrolled(event.getNewRectangle().y - oldRectangle.y);
            }
        }, getDisposable());
        myGutterComponent = new DesktopQtEditorGutterComponentImpl(this);

        setHighlighter(new EmptyEditorHighlighter(new TextAttributes()));

        // the caret and the selection are painted, so moving either is a visual change the surface has to hear
        // about - but only the rows either of them left or arrived at, never the whole document
        getCaretModel().addCaretListener(new CaretListener() {
            @Override
            public void caretPositionChanged(CaretEvent event) {
                repaintLines(event.getOldPosition().line, event.getNewPosition().line);
            }
        });
        getSelectionModel().addSelectionListener(new SelectionListener() {
            @Override
            public void selectionChanged(SelectionEvent event) {
                repaintRange(event.getOldRange());
                repaintRange(event.getNewRange());
            }
        });
        getInlayModel().addListener(new InlayModel.SimpleAdapter() {
            @Override
            public void onAdded(Inlay<?> inlay) {
                myRowLayout.invalidate();
                myComponentInlays.added(inlay);
                super.onAdded(inlay);
            }

            @Override
            public void onRemoved(Inlay<?> inlay) {
                myRowLayout.invalidate();
                myComponentInlays.removed(inlay);
                myComponentInlays.scheduleLayout();
                super.onRemoved(inlay);
            }

            @Override
            public void onUpdated(Inlay<?> inlay, int changeFlags) {
                myRowLayout.invalidate();
                if (inlay.getRenderer() instanceof ComponentInlayRenderer) {
                    myComponentInlays.scheduleLayout();
                }
                int offset = inlay.getOffset();
                repaint(offset, offset, true);
            }

            @Override
            public void onBatchModeFinish(Editor editor) {
                DesktopQtEditorWidget widget = getSurface();
                if (widget != null) {
                    widget.updateSideAreas();
                    widget.updateScrollRanges();
                    widget.viewport().update();
                }
            }
        }, getDisposable());
    }

    /**
     * The menu of the text itself. Installed from here rather than from the constructor because the group is only
     * known once the file editor has configured the editor, which is how the web frontend does it.
     * <p>
     * The platform would raise this menu itself through {@code invokePopupIfNeeded}, but that builds it with a
     * different expander and a presentation factory which is not the one menus use, so the entries come out unlike
     * every other menu in the frontend. The qt menu is built here instead, off the same expander as the rest.
     */
    @Override
    public void setContextMenuGroupId(@Nullable String groupId) {
        super.setContextMenuGroupId(groupId);

        if (groupId == null || myContextMenuInstalled) {
            return;
        }

        myContextMenuInstalled = true;

        myComponent.whenBound(widget -> {
            DesktopQtEditorWidget surface = getSurface();
            if (surface == null) {
                return;
            }

            // the scroll area, not its viewport: qt hands a context menu event on the viewport to
            // QAbstractScrollArea::viewportEvent, which answers it out of the scroll area's own policy, so a
            // policy set on the viewport is never the one consulted
            DesktopQtActionContextMenu.installOn(
                surface,
                position -> contextMenuGroupAsync(surface, position),
                ActionPlaces.EDITOR_POPUP,
                position -> getDataContext()
            );
        });
    }

    /**
     * Looked up per click rather than kept: a plugin may replace what the id stands for, and the corrected action
     * is what honours a menu the user has customised - the raw action would ignore that.
     */
    private CompletableFuture<@Nullable ActionGroup> contextMenuGroupAsync(DesktopQtEditorWidget surface, QPoint position) {
        CustomFoldRegion region = myContentFolds.regionAt(surface.documentPoint(surface.viewport().mapFrom(surface, position)));
        ActionGroup regionGroup = region == null ? null : region.getRenderer().getContextMenuGroup(region);
        if (regionGroup != null) {
            return CompletableFuture.completedFuture(regionGroup);
        }

        String groupId = getContextMenuGroupId();
        if (groupId == null) {
            return CompletableFuture.completedFuture(null);
        }

        return CustomActionsSchema.getCorrectedGroupAsync(groupId);
    }

    @RequiredUIAccess
    private void recreateInspectionToolbar() {
        if (isReleased) {
            return;
        }

        DesktopQtEditorInspectionToolbar oldToolbar = myInspectionToolbar;
        if (oldToolbar != null) {
            myInspectionToolbar = null;
            Disposer.dispose(oldToolbar);
        }

        DesktopQtEditorWidget surface = getSurface();
        if (surface == null || !InspectionWidgetActions.isShownIn(this)) {
            return;
        }

        List<AnAction> actions = InspectionWidgetActions.create(this, getDisposable());
        if (actions.isEmpty()) {
            return;
        }

        DesktopQtEditorInspectionToolbar inspectionToolbar = new DesktopQtEditorInspectionToolbar(this, surface.viewport(), actions);
        Disposer.register(getDisposable(), inspectionToolbar);
        myInspectionToolbar = inspectionToolbar;
    }

    @RequiredUIAccess
    private void recreateEditorFloatingToolbar() {
        if (isReleased) {
            return;
        }

        DesktopQtEditorFloatingToolbar oldToolbar = myEditorFloatingToolbar;
        if (oldToolbar != null) {
            myEditorFloatingToolbar = null;
            Disposer.dispose(oldToolbar);
        }

        Project project = getProject();
        if (project == null || !EditorFloatingToolbarInstaller.mayShowToolbar(this)) {
            return;
        }

        DesktopQtEditorWidget surface = getSurface();
        if (surface == null) {
            return;
        }

        DesktopQtEditorFloatingToolbar editorFloatingToolbar = new DesktopQtEditorFloatingToolbar(this, project, surface.viewport());
        Disposer.register(getDisposable(), editorFloatingToolbar);
        myEditorFloatingToolbar = editorFloatingToolbar;
    }

    private void repaintRange(@Nullable TextRange range) {
        if (range == null) {
            return;
        }

        Document document = getDocument();
        int length = document.getTextLength();

        repaintLines(
            document.getLineNumber(Math.max(0, Math.min(range.getStartOffset(), length))),
            document.getLineNumber(Math.max(0, Math.min(range.getEndOffset(), length)))
        );
    }

    /**
     * Redraws the given rows and shows the caret again, which is what every move of the caret or the selection
     * amounts to on screen.
     */
    private void repaintLines(int startLine, int endLine) {
        DesktopQtEditorWidget widget = getSurface();
        if (widget != null) {
            widget.restartCaretBlink();

            // callers speak in lines of the file, the surface draws rows - folding makes the two disagree
            widget.repaintLines(myVisualLines.logicalToVisualLine(startLine), myVisualLines.logicalToVisualLine(endLine));
        }
    }

    /**
     * Where the caret is inside the surface, which is what the completion lookup and everything else anchored to
     * the caret opens against. Without it the platform has nowhere to put them and falls back to the top left of
     * the editor.
     * <p>
     * The coordinates are relative to the surface widget, so the gutter has to be added and the scroll offset
     * taken off - {@link #visualPositionToXY} answers in document space, which is a different thing.
     */
    @Override
    public @Nullable CaretPixelLocation getCaretPixelLocation() {
        return getPixelLocation(getCaretModel().getVisualPosition());
    }

    @Override
    public @Nullable CaretPixelLocation getOffsetPixelLocation(int offset) {
        return getPixelLocation(offsetToVisualPosition(offset));
    }

    private @Nullable CaretPixelLocation getPixelLocation(VisualPosition position) {
        DesktopQtEditorWidget widget = getSurface();
        if (widget == null) {
            return null;
        }

        Point point = visualPositionToXY(position);

        int gutterWidth = widget.getGutter().width();
        int x = gutterWidth + point.x - widget.horizontalScrollBar().value();
        int y = point.y - widget.verticalScrollBar().value();

        return new CaretPixelLocation(x, y, getLineHeight(), gutterWidth);
    }

    /**
     * The surface, or null when there is nothing to draw on.
     * <p>
     * A qt object outlives the native one it stands for - a widget torn down by qt itself, as a closed tab is, is
     * still a live java reference whose every call throws {@link io.qt.QNoNativeResourcesException}. The editor is
     * asked for its geometry after that happens (the history manager reads the scroll position of a tab being
     * closed), so nothing may reach the widget without going through here.
     */
    public DesktopQtEditorRowLayout getRowLayout() {
        return myRowLayout;
    }

    public DesktopQtLineFrameResize getLineFrameResize() {
        return myLineFrameResize;
    }

    @Override
    protected int getInlayContentWidth(InlayContent content) {
        return (int) Math.ceil(myInlays.widthOf(content));
    }

    public DesktopQtContentFolds getContentFolds() {
        return myContentFolds;
    }

    public DesktopQtComponentInlays getComponentInlays() {
        return myComponentInlays;
    }

    public @Nullable DesktopQtEditorWidget getSurface() {
        DesktopQtEditorWidget widget = myComponent.getSurface();
        return widget != null && !widget.isDisposed() ? widget : null;
    }

    public @Nullable DesktopQtEditorErrorStripeWidget getErrorStripe() {
        DesktopQtEditorErrorStripeWidget stripe = myComponent.getErrorStripe();
        return stripe != null && !stripe.isDisposed() ? stripe : null;
    }

    /**
     * The listeners the platform registered for clicks on the editor. The base keeps them protected, and the
     * widgets which actually receive the clicks live outside it, so they reach them through here.
     */
    public List<EditorMouseListener> getEditorMouseListeners() {
        return myMouseListeners;
    }

    /**
     * Hands a press to everything the platform hung off the editor. The context menu is not raised from here -
     * it is a qt menu installed on the surface, so that it is expanded the same way every other menu is.
     */
    public void fireMousePressed(EditorMouseEvent event) {
        for (EditorMouseListener listener : myMouseListeners) {
            listener.mousePressed(event);
        }
    }

    public void fireMouseReleased(EditorMouseEvent event) {
        for (EditorMouseListener listener : myMouseListeners) {
            listener.mouseReleased(event);
        }
    }

    /**
     * A press and a release on the same spot. Qt has no event of its own for it, and the platform hangs real
     * behaviour off it - toggling a breakpoint is a click on the gutter, not a press on it - so it is raised here.
     */
    public void fireMouseClicked(EditorMouseEvent event) {
        for (EditorMouseListener listener : myMouseListeners) {
            listener.mouseClicked(event);
        }
    }

    public void fireMouseExited(EditorMouseEvent event) {
        for (EditorMouseListener listener : myMouseListeners) {
            listener.mouseExited(event);
        }
    }

    public void fireMouseMoved(EditorMouseEvent event) {
        for (EditorMouseMotionListener listener : myMouseMotionListeners) {
            listener.mouseMoved(event);
        }
    }

    @Override
    public void addSelectionGestureListener(EditorSelectionGestureListener listener, Disposable parentDisposable) {
        mySelectionGestureListeners.add(listener);
        Disposer.register(parentDisposable, () -> mySelectionGestureListeners.remove(listener));
        EditorSelectionHoverTracker.install(this, listener, parentDisposable);
    }

    @RequiredUIAccess
    public void fireSelectionMouseReleased(int clickCount) {
        for (EditorSelectionGestureListener listener : mySelectionGestureListeners) {
            listener.mouseReleased(clickCount);
        }
    }

    public void addKeyNotConsumedListener(Disposable parentDisposable, Consumer<KeyCode> listener) {
        Disposer.register(parentDisposable, () -> myKeyNotConsumedListeners.remove(listener));
        myKeyNotConsumedListeners.add(listener);
    }

    @RequiredUIAccess
    public void fireKeyNotConsumed(KeyCode keyCode) {
        for (Consumer<KeyCode> listener : myKeyNotConsumedListeners) {
            try {
                listener.accept(keyCode);
            }
            catch (Throwable e) {
                LOG.error("Key not consumed listener failed for " + keyCode.name(), e);
            }
        }
    }

    public DesktopQtEditorInlays getInlays() {
        return myInlays;
    }

    public DesktopQtEditorCoordinateMapper.@Nullable InlayHit inlayAt(Point p) {
        return myCoordinateMapper.inlayAt(p);
    }

    public DesktopQtEditorVisualLines getVisualLines() {
        return myVisualLines;
    }

    public DesktopQtEditorFontMetrics getFontMetrics() {
        return myFontMetrics;
    }

    public int getDocumentWidth() {
        if (myDocumentWidth < 0) {
            myDocumentWidth = getMaxWidthInRange(0, getDocument().getTextLength());
        }
        return myDocumentWidth;
    }

    @Override
    public Component getUIComponent() {
        DockLayout rootLayout = myRootLayout;
        if (rootLayout != null) {
            return rootLayout;
        }

        if (myComponent.getParent() != null) {
            return myComponent;
        }

        rootLayout = DockLayout.create(Space.NONE);
        rootLayout.center(myComponent);
        myRootLayout = rootLayout;
        return rootLayout;
    }

    /**
     * What stands between the text and the error strip, made anew for each widget of the editor.
     */
    protected @Nullable QWidget createSideBar(QWidget parent, DesktopQtEditorWidget surface) {
        return null;
    }

    @Override
    public Component getContentUIComponent() {
        return myComponent;
    }

    private void uiDataSnapshot(DataSink sink) {
        if (isDisposed() || isRendererMode()) {
            return;
        }

        sink.set(Editor.KEY, this);
        sink.set(Caret.KEY, getCaretModel().getCurrentCaret());
    }

    /**
     * Platform code which has not been migrated off swing - brace highlighting, word selection, parameter info -
     * asks the editor for a {@link JComponent} and throws away every frontend that has none. The bridge is that
     * component, and it still carries the qt widget back, so nothing is lost on the round trip.
     */
    @Override
    public JComponent getComponent() {
        return DesktopQtAwtBridgeComponent.of(myComponent);
    }

    @Override
    public JComponent getContentComponent() {
        return DesktopQtAwtBridgeComponent.of(myComponent);
    }

    @Override
    public boolean isShowing() {
        return true;
    }

    @Override
    protected CodeEditorSelectionModelBase createSelectionModel() {
        return new DesktopQtCodeEditorSelectionModelImpl(this);
    }

    @Override
    protected MarkupModelImpl createMarkupModel() {
        return new DesktopQtMarkupModelImpl(this);
    }

    @Override
    protected CodeEditorFoldingModelBase createFoldingModel() {
        return new DesktopQtCodeEditorFoldingModelImpl(this);
    }

    @Override
    protected CodeEditorCaretModelBase createCaretModel() {
        return new DesktopQtCodeEditorCaretModelImpl(this);
    }

    @Override
    protected CodeEditorScrollingModelBase createScrollingModel() {
        return new DesktopQtCodeEditorScrollingModelImpl(this);
    }

    @Override
    protected CodeEditorInlayModelBase createInlayModel() {
        return new DesktopQtCodeEditorInlayModelImpl(this);
    }

    @Override
    protected CodeEditorSoftWrapModelBase createSoftWrapModel() {
        return new DesktopQtCodeEditorSoftWrapModelImpl(this, Application.get().getInstance(FontPreferencesManager.class));
    }

    @Override
    protected DataContext getComponentContext() {
        return DataManager.getInstance().getDataContext(getContentUIComponent());
    }

    @Override
    protected void stopDumb() {
    }

    @Override
    @RequiredUIAccess
    protected void changedUpdate(DocumentEvent e) {
        super.changedUpdate(e);

        DesktopQtEditorWidget widget = getSurface();
        if (widget == null || getDocument().isInBulkUpdate()) {
            return;
        }

        if (StringUtil.countNewLines(e.getOldFragment()) != StringUtil.countNewLines(e.getNewFragment())) {
            int startLine = myVisualLines.offsetToVisualLine(e.getOffset());
            widget.repaintLines(startLine, Math.max(startLine, myVisualLines.getVisualLineCount() - 1));

            // the highlighter asks for it too when it repaints what it has highlighted again, but not every text has one
            widenDocumentWidth(e.getOffset(), e.getOffset() + e.getNewLength());
            widget.updateScrollRanges();
        }
    }

    @Override
    public void release() {
    }

    @Override
    public int offsetToVisualLine(int offset, boolean beforeSoftWrap) {
        return myCoordinateMapper.offsetToVisualLine(offset);
    }

    @Override
    public int visualLineStartOffset(int visualLine) {
        return myCoordinateMapper.visualLineStartOffset(visualLine);
    }

    @Override
    public void startDumb() {
    }

    @Override
    public EditorGutterComponentEx getGutterComponentEx() {
        return myGutterComponent;
    }

    @Override
    public void setVerticalScrollbarOrientation(@MagicConstant(intValues = {VERTICAL_SCROLLBAR_LEFT, VERTICAL_SCROLLBAR_RIGHT}) int type) {
        if (myVerticalScrollbarOrientation == type) {
            return;
        }
        myVerticalScrollbarOrientation = type;
        myComponent.updateMirrored();
    }

    private boolean myFitContentHeight;

    @Override
    public int getVerticalScrollbarOrientation() {
        return myVerticalScrollbarOrientation;
    }

    public boolean isMirrored() {
        return myVerticalScrollbarOrientation != VERTICAL_SCROLLBAR_RIGHT;
    }

    @Override
    public void setVerticalScrollbarVisible(boolean b) {
    }

    @Override
    public void setFitContentHeight(boolean fit) {
        myFitContentHeight = fit;
        DesktopQtEditorWidget surface = getSurface();
        if (surface != null) {
            surface.applyFitContentHeight();
        }
    }

    public boolean isFitContentHeight() {
        return myFitContentHeight;
    }

    @Override
    public void setHorizontalScrollbarVisible(boolean b) {
    }

    @Override
    protected void repaintInlay(Inlay<?> inlay) {
        // the size is the same, else the editor is told about an update of the inlay
        int offset = inlay.getOffset();
        repaint(offset, offset, false);
    }

    /**
     * The hook the platform uses to say what changed, and the reason highlighting has to be cheap: the daemon
     * calls it once per highlighter it adds or removes. Redrawing the whole surface here - and worse, throwing
     * the measured width away, which costs a pass over every line of the document - is what made selecting and
     * highlighting crawl. Only the lines named are repainted, the way the awt {@code doRepaint} does it.
     */
    @Override
    public void repaint(int startOffset, int endOffset, boolean invalidateTextLayout) {
        Document document = getDocument();
        if (document.isInBulkUpdate()) {
            return;
        }

        DesktopQtEditorWidget widget = getSurface();
        if (widget == null) {
            return;
        }

        int end = Math.max(0, Math.min(endOffset, document.getTextLength()));
        int start = Math.max(0, Math.min(startOffset, end));

        // only a change to the text itself can change how wide the document is or how many digits the gutter
        // needs; markup laid over unchanged text cannot
        if (invalidateTextLayout) {
            widenDocumentWidth(start, end);

            widget.updateSideAreas();
            widget.updateScrollRanges();
        }

        repaintOffsets(widget, start, end);
    }

    /**
     * Repaints the rows a range of the document is shown on. The surface counts in rows, so the offsets are taken
     * into visual space here - passing the lines of the file straight through paints the wrong band as soon as
     * anything above them is folded.
     */
    private void repaintOffsets(DesktopQtEditorWidget widget, int startOffset, int endOffset) {
        widget.repaintLines(myVisualLines.offsetToVisualLine(startOffset), myVisualLines.offsetToVisualLine(endOffset));
    }

    /**
     * Markup laid over the text changes nothing about the text itself, so nothing else will repaint for it - a
     * breakpoint is added and removed without the document ever changing, and the row it marks would keep
     * whatever it was last painted with.
     */
    @Override
    protected void onHighlighterChanged(
        RangeHighlighterEx highlighter,
        boolean canImpactGutterSize,
        boolean fontStyleChanged,
        boolean foregroundColorChanged
    ) {
        if (!UIAccess.isUIThread()) {
            UIAccess uiAccess = getContentUIComponent().getUIAccess();
            if (uiAccess != null) {
                uiAccess.give(() -> {
                    if (!isDisposed()) {
                        onHighlighterChanged(highlighter, canImpactGutterSize, fontStyleChanged, foregroundColorChanged);
                    }
                });
            }
            return;
        }

        Document document = getDocument();
        if (document.isInBulkUpdate()) {
            return;
        }

        DesktopQtEditorWidget widget = getSurface();
        if (widget == null) {
            return;
        }

        myGutterComponent.dropRenderersCache();

        if (canImpactGutterSize) {
            updateSideAreasLater();
        }

        int end = Math.max(0, Math.min(highlighter.getAffectedAreaEndOffset(), document.getTextLength()));
        int start = Math.max(0, Math.min(highlighter.getAffectedAreaStartOffset(), end));

        repaintOffsets(widget, start, end);
    }

    @Override
    protected boolean canImpactGutterSize(RangeHighlighter highlighter) {
        LineMarkerPresentationProvider provider = highlighter.getLineMarkerPresentationProvider();
        return provider != null
            && (provider.getUsedAreas().contains(EditorGutterArea.LEFT_FREE_PAINTERS)
            || provider.getUsedAreas().contains(EditorGutterArea.RIGHT_FREE_PAINTERS));
    }

    /**
     * The width asks every highlighter of the document, and they are added one by one - so once for all of them.
     */
    private void updateSideAreasLater() {
        UIAccess uiAccess = getContentUIComponent().getUIAccess();
        if (uiAccess == null || !mySideAreasUpdateScheduled.compareAndSet(false, true)) {
            return;
        }
        uiAccess.give(() -> {
            mySideAreasUpdateScheduled.set(false);
            DesktopQtEditorWidget widget = isDisposed() ? null : getSurface();
            if (widget != null) {
                widget.updateSideAreas();
            }
        });
    }

    /**
     * Grows the measured width by what the changed lines now need, instead of measuring the document again.
     * <p>
     * It never shrinks, so deleting the longest line leaves the horizontal scroll bar longer than it has to be
     * until something resets the measurement. That is the trade for not walking the whole document on every
     * keystroke; the layout cache which would make it exact is the next piece of the view layer.
     */
    private void widenDocumentWidth(int startOffset, int endOffset) {
        if (myDocumentWidth >= 0) {
            myDocumentWidth = Math.max(myDocumentWidth, getMaxWidthInRange(startOffset, endOffset));
        }
    }

    @Override
    public void reinitSettings() {
        updateGlobalScheme();

        mySettings.reinitSettings();
        myCaretModel.reinitSettings();
        mySelectionModel.reinitSettings();

        EditorHighlighter highlighter = myHighlighter;
        if (highlighter != null) {
            highlighter.setColorScheme(myScheme);
        }

        updateFontView();

        // a caret keeps the columns and the x it was given, and with another tab size or font they stand for another place
        myCaretModel.updateVisualPosition();
        myCaretModel.doWithCaretMerging(() -> myCaretModel.getAllCarets().forEach(caret -> caret.moveToOffset(caret.getOffset())));
    }

    /**
     * The indent a file really has is found out in background, after the file is open, and only this tells about it.
     */
    @RequiredUIAccess
    private void codeStyleSettingsChanged(Project project, CodeStyleSettingsChangeEvent event) {
        PsiFile changedFile = event.getPsiFile();
        if (isDisposed() || project.isDisposed()
            || changedFile != null && PsiDocumentManager.getInstance(project).getCachedPsiFile(getDocument()) != changedFile) {
            return;
        }

        int oldTabSize = myFontMetrics.getTabSize();
        mySettings.reinitSettings();
        if (myFontMetrics.getTabSize() != oldTabSize) {
            reinitSettings();
        }
    }

    private void updateFontView() {
        myFontMetrics.reset();
        myContentFolds.scheduleLayout();
        myDocumentWidth = -1;

        DesktopQtEditorWidget widget = getSurface();
        if (widget != null) {
            widget.updateSideAreas();
            widget.updateScrollRanges();
            widget.viewport().update();
        }
    }

    @Override
    protected void onBackgroundColorChanged(ColorValue color) {
        DesktopQtEditorWidget widget = getSurface();
        if (widget != null) {
            widget.updateSideAreas();
            widget.viewport().update();
        }
    }

    @Nullable ColorValue getBackgroundColor(TextAttributes attributes) {
        ColorValue attrColor = attributes.getBackgroundColor();
        return Objects.equals(attrColor, myScheme.getDefaultBackground()) ? getBackgroundColor() : attrColor;
    }

    @Override
    public int getMaxWidthInRange(int startOffset, int endOffset) {
        Document document = getDocument();

        int firstLine = document.getLineNumber(Math.max(0, Math.min(startOffset, document.getTextLength())));
        int lastLine = document.getLineNumber(Math.max(0, Math.min(endOffset, document.getTextLength())));

        double maxWidth = 0;
        for (int line = firstLine; line <= lastLine; line++) {
            CharSequence lineText = document.getCharsSequence().subSequence(document.getLineStartOffset(line), document.getLineEndOffset(line));

            maxWidth = Math.max(maxWidth, myFontMetrics.getRowTextWidth(lineText));
        }

        return (int) Math.ceil(maxWidth);
    }

    public boolean isCaretVisible() {
        return myCaretVisible;
    }

    @Override
    public boolean setCaretVisible(boolean b) {
        boolean old = myCaretVisible;
        myCaretVisible = b;

        DesktopQtEditorWidget widget = getSurface();
        if (widget != null) {
            widget.restartCaretBlink();
            widget.repaintCarets();
        }

        return old;
    }

    @Override
    public boolean setCaretEnabled(boolean enabled) {
        return setCaretVisible(enabled);
    }

    @Override
    @RequiredUIAccess
    public void setFontSize(int fontSize) {
        int oldFontSize = myScheme.getEditorFontSize();
        myScheme.setEditorFontSize(fontSize);
        int newFontSize = myScheme.getEditorFontSize();
        myPropertyChangeSupport.firePropertyChange(PROP_FONT_SIZE, oldFontSize, newFontSize);
        updateFontView();
    }

    @Override
    public boolean isEmbeddedIntoDialogWrapper() {
        return false;
    }

    @Override
    public void setEmbeddedIntoDialogWrapper(boolean b) {
    }

    @Override
    public TextDrawingCallback getTextDrawingCallback() {
        return null;
    }

    @Override
    public int getPrefixTextWidthInPixels() {
        return 0;
    }

    @Override
    public void setCustomCursor(Object requestor, @Nullable Cursor cursor) {
        if (cursor == null) {
            myCustomCursors.remove(requestor);
        }
        else {
            myCustomCursors.put(requestor, cursor);
        }

        DesktopQtEditorWidget widget = getSurface();
        if (widget != null) {
            Cursor customCursor = myCustomCursors.isEmpty() ? null : myCustomCursors.values().iterator().next();
            widget.viewport().setCursor(new QCursor(customCursor == null ? Qt.CursorShape.IBeamCursor : QtComponentDelegate.toCursorShape(customCursor)));
        }
    }

    @Override
    public int getLineHeight() {
        return myFontMetrics.getLineHeight();
    }

    @Override
    public int logicalPositionToOffset(LogicalPosition pos) {
        return myCoordinateMapper.logicalPositionToOffset(pos);
    }

    @Override
    public VisualPosition logicalToVisualPosition(LogicalPosition logicalPos) {
        return myCoordinateMapper.logicalToVisualPosition(logicalPos);
    }

    @Override
    public LogicalPosition visualToLogicalPosition(VisualPosition visiblePos) {
        return myCoordinateMapper.visualToLogicalPosition(visiblePos);
    }

    @Override
    public LogicalPosition offsetToLogicalPosition(int offset) {
        return myCoordinateMapper.offsetToLogicalPosition(offset);
    }

    @Override
    public VisualPosition offsetToVisualPosition(int offset) {
        return myCoordinateMapper.logicalToVisualPosition(offsetToLogicalPosition(offset));
    }

    @Override
    public VisualPosition offsetToVisualPosition(int offset, boolean leanForward, boolean beforeSoftWrap) {
        return offsetToVisualPosition(offset);
    }

    @Override
    public EditorGutter getGutter() {
        return myGutterComponent;
    }

    @Override
    public int getAscent() {
        return myFontMetrics.getAscent();
    }

    public LogicalPosition xyToLogicalPosition(Point p) {
        return myCoordinateMapper.xyToLogicalPosition(p);
    }

    /**
     * The offset nearest to the point, whether or not a caret may stand inside a tab.
     */
    public int xyToOffset(Point p) {
        return myCoordinateMapper.xyToOffset(p);
    }

    public VisualPosition xyToVisualPosition(Point p) {
        return myCoordinateMapper.xyToVisualPosition(p);
    }

    @Override
    public VisualPosition xyToVisualPosition(Point2D p) {
        return myCoordinateMapper.xyToVisualPosition(new Point((int) Math.round(p.getX()), (int) Math.round(p.getY())));
    }

    @Override
    public Point logicalPositionToXY(LogicalPosition pos) {
        return myCoordinateMapper.logicalPositionToXY(pos);
    }

    @Override
    public Point2D visualPositionToPoint2D(VisualPosition pos) {
        return myCoordinateMapper.visualPositionToPoint2D(pos);
    }

    @Override
    public Point visualPositionToXY(VisualPosition visible) {
        return myCoordinateMapper.visualPositionToXY(visible);
    }

    /**
     * The rest of the swing shaped surface of the editor. Nothing here can be honoured by a qt widget, but the
     * defaults throw, and a caller reaching for insets or a header should get a quiet answer rather than take
     * the whole action down with it.
     */
    @Override
    public Insets getInsets() {
        return new Insets(0, 0, 0, 0);
    }

    @Override
    public @Nullable EditorMouseEventArea getMouseEventArea(MouseEvent e) {
        return null;
    }

    @Override
    @RequiredUIAccess
    protected void updateHeaderView(@Nullable Component header) {
        EditorHeaderSlot headerSlot = myHeaderSlot;
        if (headerSlot == null) {
            if (header == null) {
                return;
            }

            getUIComponent();

            DockLayout rootLayout = myRootLayout;
            if (rootLayout == null) {
                return;
            }

            headerSlot = new EditorHeaderSlot();
            rootLayout.top(headerSlot.getComponent());
            myHeaderSlot = headerSlot;
        }

        headerSlot.show(header, getPermanentHeaderComponent());
    }
}
