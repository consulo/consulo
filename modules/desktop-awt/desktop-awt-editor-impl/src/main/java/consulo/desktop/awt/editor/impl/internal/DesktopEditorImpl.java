// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.desktop.awt.editor.impl.internal;

import consulo.desktop.awt.editor.impl.internal.inlay.DesktopEditorContentInlays;
import consulo.desktop.awt.ui.impl.components.LeftHandScrollbarLayout;
import consulo.application.Application;
import consulo.application.impl.internal.IdeaModalityState;
import consulo.application.internal.ApplicationEx;
import consulo.application.progress.ProgressManager;
import consulo.application.ui.UISettings;
import consulo.application.util.Dumpable;
import consulo.application.util.Queryable;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.*;
import consulo.codeEditor.action.EditorActionHandler;
import consulo.codeEditor.action.EditorActionManager;
import consulo.codeEditor.event.*;
import consulo.codeEditor.impl.*;
import consulo.codeEditor.impl.FontInfo;
import consulo.codeEditor.impl.internal.RealEditorWithEditorView;
import consulo.codeEditor.impl.internal.floating.EditorFloatingToolbarInstaller;
import consulo.codeEditor.impl.util.EditorImplUtil;
import consulo.codeEditor.impl.internal.floating.EditorSelectionHoverTracker;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CodeEditorInternalHelper;
import consulo.codeEditor.internal.EditorSelectionGestureListener;
import consulo.codeEditor.internal.EditorSelectionGestureSupport;
import consulo.codeEditor.internal.EditorActionPlan;
import consulo.codeEditor.internal.EditorInternalUtil;
import consulo.codeEditor.internal.stickyLine.StickyLinesModel;
import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.codeEditor.markup.*;
import consulo.codeEditor.util.AWTEditorUtil;
import consulo.codeEditor.util.EditorModificationUtil;
import consulo.codeEditor.util.EditorUtil;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.EditorFontType;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.desktop.awt.editor.impl.internal.floating.EditorFloatingToolbar;
import consulo.desktop.awt.editor.impl.internal.inlay.ComponentInlaysContainer;
import consulo.desktop.awt.editor.impl.internal.stickyLine.StickyLineShadowPainter;
import consulo.desktop.awt.editor.impl.internal.stickyLine.StickyLinesManager;
import consulo.desktop.awt.editor.impl.internal.stickyLine.StickyLinesPanel;
import consulo.desktop.awt.editor.impl.internal.stickyLine.VisualStickyLines;
import consulo.desktop.awt.editor.impl.internal.view.CharacterGrid;
import consulo.desktop.awt.editor.impl.internal.view.CharacterGridImpl;
import consulo.desktop.awt.editor.impl.internal.view.EditorViewImpl;
import consulo.desktop.awt.ui.impl.ExperimentalUI;
import consulo.desktop.awt.ui.impl.event.DesktopAWTInputDetails;
import consulo.desktop.awt.ui.impl.facade.AWTComponentProviderUtil;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.*;
import consulo.document.event.DocumentEvent;
import consulo.document.util.DocumentUtil;
import consulo.document.util.ProperTextRange;
import consulo.document.util.Segment;
import consulo.document.util.TextRange;
import consulo.execution.debug.internal.breakpoint.BreakpointEditorUtil;
import consulo.execution.debug.setting.XDebuggerSettingsManager;
import consulo.fileEditor.EditorNotifications;
import consulo.fileEditor.FileEditorsSplitters;
import consulo.fileEditor.history.IdeDocumentHistory;
import consulo.fileEditor.util.FileEditorUtil;
import consulo.codeEditor.impl.internal.DesktopAWTEditor;
import consulo.ide.impl.idea.openapi.editor.actionSystem.EditorTextInsertHandler;
import consulo.ide.impl.idea.openapi.editor.actionSystem.LatencyListener;
import consulo.ide.impl.idea.openapi.keymap.KeymapUtil;
import consulo.ide.impl.idea.util.EditorPopupHandler;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.event.CodeStyleSettingsChangeEvent;
import consulo.language.codeStyle.event.CodeStyleSettingsListener;
import consulo.language.editor.highlight.EmptyEditorHighlighter;
import consulo.language.editor.ui.internal.EditorFragmentComponent;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.project.ui.internal.ProjectIdeFocusManager;
import consulo.project.ui.internal.ToolWindowManagerEx;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.Gray;
import consulo.ui.ex.JBColor;
import consulo.ui.ex.action.*;
import consulo.ui.ex.action.touchBar.TouchBarController;
import consulo.ui.ex.awt.*;
import consulo.ui.ex.awt.dnd.DnDManager;
import consulo.ui.ex.awt.hint.LightweightHint;
import consulo.ui.ex.awt.internal.AbstractPainter;
import consulo.ui.ex.awt.internal.IdeEventQueueProxy;
import consulo.ui.ex.awt.paint.PaintUtil;
import consulo.ui.ex.awt.paint.PaintUtil.RoundingMode;
import consulo.ui.ex.awt.update.UiNotifyConnector;
import consulo.ui.ex.awt.util.*;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.impl.internal.action.ActionImplUtil;
import consulo.ui.ex.internal.ActionManagerEx;
import consulo.ui.ex.internal.TouchBarControllerInternal;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.KeymapManager;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import consulo.ui.ex.update.Activatable;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.ActionCallback;
import consulo.util.dataholder.Key;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import kava.beans.PropertyChangeListener;
import org.intellij.lang.annotations.MagicConstant;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.Border;
import javax.swing.plaf.ScrollPaneUI;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.event.*;
import java.awt.font.TextHitInfo;
import java.awt.geom.Point2D;
import java.awt.im.InputMethodRequests;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.text.CharacterIterator;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class DesktopEditorImpl extends CodeEditorBase
    implements RealEditorWithEditorView, DesktopAWTEditor, HighlighterClient, Queryable, Dumpable, CodeStyleSettingsListener,
    CaretPixelLocationProvider, EditorSelectionGestureSupport {
    public static final int TEXT_ALIGNMENT_LEFT = 0;
    public static final int TEXT_ALIGNMENT_RIGHT = 1;

    private static final Logger LOG = Logger.getInstance(DesktopEditorImpl.class);
    private static final Key DND_COMMAND_KEY = Key.create("DndCommand");

    private static final boolean HONOR_CAMEL_HUMPS_ON_TRIPLE_CLICK =
        Boolean.parseBoolean(System.getProperty("idea.honor.camel.humps.on.triple.click"));
    private static final Key<BufferedImage> BUFFER = Key.create("buffer");
    static final Key<Boolean> CONTAINS_BIDI_TEXT = Key.create("contains.bidi.text");  // TODO BidiContentNotificationProvider

    private final DesktopEditorUIComponent myUIComponent;
    private final JPanel myPanel;

    private @Nullable DesktopEditorLayeredPanel myLayeredPanel;

    private @Nullable EditorFloatingToolbar myEditorFloatingToolbar;

    private final JScrollPane myScrollPane;

    private final DesktopEditorContentUIComponent myContentUIComponent;
    private final DesktopEditorContentInlays myContentInlays;
    private final EditorComponentImpl myEditorComponent;

    private final EditorGutterComponentImpl myGutterComponent;
    private final @Nullable StickyLinesManager myStickyLinesManager;
    private final FocusModeModelImpl myFocusModeModel;
    private volatile long myLastTypedActionTimestamp = -1;
    private String myLastTypedAction;
    private final LatencyListener myLatencyPublisher;

    private static final Cursor EMPTY_CURSOR;
    private final Map<Object, consulo.ui.cursor.Cursor> myCustomCursors = new LinkedHashMap<>();
    private Cursor myDefaultCursor;
    boolean myCursorSetExternally;

    static {
        Cursor emptyCursor = null;
        if (!GraphicsEnvironment.isHeadless()) {
            try {
                emptyCursor = Toolkit.getDefaultToolkit().createCustomCursor(
                    ImageUtil.createImage(1, 1, BufferedImage.TYPE_INT_ARGB),
                    new Point(),
                    "Empty cursor"
                );
            }
            catch (Exception e) {
                LOG.warn("Couldn't create an empty cursor", e);
            }
        }
        EMPTY_CURSOR = emptyCursor;
    }

    private final JScrollBar myVerticalScrollBar;

    protected final CaretCursor myCaretCursor;
    private final ScrollingTimer myScrollingTimer = new ScrollingTimer();

    @SuppressWarnings("RedundantStringConstructorCall")
    private final Object MOUSE_DRAGGED_GROUP = new String("MouseDraggedGroup");

    private @Nullable MouseEvent myMousePressedEvent;
    private @Nullable MouseEvent myMouseMovedEvent;

    private final MouseListener myMouseListener = new MyMouseAdapter();
    private final MouseMotionListener myMouseMotionListener = new MyMouseMotionListener();

    private final LineFrameResizeGesture myLineFrameResize = new LineFrameResizeGesture(this);
    private final OutlineTooltipManager myLineFrameTooltip = new OutlineTooltipManager(this);

    /**
     * Holds information about area where mouse was pressed.
     */
    private @Nullable EditorMouseEventArea myMousePressArea;
    private int mySavedSelectionStart = -1;
    private int mySavedSelectionEnd = -1;

    private static final EditorCaretRepaintService ourCaretBlinkingCommand = new EditorCaretRepaintService();

    final Map<Caret, Pair<Point2D, LogicalPosition>> lastPosMap = new ConcurrentHashMap<>();
    @Nullable ScheduledFuture<?> caretAnimationHandle = null;

    @MouseSelectionState
    private int myMouseSelectionState;
    private @Nullable FoldRegion myMouseSelectedRegion;

    private int myHorizontalTextAlignment = TEXT_ALIGNMENT_LEFT;

    @MagicConstant(intValues = {MOUSE_SELECTION_STATE_NONE, MOUSE_SELECTION_STATE_LINE_SELECTED, MOUSE_SELECTION_STATE_WORD_SELECTED})
    private @interface MouseSelectionState {
    }

    private static final int MOUSE_SELECTION_STATE_NONE = 0;
    private static final int MOUSE_SELECTION_STATE_WORD_SELECTED = 1;
    private static final int MOUSE_SELECTION_STATE_LINE_SELECTED = 2;

    private final TextDrawingCallback myTextDrawingCallback = new MyTextDrawingCallback();

    @MagicConstant(intValues = {VERTICAL_SCROLLBAR_LEFT, VERTICAL_SCROLLBAR_RIGHT})
    private int myScrollBarOrientation;
    private boolean myKeepSelectionOnMousePress;

    private boolean myUpdateCursor;

    private long myMouseSelectionChangeTimestamp;
    private int mySavedCaretOffsetForDNDUndoHack;

    private MyInputMethodHandler myInputMethodRequestsHandler;
    private InputMethodRequests myInputMethodRequestsSwingWrapper;
    private @Nullable Dimension myPreferredSize;

    private final Alarm myMouseSelectionStateAlarm = new Alarm(Alarm.ThreadToUse.SWING_THREAD);
    private Runnable myMouseSelectionStateResetRunnable;

    private boolean myEmbeddedIntoDialogWrapper;
    private int myDragOnGutterSelectionStartLine = -1;
    private RangeMarker myDraggedRange;
    private boolean myDragStarted;

    private final JPanel myHeaderPanel;

    private @Nullable MouseEvent myInitialMouseEvent;
    private boolean myIgnoreMouseEventsConsecutiveToInitial;

    private EditorDropHandler myDropHandler;

    private boolean myPaintSelection;

    private final EditorSizeAdjustmentStrategy mySizeAdjustmentStrategy = new EditorSizeAdjustmentStrategy();

    private List<CaretState> myCaretStateBeforeLastPress;
    LogicalPosition myLastMousePressedLocation;
    private VisualPosition myTargetMultiSelectionPosition;
    private boolean myMultiSelectionInProgress;
    private boolean myRectangularSelectionInProgress;
    private boolean myLastPressCreatedCaret;
    private boolean myLastPressWasAtBlockInlay;

    // Set when the selection (normal or block one) initiated by mouse drag becomes noticeable (at least one character is selected).
    // Reset on mouse press event.
    private boolean myCurrentDragIsSubstantial;

    private DesktopCaretImpl myPrimaryCaret;

    private @Nullable VisualPosition mySuppressedByBreakpointsLastPressPosition;

    public final boolean myDisableRtl = Registry.is("editor.disable.rtl");
    public final Object myFractionalMetricsHintValue =
        Registry.is("editor.text.fractional.metrics") ? RenderingHints.VALUE_FRACTIONALMETRICS_ON : RenderingHints.VALUE_FRACTIONALMETRICS_OFF;
    public final EditorViewImpl myView;
    private @Nullable CharacterGridImpl myCharacterGrid;

    private boolean myCharKeyPressed;
    private boolean myNeedToSelectPreviousChar;

    private boolean myErrorStripeNeedsRepaint;

    private boolean myUseEditorAntialiasing = true;

    private final ImmediatePainter myImmediatePainter;

    private boolean myBackgroundImageSet;

    private boolean myScrollingToCaret;

    private boolean myIsStickyLinePainting;

    private StatusComponentContainer myStatusComponentContainer = new StatusComponentContainer();

    public DesktopEditorImpl(Document document, boolean viewer, @Nullable Project project, EditorKind kind) {
        super(document, viewer, project, kind);

        ourCaretBlinkingCommand.start();

        myScrollPane = new MyScrollPane(); // create UI after scheme initialization

        getScrollingModel().registerListeners();

        myImmediatePainter = new ImmediatePainter(this);

        myCaretModel.addCaretListener(new CaretListener() {
            private @Nullable LightweightHint myCurrentHint;
            private @Nullable IndentGuideDescriptor myCurrentCaretGuide;

            @Override
            public void caretPositionChanged(CaretEvent e) {
                if (myStickySelection) {
                    int selectionStart = Math.min(myStickySelectionStart, getDocument().getTextLength());
                    mySelectionModel.setSelection(selectionStart, myCaretModel.getVisualPosition(), myCaretModel.getOffset());
                }

                IndentGuideDescriptor newGuide = myIndentsModel.getCaretIndentGuide();
                if (!Comparing.equal(myCurrentCaretGuide, newGuide)) {
                    repaintGuide(newGuide);
                    repaintGuide(myCurrentCaretGuide);
                    myCurrentCaretGuide = newGuide;

                    if (myCurrentHint != null) {
                        myCurrentHint.hide();
                        myCurrentHint = null;
                    }

                    if (newGuide != null) {
                        Rectangle visibleArea = getScrollingModel().getVisibleArea();
                        int endLine = newGuide.startLine;
                        if (logicalLineToY(endLine) < visibleArea.y) {
                            int startLine = Math.max(
                                newGuide.codeConstructStartLine,
                                endLine - EditorFragmentComponent.getAvailableVisualLinesAboveEditor(DesktopEditorImpl.this) + 1
                            );
                            TextRange textRange =
                                new TextRange(myDocument.getLineStartOffset(startLine), myDocument.getLineEndOffset(endLine));
                            myCurrentHint =
                                EditorFragmentComponent.showEditorFragmentHint(DesktopEditorImpl.this, textRange, false, false);
                        }
                    }
                }
            }

            @Override
            public void caretAdded(CaretEvent e) {
                if (myPrimaryCaret != null) {
                    myPrimaryCaret.updateVisualPosition(); // repainting old primary caret's row background
                }
                repaintCaretRegion(e);
                myPrimaryCaret = (DesktopCaretImpl) myCaretModel.getPrimaryCaret();
            }

            @Override
            public void caretRemoved(CaretEvent e) {
                repaintCaretRegion(e);
                myPrimaryCaret = (DesktopCaretImpl) myCaretModel.getPrimaryCaret(); // repainting new primary caret's row background
                myPrimaryCaret.updateVisualPosition();
            }
        });

        myCaretCursor = new CaretCursor();

        myFoldingModel.disableScrollingPositionAdjustment();
        myScrollBarOrientation = VERTICAL_SCROLLBAR_RIGHT;

        mySoftWrapModel.addSoftWrapChangeListener(new SoftWrapChangeListener() {
            @Override
            public void recalculationEnds() {
                if (myCaretModel.isUpToDate()) {
                    myCaretModel.updateVisualPosition();
                }
            }

            @Override
            public void softWrapsChanged() {
                myGutterComponent.clearLineToGutterRenderersCache();
            }
        });

        EditorHighlighter highlighter = new NullEditorHighlighter();
        setHighlighter(highlighter);

        new FoldingPopupManager(this);
        myContentInlays = new DesktopEditorContentInlays(this);

        myContentUIComponent = new DesktopEditorContentUIComponent(this);
        myEditorComponent = myContentUIComponent.toAWTComponent();
        myVerticalScrollBar = myScrollPane.getVerticalScrollBar();
        myUIComponent = new DesktopEditorUIComponent();
        myPanel = myUIComponent.toAWTComponent();

        getMarkupModel().updateUI();

        UIUtil.putClientProperty(
            myPanel,
            UIUtil.NOT_IN_HIERARCHY_COMPONENTS,
            (Iterable<JComponent>) () -> {
                if (TargetAWT.to(getPermanentHeaderComponent()) instanceof JComponent component && component.getParent() == null) {
                    return Collections.singleton(component).iterator();
                }
                return Collections.emptyIterator();
            }
        );

        myHeaderPanel = new MyHeaderPanel();
        myGutterComponent = new EditorGutterComponentImpl(this);

        Pair<StickyLinesManager, StickyLinesPanel> stickyInfo = createStickyLinesPanel();

        myStickyLinesManager = stickyInfo == null ? null : stickyInfo.getFirst();

        initComponent(stickyInfo == null ? null : stickyInfo.getSecond());

        if (kind == EditorKind.DIFF) {
            UIUtil.removeScrollBorder(myPanel);
        }

        myView = new EditorViewImpl(this);
        myView.reinitSettings();

        myInlayModel.addListener(new InlayModel.SimpleAdapter() {
            @Override
            public void onUpdated(Inlay inlay, int changeFlags) {
                onInlayUpdated(inlay, changeFlags);
            }

            @Override
            public void onBatchModeFinish(Editor editor) {
                onInlayBatchModeFinish();
            }
        }, myCaretModel);

        // a component inlay hosts its live component in the content, where it keeps the place of the inlay
        myInlayModel.addListener(new InlayModel.Listener() {
            @Override
            public void onAdded(Inlay<?> inlay) {
                if (inlay.getRenderer() instanceof ComponentInlayRenderer) {
                    ComponentInlaysContainer.addInlay(inlay);
                }
            }
        }, myCaretModel);

        if (UISettings.getInstance().getPresentationMode()) {
            setFontSize(UISettings.getInstance().getPresentationModeFontSize());
        }

        myGutterComponent.updateSize();
        Dimension preferredSize = getPreferredSize();
        myEditorComponent.setSize(preferredSize);

        updateCaretCursor();

        myScrollingModel.addVisibleAreaListener(this::moveCaretIntoViewIfCoveredByToolWindowBelow);
        myScrollingModel.addVisibleAreaListener(e -> {
            Rectangle oldRectangle = e.getOldRectangle();
            if (oldRectangle != null) {
                myLineFrameResize.scrolled(e.getNewRectangle().y - oldRectangle.y);
            }
        });

        PropertyChangeListener propertyChangeListener = e -> {
            if (Document.PROP_WRITABLE.equals(e.getPropertyName())) {
                myEditorComponent.repaint();
            }
        };
        myDocument.addPropertyChangeListener(propertyChangeListener);
        Disposer.register(myDisposable, () -> myDocument.removePropertyChangeListener(propertyChangeListener));

        CodeStyleSettingsManager.getInstance(myProject).addListener(this, myDisposable);

        myFocusModeModel = new FocusModeModelImpl(this);
        Disposer.register(myDisposable, myFocusModeModel);

        myLatencyPublisher = Application.get().getMessageBus().syncPublisher(LatencyListener.class);
    }

    @Override
    protected CodeEditorSelectionModelBase createSelectionModel() {
        return new DesktopSelectionModelImpl(this);
    }

    @Override
    protected MarkupModelImpl createMarkupModel() {
        return new DesktopEditorMarkupModelImpl(this);
    }

    @Override
    protected CodeEditorFoldingModelBase createFoldingModel() {
        return new DesktopFoldingModelImpl(this);
    }

    @Override
    protected CodeEditorCaretModelBase createCaretModel() {
        return new DesktopCaretModelImpl(this);
    }

    @Override
    protected CodeEditorScrollingModelBase createScrollingModel() {
        return new DesktopScrollingModelImpl(this);
    }

    @Override
    protected CodeEditorInlayModelBase createInlayModel() {
        return new InlayModelImpl(this);
    }

    @Override
    protected CodeEditorSoftWrapModelBase createSoftWrapModel() {
        return new SoftWrapModelImpl(this, Application.get().getInstance(FontPreferencesManager.class));
    }

    @Override
    protected DataContext getComponentContext() {
        return DataManager.getInstance().getDataContext(getContentComponent());
    }

    public void applyFocusMode() {
        myFocusModeModel.applyFocusMode(myCaretModel.getPrimaryCaret());
    }

    public boolean isInFocusMode(FoldRegion region) {
        return myFocusModeModel.isInFocusMode(region);
    }

    public Segment getFocusModeRange() {
        return myFocusModeModel.getFocusModeRange();
    }

    @Override
    public FocusModeModelImpl getFocusModeModel() {
        return myFocusModeModel;
    }

    @Override
    protected boolean canImpactGutterSize(RangeHighlighter highlighter) {
        if (highlighter.getGutterIconRenderer() != null) {
            return true;
        }
        LineMarkerRenderer lineMarkerRenderer = highlighter.getLineMarkerRenderer();
        if (lineMarkerRenderer != null && isAreaToBeShown(EditorGutterComponentImpl.toArea(lineMarkerRenderer.getPosition()))) {
            return true;
        }
        LineMarkerPresentationProvider presentationProvider = highlighter.getLineMarkerPresentationProvider();
        return presentationProvider != null && presentationProvider.getUsedAreas().stream().anyMatch(this::isAreaToBeShown);
    }

    /**
     * An area which takes room only while something is drawn in it.
     */
    private boolean isAreaToBeShown(EditorGutterArea area) {
        return area == EditorGutterArea.LEFT_FREE_PAINTERS && !myGutterComponent.myForceLeftFreePaintersAreaShown
            || area == EditorGutterArea.RIGHT_FREE_PAINTERS && !myGutterComponent.myForceRightFreePaintersAreaShown;
    }

    @Override
    @RequiredUIAccess
    protected void onHighlighterChanged(
        RangeHighlighterEx highlighter,
        boolean canImpactGutterSize,
        boolean fontStyleChanged,
        boolean foregroundColorChanged
    ) {
        if (myDocument.isInBulkUpdate()) {
            return; // bulkUpdateFinished() will repaint anything
        }

        if (canImpactGutterSize) {
            updateGutterSize();
        }

        boolean errorStripeNeedsRepaint = highlighter.getErrorStripeMarkColor(getColorsScheme()) != null;
        if (myDocumentChangeInProgress) {
            // postpone repaint request, as folding model can be in inconsistent state and so coordinate
            // conversions might give incorrect results
            myErrorStripeNeedsRepaint |= errorStripeNeedsRepaint;
            return;
        }

        int textLength = myDocument.getTextLength();

        int start = Math.min(Math.max(highlighter.getAffectedAreaStartOffset(), 0), textLength);
        int end = Math.min(Math.max(highlighter.getAffectedAreaEndOffset(), 0), textLength);

        if (getGutterComponentEx().getCurrentAccessibleLine() != null && AccessibleGutterLine.isAccessibleGutterElement(highlighter.getGutterIconRenderer())) {
            escapeGutterAccessibleLine(start, end);
        }
        int startLine = start == -1 ? 0 : myDocument.getLineNumber(start);
        int endLine = end == -1 ? myDocument.getLineCount() : myDocument.getLineNumber(end);
        if (start != end && (fontStyleChanged || foregroundColorChanged)) {
            myView.invalidateRange(start, end);
        }
        if (!myFoldingModel.isInBatchFoldingOperation()) { // at the end of batch folding operation everything is repainted
            repaintLines(Math.max(0, startLine - 1), Math.min(endLine + 1, getDocument().getLineCount()));
        }

        // optimization: there is no need to repaint error stripe if the highlighter is invisible on it
        if (errorStripeNeedsRepaint) {
            if (myFoldingModel.isInBatchFoldingOperation()) {
                myErrorStripeNeedsRepaint = true;
            }
            else {
                getMarkupModel().repaint(start, end);
            }
        }

        updateCaretCursor();
    }

    @RequiredUIAccess
    private void onInlayUpdated(Inlay inlay, int changeFlags) {
        if (myDocument.isInBulkUpdate() || myInlayModel.isInBatchMode()) {
            return;
        }
        if ((changeFlags & InlayModel.ChangeFlags.GUTTER_ICON_PROVIDER_CHANGED) != 0) {
            updateGutterSize();
        }
        if (myDocument.isInEventsHandling() ||
            (changeFlags & (InlayModel.ChangeFlags.WIDTH_CHANGED | InlayModel.ChangeFlags.HEIGHT_CHANGED)) == 0) {
            return;
        }
        validateSize();
        int offset = inlay.getOffset();
        Inlay.Placement placement = inlay.getPlacement();
        if (placement == Inlay.Placement.INLINE) {
            repaint(offset, offset, false);
        }
        else if (placement == Inlay.Placement.AFTER_LINE_END) {
            int lineEndOffset = DocumentUtil.getLineEndOffset(offset, myDocument);
            repaint(lineEndOffset, lineEndOffset, false);
        }
        else {
            int visualLine = offsetToVisualLine(offset);
            int y = visualLineToY(visualLine) -
                EditorUtil.getTotalInlaysHeight(myInlayModel.getBlockElementsForVisualLine(visualLine, true));
            repaintToScreenBottomStartingFrom(y);
        }
    }

    private void onInlayBatchModeFinish() {
        if (myDocument.isInBulkUpdate()) {
            return;
        }
        validateSize();
        updateGutterSize();
        myEditorComponent.repaintEditorComponent();
        myGutterComponent.repaint();
        getMarkupModel().repaint(-1, -1);
        updateCaretCursor();
    }

    private void moveCaretIntoViewIfCoveredByToolWindowBelow(VisibleAreaEvent e) {
        Rectangle oldRectangle = e.getOldRectangle();
        Rectangle newRectangle = e.getNewRectangle();
        if (!myScrollingToCaret && oldRectangle != null && oldRectangle.height != newRectangle.height && oldRectangle.y == newRectangle.y && newRectangle.height > 0) {
            int caretY = myView.visualLineToY(myCaretModel.getVisualPosition().line);
            if (caretY < oldRectangle.getMaxY() && caretY > newRectangle.getMaxY()) {
                myScrollingToCaret = true;
                Application.get().invokeLater(
                    () -> {
                        myScrollingToCaret = false;
                        if (!isReleased) {
                            EditorInternalUtil.runWithAnimationDisabled(this, () -> myScrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE));
                        }
                    },
                    IdeaModalityState.any()
                );
            }
        }
    }

    @RequiredUIAccess
    private void repaintCaretRegion(CaretEvent e) {
        DesktopCaretImpl caretImpl = (DesktopCaretImpl) e.getCaret();
        if (caretImpl != null) {
            caretImpl.updateVisualPosition();
            if (caretImpl.hasSelection()) {
                repaint(caretImpl.getSelectionStart(), caretImpl.getSelectionEnd(), false);
            }
        }
    }

    private void repaintGuide(@Nullable IndentGuideDescriptor guide) {
        if (guide != null) {
            repaintLines(guide.startLine, guide.endLine);
        }
    }

    @Override
    public int getPrefixTextWidthInPixels() {
        return (int) myView.getPrefixTextWidthInPixels();
    }

    @Override
    public void setPrefixTextAndAttributes(@Nullable String prefixText, @Nullable TextAttributes attributes) {
        super.setPrefixTextAndAttributes(prefixText, attributes);
        myView.setPrefix(prefixText, attributes);
    }

    private consulo.ui.cursor.@Nullable Cursor getCustomCursor() {
        return ContainerUtil.getFirstItem(myCustomCursors.values());
    }

    @Override
    public void setCustomCursor(Object requestor, consulo.ui.cursor.@Nullable Cursor cursor) {
        if (cursor == null) {
            myCustomCursors.remove(requestor);
        }
        else {
            myCustomCursors.put(requestor, cursor);
        }
        updateEditorCursor();
    }

    @Override
    public DesktopSelectionModelImpl getSelectionModel() {
        return (DesktopSelectionModelImpl) super.getSelectionModel();
    }

    @Override
    public DesktopEditorMarkupModelImpl getMarkupModel() {
        return (DesktopEditorMarkupModelImpl) super.getMarkupModel();
    }

    @Override
    public DesktopFoldingModelImpl getFoldingModel() {
        return (DesktopFoldingModelImpl) super.getFoldingModel();
    }

    @Override
    public DesktopCaretModelImpl getCaretModel() {
        return (DesktopCaretModelImpl) super.getCaretModel();
    }

    @Override
    public DesktopScrollingModelImpl getScrollingModel() {
        return (DesktopScrollingModelImpl) super.getScrollingModel();
    }

    @Override
    public SoftWrapModelImpl getSoftWrapModel() {
        return (SoftWrapModelImpl) super.getSoftWrapModel();
    }

    @Override
    public InlayModelImpl getInlayModel() {
        return (InlayModelImpl) super.getInlayModel();
    }

    @Override
    public void resetSizes() {
        myView.reset();
    }

    @Override
    @RequiredUIAccess
    public void reinitSettings() {
        reinitSettings(true);
    }

    @Override
    public void updateUI() {
        IJSwingUtilities.updateComponentTreeUI(getComponent());
    }

    @Override
    public void reinitViewSettings() {
        myView.reinitSettings();
    }

    @RequiredUIAccess
    private void reinitSettings(boolean updateGutterSize) {
        assertIsDispatchThread();

        updateGlobalScheme();

        boolean softWrapsUsedBefore = mySoftWrapModel.isSoftWrappingEnabled();

        mySettings.reinitSettings();
        mySoftWrapModel.reinitSettings();
        myCaretModel.reinitSettings();
        mySelectionModel.reinitSettings();
        ourCaretBlinkingCommand.setBlinkCaret(mySettings.isBlinkCaret());
        ourCaretBlinkingCommand.setBlinkPeriod(mySettings.getCaretBlinkPeriod());
        myView.reinitSettings();
        myFoldingModel.refreshSettings();
        myFoldingModel.rebuild();
        myInlayModel.reinitSettings();

        if (softWrapsUsedBefore ^ mySoftWrapModel.isSoftWrappingEnabled()) {
            validateSize();
        }

        myHighlighter.setColorScheme(myScheme);

        myGutterComponent.reinitSettings(updateGutterSize);
        myGutterComponent.revalidate();

        myEditorComponent.repaint();

        updateCaretCursor();

        if (myInitialMouseEvent != null) {
            myIgnoreMouseEventsConsecutiveToInitial = true;
        }

        myCaretModel.updateVisualPosition();

        // make sure carets won't appear at invalid positions (e.g. on Tab width change)
        getCaretModel().doWithCaretMerging(() -> myCaretModel.getAllCarets().forEach(caret -> caret.moveToOffset(caret.getOffset())));

        if (myVirtualFile != null && myProject != null) {
            EditorNotifications editorNotifications = EditorNotifications.getInstance(myProject);
            editorNotifications.updateNotifications(myVirtualFile);
        }

        if (myFocusModeModel != null) {
            myFocusModeModel.clearFocusMode();
        }

        if (myStickyLinesManager != null) {
            myStickyLinesManager.reinitSettings();
        }
    }

    // EditorFactory.releaseEditor should be used to release editor
    @Override
    @RequiredUIAccess
    public void release() {
        assertIsDispatchThread();
        if (isReleased) {
            throwDisposalError("Double release of editor:");
        }
        myTraceableDisposable.kill(null);

        isReleased = true;
        mySizeAdjustmentStrategy.cancelAllRequests();
        cancelAutoResetForMouseSelectionState();

        myFoldingModel.dispose();
        mySoftWrapModel.release();
        myMarkupModel.dispose();

        myScrollingModel.dispose();
        myGutterComponent.dispose();
        myMousePressedEvent = null;
        myMouseMovedEvent = null;
        Disposer.dispose(myCaretModel);
        Disposer.dispose(mySoftWrapModel);
        Disposer.dispose(myView);
        clearCaretThread();

        myFocusListeners.clear();
        myMouseListeners.clear();
        myMouseMotionListeners.clear();

        myEditorComponent.removeMouseListener(myMouseListener);
        myGutterComponent.removeMouseListener(myMouseListener);
        myEditorComponent.removeMouseMotionListener(myMouseMotionListener);
        myGutterComponent.removeMouseMotionListener(myMouseMotionListener);

        Disposer.dispose(myDisposable);
    }

    private void clearCaretThread() {
        synchronized (ourCaretBlinkingCommand) {
            if (ourCaretBlinkingCommand.myEditor == this) {
                ourCaretBlinkingCommand.myEditor = null;
            }
        }
    }

    private DesktopEditorLayeredPanel initComponent(@Nullable StickyLinesPanel panel) {
        myPanel.add(myHeaderPanel, BorderLayout.NORTH);

        myGutterComponent.setOpaque(true);

        myScrollPane.setViewportView(myEditorComponent);
        //myScrollPane.setBorder(null);
        myScrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
        myScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);

        myScrollPane.setRowHeaderView(myGutterComponent);

        myEditorComponent.setTransferHandler(new MyTransferHandler());
        myEditorComponent.setAutoscrolls(false); // we have our own auto-scrolling code

        DesktopEditorLayeredPanel layeredPanel = new DesktopEditorLayeredPanel(this);
        layeredPanel.setMainPanel(myScrollPane);

        if (panel != null) {
            layeredPanel.addLayerPanel(panel);
        }

        if (!isOneLineMode()) {
            layeredPanel.addLayerPanel(myStatusComponentContainer.getPanel());
        }

        myPanel.add(layeredPanel.getPanel(), BorderLayout.CENTER);

        myLayeredPanel = layeredPanel;

        recreateEditorFloatingToolbar();

        myEditorComponent.addKeyListener(new KeyListener() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() >= KeyEvent.VK_A && e.getKeyCode() <= KeyEvent.VK_Z) {
                    myCharKeyPressed = true;
                }
            }

            @Override
            public void keyTyped(KeyEvent event) {
                myNeedToSelectPreviousChar = false;
                if (event.isConsumed()) {
                    return;
                }
                if (processKeyTyped(event)) {
                    event.consume();
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                myCharKeyPressed = false;
            }
        });

        myEditorComponent.addMouseListener(myMouseListener);
        myGutterComponent.addMouseListener(myMouseListener);
        myEditorComponent.addMouseMotionListener(myMouseMotionListener);
        myGutterComponent.addMouseMotionListener(myMouseMotionListener);

        myEditorComponent.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                myCaretCursor.activate();
                for (Caret caret : myCaretModel.getAllCarets()) {
                    int caretLine = caret.getLogicalPosition().line;
                    repaintLines(caretLine, caretLine);
                }
                fireFocusGained(e);
            }

            @Override
            public void focusLost(FocusEvent e) {
                clearCaretThread();
                for (Caret caret : myCaretModel.getAllCarets()) {
                    int caretLine = caret.getLogicalPosition().line;
                    repaintLines(caretLine, caretLine);
                }
                fireFocusLost(e);
            }
        });

        UiNotifyConnector connector = new UiNotifyConnector(
            myEditorComponent,
            new Activatable.Adapter() {
                @Override
                public void showNotify() {
                    myGutterComponent.updateSizeOnShowNotify();
                }
            }
        );
        Disposer.register(getDisposable(), connector);

        try {
            DropTarget dropTarget = myEditorComponent.getDropTarget();
            if (dropTarget != null) { // might be null in headless environment
                dropTarget.addDropTargetListener(new DropTargetAdapter() {
                    @Override
                    public void drop(DropTargetDropEvent e) {
                    }

                    @Override
                    public void dragOver(DropTargetDragEvent e) {
                        Point location = e.getLocation();

                        Caret caret = getCaretModel().getCurrentCaret();
                        caret.moveToVisualPosition(getTargetPosition(location.x, location.y, true, caret));
                        getScrollingModel().scrollToCaret(ScrollType.RELATIVE);
                        requestFocus();
                    }
                });
            }
        }
        catch (TooManyListenersException e) {
            LOG.error(e);
        }
        // update area available for soft wrapping on component shown/hidden
        myPanel.addHierarchyListener(e -> mySoftWrapModel.getApplianceManager().updateAvailableArea());

        myPanel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                getMarkupModel().recalcEditorDimensions();
                getMarkupModel().repaint(-1, -1);
                if (!isRightAligned()) {
                    return;
                }
                updateCaretCursor();
                myCaretCursor.repaint();
            }
        });

        return layeredPanel;
    }

    @RequiredUIAccess
    public void recreateEditorFloatingToolbar() {
        if (isReleased) {
            return;
        }
        UiNotifyConnector.doWhenFirstShown(myPanel, () -> {
            DesktopEditorLayeredPanel layeredPanel = myLayeredPanel;
            if (isReleased || layeredPanel == null) {
                return;
            }
            EditorFloatingToolbar oldToolbar = myEditorFloatingToolbar;
            if (oldToolbar != null) {
                Disposer.dispose(oldToolbar);
                layeredPanel.removeLayerPanel(oldToolbar);
                myEditorFloatingToolbar = null;
            }
            Project project = myProject;
            if (EditorFloatingToolbarInstaller.mayShowToolbar(this) && project != null) {
                EditorFloatingToolbar editorFloatingToolbar = new EditorFloatingToolbar(this, project);
                Disposer.register(myDisposable, editorFloatingToolbar);
                layeredPanel.addLayerPanel(editorFloatingToolbar);
                myEditorFloatingToolbar = editorFloatingToolbar;
            }
        });
    }

    @Override
    public void setOneLineMode(boolean isOneLineMode) {
        super.setOneLineMode(isOneLineMode);

        DesktopEditorLayeredPanel layeredPanel = myLayeredPanel;
        if (layeredPanel == null) {
            return;
        }

        JPanel statusPanel = myStatusComponentContainer.getPanel();
        boolean added = statusPanel.getParent() != null;
        if (isOneLineMode && added) {
            layeredPanel.removeLayerPanel(statusPanel);
        }
        else if (!isOneLineMode && !added) {
            layeredPanel.addLayerPanel(statusPanel);
        }
    }

    @Override
    public void setStatusComponent(JComponent component) {
        myStatusComponentContainer.setComponent(component);
    }

    @Override
    public void setFontSize(int fontSize) {
        setFontSize(fontSize, null);
    }

    /**
     * Changes editor font size, attempting to keep a given point unmoved. If point is not given, top left screen corner is assumed.
     *
     * @param fontSize   new font size
     * @param zoomCenter zoom point, relative to viewport
     */
    private void setFontSize(int fontSize, @Nullable Point zoomCenter) {
        int oldFontSize = myScheme.getEditorFontSize();

        Rectangle visibleArea = myScrollingModel.getVisibleArea();
        Point zoomCenterRelative = zoomCenter == null ? new Point() : zoomCenter;
        Point zoomCenterAbsolute = new Point(visibleArea.x + zoomCenterRelative.x, visibleArea.y + zoomCenterRelative.y);
        LogicalPosition zoomCenterLogical = xyToLogicalPosition(zoomCenterAbsolute);
        int oldLineHeight = getLineHeight();
        int intraLineOffset = zoomCenterAbsolute.y % oldLineHeight;

        myScheme.setEditorFontSize(fontSize);
        fontSize = myScheme.getEditorFontSize(); // resulting font size might be different due to applied min/max limits
        myPropertyChangeSupport.firePropertyChange(PROP_FONT_SIZE, oldFontSize, fontSize);
        // Update vertical scroll bar bounds if necessary (we had a problem that use increased editor font size and it was not possible
        // to scroll to the bottom of the document).
        myScrollPane.getViewport().invalidate();

        Point shiftedZoomCenterAbsolute = logicalPositionToXY(zoomCenterLogical);
        myScrollingModel.disableAnimation();
        try {
            myScrollingModel.scroll(
                visibleArea.x == 0 ? 0 : shiftedZoomCenterAbsolute.x - zoomCenterRelative.x,
                // stick to left border if it's visible
                shiftedZoomCenterAbsolute.y - zoomCenterRelative.y + (intraLineOffset * getLineHeight() + oldLineHeight / 2) / oldLineHeight
            );
        }
        finally {
            myScrollingModel.enableAnimation();
        }
    }

    public ActionCallback type(String text) {
        ActionCallback result = new ActionCallback();

        for (int i = 0; i < text.length(); i++) {
            myLastTypedActionTimestamp = System.currentTimeMillis();
            char c = text.charAt(i);
            myLastTypedAction = Character.toString(c);
            if (!processKeyTyped(c)) {
                result.setRejected();
                return result;
            }
        }

        result.setDone();

        return result;
    }

    private boolean processKeyTyped(char c) {
        if (ProgressManager.getInstance().hasModalProgressIndicator()) {
            return false;
        }
        FileDocumentManager manager = FileDocumentManager.getInstance();
        VirtualFile file = manager.getFile(myDocument);
        if (file != null && !file.isValid()) {
            return false;
        }

        DataContext context = getDataContext();

        Graphics graphics = GraphicsUtil.safelyGetGraphics(myEditorComponent);
        if (graphics != null) { // editor component is not showing
            PaintUtil.alignTxToInt((Graphics2D) graphics, PaintUtil.insets2offset(getInsets()), true, false, RoundingMode.CEIL);
            processKeyTypedImmediately(c, graphics, context);
            graphics.dispose();
        }

        ActionManagerEx.getInstanceEx().fireBeforeEditorTyping(c, context);
        CodeEditorInternalHelper.getInstance().hideCursorInEditor(this);
        ((ApplicationEx) Application.get()).runInput(UIAccess.current(), () -> {
            if (!isDisposed()) {
                processKeyTypedNormally(c, context);
            }
        });

        return true;
    }

    void processKeyTypedImmediately(char c, Graphics graphics, DataContext dataContext) {
        EditorActionPlan plan = new EditorActionPlan(this);
        EditorActionManager.getInstance().getTypedAction().beforeActionPerformed(this, c, dataContext, plan);
        if (myImmediatePainter.paint(graphics, plan)) {
            measureTypingLatency();
            myLastTypedActionTimestamp = -1;
        }
    }

    void processKeyTypedNormally(char c, DataContext dataContext) {
        EditorActionManager.getInstance().getTypedAction().actionPerformed(this, c, dataContext);
    }

    @Override
    public EditorComponentImpl getContentComponent() {
        return myEditorComponent;
    }

    @Override
    public consulo.ui.Component getContentUIComponent() {
        return myContentUIComponent;
    }

    @Override
    public @Nullable CaretPixelLocation getCaretPixelLocation() {
        return getPixelLocation(getCaretModel().getVisualPosition());
    }

    @Override
    public @Nullable CaretPixelLocation getOffsetPixelLocation(int offset) {
        return getPixelLocation(offsetToVisualPosition(offset));
    }

    private CaretPixelLocation getPixelLocation(VisualPosition position) {
        Point point = visualPositionToXY(position);
        Point lineStart = visualPositionToXY(new VisualPosition(position.line, 0));
        return new CaretPixelLocation(point.x, point.y, getLineHeight(), lineStart.x);
    }

    @Override
    public boolean isLocationScrolledWithComponent() {
        return true;
    }

    @Override
    public void addSelectionGestureListener(EditorSelectionGestureListener listener, Disposable parentDisposable) {
        addEditorMouseListener(new EditorMouseListener() {
            @Override
            public void mouseReleased(EditorMouseEvent event) {
                if (event.getArea() == EditorMouseEventArea.EDITING_AREA) {
                    listener.mouseReleased(event.getMouseEvent().getClickCount());
                }
            }
        }, parentDisposable);
        EditorSelectionHoverTracker.install(this, listener, parentDisposable);
    }

    @Override
    public EditorGutterComponentImpl getGutterComponentEx() {
        return myGutterComponent;
    }

    @Override
    public int yToVisualLine(int y) {
        return myView.yToVisualLine(y);
    }

    @Override
    public VisualPosition xyToVisualPosition(Point p) {
        return myView.xyToVisualPosition(p);
    }

    @Override
    public VisualPosition xyToVisualPosition(Point2D p) {
        return myView.xyToVisualPosition(p);
    }

    @Override
    public Point2D offsetToPoint2D(int offset, boolean leanTowardsLargerOffsets, boolean beforeSoftWrap) {
        return myView.offsetToXY(offset, leanTowardsLargerOffsets, beforeSoftWrap);
    }

    @Override
    public Point offsetToXY(int offset, boolean leanForward, boolean beforeSoftWrap) {
        Point2D point2D = offsetToPoint2D(offset, leanForward, beforeSoftWrap);
        return new Point((int) point2D.getX(), (int) point2D.getY());
    }

    @Override
    public VisualPosition offsetToVisualPosition(int offset) {
        return offsetToVisualPosition(offset, false, false);
    }

    @Override
    public VisualPosition offsetToVisualPosition(int offset, boolean leanForward, boolean beforeSoftWrap) {
        return myView.offsetToVisualPosition(offset, leanForward, beforeSoftWrap);
    }

    @RequiredUIAccess
    public int offsetToVisualColumnInFoldRegion(FoldRegion region, int offset, boolean leanTowardsLargerOffsets) {
        assertIsDispatchThread();
        return myView.offsetToVisualColumnInFoldRegion(region, offset, leanTowardsLargerOffsets);
    }

    @RequiredUIAccess
    public int visualColumnToOffsetInFoldRegion(FoldRegion region, int visualColumn, boolean leansRight) {
        assertIsDispatchThread();
        return myView.visualColumnToOffsetInFoldRegion(region, visualColumn, leansRight);
    }

    @Override
    public LogicalPosition offsetToLogicalPosition(int offset) {
        return myView.offsetToLogicalPosition(offset);
    }

    @TestOnly
    public void setCaretActive() {
        synchronized (ourCaretBlinkingCommand) {
            ourCaretBlinkingCommand.myEditor = this;
        }
    }

    // optimization: do not do column calculations here since we are interested in line number only
    @Override
    public int offsetToVisualLine(int offset, boolean beforeSoftWrap) {
        return myView.offsetToVisualLine(offset, beforeSoftWrap);
    }

    @Override
    public int visualLineStartOffset(int visualLine) {
        return myView.visualLineToOffset(visualLine);
    }

    @Override
    public LogicalPosition xyToLogicalPosition(Point p) {
        Point pp = p.x >= 0 && p.y >= 0 ? p : new Point(Math.max(p.x, 0), Math.max(p.y, 0));
        return visualToLogicalPosition(xyToVisualPosition(pp));
    }

    private int logicalToVisualLine(int logicalLine) {
        return logicalLine < myDocument.getLineCount() ? offsetToVisualLine(myDocument.getLineStartOffset(logicalLine)) : logicalToVisualPosition(
            new LogicalPosition(logicalLine, 0)).line;
    }

    private int logicalLineToY(int line) {
        int visualLine = logicalToVisualLine(line);
        return visualLineToY(visualLine);
    }

    @Override
    public Point logicalPositionToXY(LogicalPosition pos) {
        VisualPosition visible = logicalToVisualPosition(pos);
        return visualPositionToXY(visible);
    }

    @Override
    public Point visualPositionToXY(VisualPosition visible) {
        Point2D point2D = myView.visualPositionToXY(visible);
        return new Point((int) point2D.getX(), (int) point2D.getY());
    }

    @Override
    public Point2D visualPositionToPoint2D(VisualPosition visible) {
        return myView.visualPositionToXY(visible);
    }

    /**
     * Returns how much current line height bigger than the normal (16px)
     * This method is used to scale editors elements such as gutter icons, folding elements, and others
     */
    @Override
    public float getScale() {
        if (!Registry.is("editor.scale.gutter.icons")) {
            return 1f;
        }
        float standardNormalizedLineHeight = ExperimentalUI.isNewUI() ? 18f : 16.0f;
        float normLineHeight = getLineHeight() / myScheme.getLineSpacing(); // normalized, as for 1.0f line spacing
        return normLineHeight / JBUIScale.scale(standardNormalizedLineHeight);
    }

    @Override
    public int findNearestDirectionBoundary(int offset, boolean lookForward) {
        return myView.findNearestDirectionBoundary(offset, lookForward);
    }

    @Override
    public int visualLineToY(int line) {
        return myView.visualLineToY(line);
    }

    @Override
    @RequiredUIAccess
    public void repaint(int startOffset, int endOffset, boolean invalidateTextLayout) {
        if (myDocument.isInBulkUpdate()) {
            return;
        }
        assertIsDispatchThread();
        endOffset = Math.min(endOffset, myDocument.getTextLength());

        if (invalidateTextLayout) {
            myView.invalidateRange(startOffset, endOffset);
        }

        if (!isGutterShowing()) {
            return;
        }
        // We do repaint in case of equal offsets because there is a possible case that there is a soft wrap at the same offset and
        // it does occupy particular amount of visual space that may be necessary to repaint.
        if (startOffset <= endOffset) {
            int startLine = myView.offsetToVisualLine(startOffset, false);
            int endLine = myView.offsetToVisualLine(endOffset, true);
            doRepaint(startLine, endLine);
        }
    }

    private boolean isGutterShowing() {
        return myGutterComponent.isShowing();
    }

    private void repaintToScreenBottom(int startLine) {
        int yStartLine = logicalLineToY(startLine);
        repaintToScreenBottomStartingFrom(yStartLine);
    }

    private void repaintToScreenBottomStartingFrom(int y) {
        Rectangle visibleArea = getScrollingModel().getVisibleArea();
        int yEndLine = visibleArea.y + visibleArea.height;

        myEditorComponent.repaintEditorComponent(visibleArea.x, y, visibleArea.x + visibleArea.width, yEndLine - y);
        myGutterComponent.repaint(0, y, myGutterComponent.getWidth(), yEndLine - y);
        getMarkupModel().repaint(-1, -1);
    }

    /**
     * Asks to repaint all logical lines from the given {@code [start; end]} range.
     *
     * @param startLine start logical line to repaint (inclusive)
     * @param endLine   end logical line to repaint (inclusive)
     */
    private void repaintLines(int startLine, int endLine) {
        if (!isGutterShowing()) {
            return;
        }

        int startVisualLine = logicalToVisualLine(startLine);
        int endVisualLine = myDocument.getTextLength() <= 0
            ? 0
            : offsetToVisualLine(myDocument.getLineEndOffset(Math.min(myDocument.getLineCount() - 1, endLine)));
        doRepaint(startVisualLine, endVisualLine);
    }

    /**
     * Repaints visual lines in provided range (inclusive on both ends)
     */
    private void doRepaint(int startVisualLine, int endVisualLine) {
        Rectangle visibleArea = getScrollingModel().getVisibleArea();
        int yStart = visualLineToY(startVisualLine);
        int height = visualLineToYRange(endVisualLine)[1] + 2 - yStart;
        myEditorComponent.repaintEditorComponent(visibleArea.x, yStart, visibleArea.x + visibleArea.width, height);
        myGutterComponent.repaint(0, yStart, myGutterComponent.getWidth(), height);

        if (myStickyLinesManager != null) {
            myStickyLinesManager.repaintLines(startVisualLine, endVisualLine);
        }
    }

    @Override
    protected void bulkUpdateStarted() {
        super.bulkUpdateStarted();

        myView.getPreferredSize(); // make sure size is calculated (in case it will be required while bulk mode is active)

        ((DesktopScrollingModelImpl) myScrollingModel).onBulkDocumentUpdateStarted();
    }

    @Override
    @RequiredUIAccess
    protected void bulkUpdateFinished() {
        myFoldingModel.onBulkDocumentUpdateFinished();
        mySoftWrapModel.onBulkDocumentUpdateFinished();
        myView.reset();
        myCaretModel.onBulkDocumentUpdateFinished();

        setMouseSelectionState(MOUSE_SELECTION_STATE_NONE);

        validateSize();

        updateGutterSize();
        repaintToScreenBottom(0);
        updateCaretCursor();

        if (!Boolean.TRUE.equals(getUserData(DISABLE_CARET_POSITION_KEEPING))) {
            myScrollingPositionKeeper.restorePosition(true);
        }
    }

    void invokeDelayedErrorStripeRepaint() {
        if (myErrorStripeNeedsRepaint) {
            getMarkupModel().repaint(-1, -1);
            myErrorStripeNeedsRepaint = false;
        }
    }

    @Override
    @RequiredUIAccess
    protected void changedUpdate(DocumentEvent e) {
        myDocumentChangeInProgress = false;
        if (myDocument.isInBulkUpdate()) {
            return;
        }

        if (myErrorStripeNeedsRepaint) {
            getMarkupModel().repaint(e.getOffset(), e.getOffset() + e.getNewLength());
            myErrorStripeNeedsRepaint = false;
        }

        setMouseSelectionState(MOUSE_SELECTION_STATE_NONE);

        if (getGutterComponentEx().getCurrentAccessibleLine() != null) {
            escapeGutterAccessibleLine(e.getOffset(), e.getOffset() + e.getNewLength());
        }

        validateSize();

        int startLine = offsetToLogicalLine(e.getOffset());
        int endLine = offsetToLogicalLine(e.getOffset() + e.getNewLength());

        boolean painted = false;
        if (myDocument.getTextLength() > 0) {
            if (startLine != endLine || StringUtil.indexOf(e.getOldFragment(), '\n') != -1) {
                myGutterComponent.clearLineToGutterRenderersCache();
            }

            if (countLineFeeds(e.getOldFragment()) != countLineFeeds(e.getNewFragment())) {
                // Lines removed. Need to repaint till the end of the screen
                repaintToScreenBottom(startLine);
                painted = true;
            }
        }

        updateCaretCursor();
        if (!painted) {
            repaintLines(startLine, endLine);
        }

        if (myRestoreScrollingPosition && !Boolean.TRUE.equals(getUserData(DISABLE_CARET_POSITION_KEEPING))) {
            myScrollingPositionKeeper.restorePosition(true);
        }
    }

    @Override
    @RequiredUIAccess
    public void setInsertMode(boolean mode) {
        super.setInsertMode(mode);
        myCaretCursor.repaint();
    }

    @Override
    public String dumpState() {
        return super.dumpState() +
            "\ninsets: " +
            myEditorComponent.getInsets() +
            (myView == null ? "" : "\nview: " + myView.dumpState());
    }

    @Override
    @RequiredUIAccess
    public void setHighlighter(EditorHighlighter highlighter) {
        super.setHighlighter(highlighter);

        if (myPanel != null) {
            reinitSettings();
        }
    }

    private void escapeGutterAccessibleLine(int offsetStart, int offsetEnd) {
        int startVisLine = offsetToVisualLine(offsetStart);
        int endVisLine = offsetToVisualLine(offsetEnd);
        int line = getCaretModel().getPrimaryCaret().getVisualPosition().line;
        if (startVisLine <= line && endVisLine >= line) {
            getGutterComponentEx().escapeCurrentAccessibleLine();
        }
    }

    @Override
    public void hideCursor() {
        if (!myIsViewer && EMPTY_CURSOR != null && Registry.is("ide.hide.cursor.when.typing")) {
            myDefaultCursor = EMPTY_CURSOR;
            updateEditorCursor();
        }
    }

    @Override
    public boolean isCursorHidden() {
        return myDefaultCursor == EMPTY_CURSOR;
    }

    private static int countLineFeeds(CharSequence c) {
        return StringUtil.countNewLines(c);
    }

    private boolean updatingSize; // accessed from EDT only

    @RequiredUIAccess
    private void updateGutterSize() {
        assertIsDispatchThread();
        if (!updatingSize) {
            updatingSize = true;
            Application.get().invokeLater(
                () -> {
                    try {
                        if (!isDisposed()) {
                            myGutterComponent.updateSize();
                        }
                    }
                    finally {
                        updatingSize = false;
                    }
                },
                Application.get().getAnyModalityState(),
                this::isDisposed
            );
        }
    }

    @Override
    @RequiredUIAccess
    public void validateSize() {
        if (isReleased) {
            return;
        }

        Dimension dim = getPreferredSize();

        if (!dim.equals(myPreferredSize) && !myDocument.isInBulkUpdate() && !myInlayModel.isInBatchMode()) {
            dim = mySizeAdjustmentStrategy.adjust(dim, myPreferredSize, this);
            if (!dim.equals(myPreferredSize)) {
                myPreferredSize = dim;

                updateGutterSize();

                myEditorComponent.setSize(dim);
                myEditorComponent.fireResized();

                getMarkupModel().recalcEditorDimensions();
                getMarkupModel().repaint(-1, -1);
            }
        }
    }

    @RequiredUIAccess
    void recalculateSizeAndRepaint() {
        validateSize();
        myEditorComponent.repaintEditorComponent();
    }

    @Override
    public JComponent getComponent() {
        return myPanel;
    }

    @Override
    public consulo.ui.Component getUIComponent() {
        return myUIComponent;
    }

    public void setHorizontalTextAlignment(@MagicConstant(intValues = {TEXT_ALIGNMENT_LEFT, TEXT_ALIGNMENT_RIGHT}) int alignment) {
        myHorizontalTextAlignment = alignment;
    }

    @Override
    public boolean isRightAligned() {
        return myHorizontalTextAlignment == TEXT_ALIGNMENT_RIGHT;
    }

    @Override
    protected void stopDumb() {
        putUserData(BUFFER, null);
    }

    /**
     * {@link #stopDumbLater} or {@link #stopDumb} must be performed in finally
     */
    @Override
    public void startDumb() {
        if (Application.get().isHeadlessEnvironment() || !Registry.is("editor.dumb.mode.available")) {
            return;
        }
        putUserData(BUFFER, null);

        Rectangle rect = ((JViewport) myEditorComponent.getParent()).getViewRect();
        if (rect.isEmpty()) {
            return;
        }

        if (myStickyLinesManager != null) {
            myStickyLinesManager.startDumb();
        }

        // The LCD text loop is enabled only for opaque images
        BufferedImage image = UIUtil.createImage(myEditorComponent, rect.width, rect.height, BufferedImage.TYPE_INT_RGB);
        Graphics imageGraphics = image.createGraphics();
        imageGraphics.translate(-rect.x, -rect.y);
        Graphics2D graphics = JBSwingUtilities.runGlobalCGTransform(myEditorComponent, imageGraphics);
        graphics.setClip(rect.x, rect.y, rect.width, rect.height);
        myEditorComponent.paintComponent(graphics);
        graphics.dispose();
        putUserData(BUFFER, image);
    }

    public boolean isDumb() {
        return getUserData(BUFFER) != null;
    }

    void paint(Graphics2D g) {
        Rectangle clip = g.getClipBounds();

        if (clip == null) {
            return;
        }

        BufferedImage buffer = Registry.is("editor.dumb.mode.available") ? getUserData(BUFFER) : null;
        if (buffer != null) {
            Rectangle rect = getContentComponent().getVisibleRect();
            UIUtil.drawImage(g, buffer, null, rect.x, rect.y);
            return;
        }

        if (isReleased) {
            g.setColor(getDisposedBackground());
            g.fillRect(clip.x, clip.y, clip.width, clip.height);
            return;
        }
        if (myUpdateCursor) {
            setCursorPosition();
            myUpdateCursor = false;
        }
        if (myProject != null && myProject.isDisposed()) {
            return;
        }

        myView.paint(g);

        //boolean isBackgroundImageSet = IdeBackgroundUtil.isEditorBackgroundImageSet(myProject);
        //if (myBackgroundImageSet != isBackgroundImageSet) {
        //  myBackgroundImageSet = isBackgroundImageSet;
        //  updateOpaque(myScrollPane.getHorizontalScrollBar());
        //  updateOpaque(myScrollPane.getVerticalScrollBar());
        //}
    }

    public void bidiTextFound() {
        if (myProject != null && myVirtualFile != null && replace(CONTAINS_BIDI_TEXT, null, Boolean.TRUE)) {
            EditorNotifications.getInstance(myProject).updateNotifications(myVirtualFile);
        }
    }

    Color getDisposedBackground() {
        return new JBColor(new Color(128, 255, 128), new Color(128, 255, 128));
    }

    @Override
    @RequiredUIAccess
    protected void updateHeaderView(consulo.ui.@Nullable Component header) {
        myHeaderPanel.removeAll();

        Component awtHeader = TargetAWT.to(header);
        if (awtHeader != null) {
            myHeaderPanel.add(awtHeader);
        }

        myHeaderPanel.revalidate();
        myHeaderPanel.repaint();

        TouchBarControllerInternal touchBarController = (TouchBarControllerInternal) TouchBarController.getInstance();

        touchBarController.onUpdateEditorHeader(this, awtHeader instanceof JComponent jComponent ? jComponent : null);
    }

    @Override
    protected void onBackgroundColorChanged(ColorValue color) {
        myScrollPane.setBackground(TargetAWT.to(color));
    }

    ColorValue getForegroundColor() {
        return myScheme.getDefaultForeground();
    }

    @Override
    public TextDrawingCallback getTextDrawingCallback() {
        return myTextDrawingCallback;
    }

    ColorValue getBackgroundColor(TextAttributes attributes) {
        ColorValue attrColor = attributes.getBackgroundColor();
        return Comparing.equal(attrColor, myScheme.getDefaultBackground()) ? getBackgroundColor() : attrColor;
    }

    public @Nullable TextRange getComposedTextRange() {
        return myInputMethodRequestsHandler == null || myInputMethodRequestsHandler.composedText == null ? null : myInputMethodRequestsHandler.composedTextRange;
    }

    @Override
    public int getMaxWidthInRange(int startOffset, int endOffset) {
        return myView.getMaxWidthInRange(startOffset, endOffset);
    }

    public boolean isPaintSelection() {
        return myPaintSelection || !isOneLineMode() || IJSwingUtilities.hasFocus(getContentComponent());
    }

    @Override
    public void setPaintSelection(boolean paintSelection) {
        myPaintSelection = paintSelection;
    }

    public @Nullable CaretRectangle[] getCaretLocations(boolean onlyIfShown) {
        return myCaretCursor.getCaretLocations(onlyIfShown);
    }

    @Override
    public int getAscent() {
        return myView.getAscent();
    }

    @Override
    public int getLineHeight() {
        return myView.getLineHeight();
    }

    @Override
    public int getDescent() {
        return myView.getDescent();
    }

    @Override
    public int getCharHeight() {
        return myView.getCharHeight();
    }

    @Override
    public FontMetrics getFontMetrics(@AWTConstants.FontStyle int fontStyle) {
        EditorFontType ft = switch (fontStyle) {
            case Font.PLAIN -> EditorFontType.PLAIN;
            case Font.BOLD -> EditorFontType.BOLD;
            case Font.ITALIC -> EditorFontType.ITALIC;
            case Font.BOLD | Font.ITALIC -> EditorFontType.BOLD_ITALIC;
            default -> {
                LOG.error("Unknown font style: " + fontStyle);
                yield EditorFontType.PLAIN;
            }
        };
        return myEditorComponent.getFontMetrics(TargetAWT.to(myScheme.getFont(ft)));
    }

    public int getPreferredHeight() {
        return isReleased ? 0 : myView.getPreferredHeight();
    }

    public Dimension getPreferredSize() {
        return isReleased
            ? new Dimension()
            : Registry.is("idea.true.smooth.scrolling.dynamic.scrollbars")
            ? new Dimension(getPreferredWidthOfVisibleLines(), myView.getPreferredHeight())
            : myView.getPreferredSize();
    }

    /* When idea.true.smooth.scrolling=true, this method is used to compute width of currently visible line range
     rather than width of the whole document.

     As transparent scrollbars, by definition, prevent blit-acceleration of scrolling, and we really need blit-acceleration
     because not all hardware can render pixel-by-pixel scrolling with acceptable FPS without it (we now have 4K-5K displays, you know).
     To have both the hardware acceleration and the transparent scrollbars we need to completely redesign JViewport machinery to support
     independent layers, which is (probably) possible, but it's a rather cumbersome task.

     Another approach is to make scrollbars opaque, but only in the editor (as editor is a slow-to-draw component with large screen area).
     This is what "true smooth scrolling" option currently does. Interestingly, making the vertical scrollbar opaque might actually be
     a good thing because on modern displays (size, aspect ratio) code rarely extends beyond the right screen edge, and even
     when it does, its mixing with the navigation bar only reduces intelligibility of both the navigation bar and the code itself.

     Horizontal scrollbar is another story - a single long line of text forces horizontal scrollbar in the whole document,
     and in that case "transparent" scrollbar has some merits. However, instead of using transparency, we can hide horizontal
     scrollbar altogether when it's not needed for currently visible content. In a sense, this approach is superior,
     as even "transparent" scrollbar is only semi-transparent (thus we may prefer "on-demand" scrollbar in the general case).

     Hiding the horizontal scrollbar also solves another issue - when both scrollbars are visible, vertical scrolling with
     a high-precision touchpad can result in unintentional horizontal shifts (because of the touchpad sensitivity).
     When visible content fully fits horizontally (i.e. in most cases), hiding the unneeded scrollbar
     reliably prevents the horizontal  "jitter".

     Keep in mind that this functionality is experimental and may need more polishing.

     In principle, we can apply this method to other components by defining, for example,
     VariableWidth interface and supporting it in JBScrollPane. */
    @RequiredUIAccess
    private int getPreferredWidthOfVisibleLines() {
        Rectangle area = getScrollingModel().getVisibleArea();
        VisualPosition begin = xyToVisualPosition(area.getLocation());
        VisualPosition end = xyToVisualPosition(new Point(area.x + area.width, area.y + area.height));
        return Math.max(myView.getPreferredWidth(begin.line, end.line), getScrollingWidth());
    }

    /* Returns the width of current horizontal scrolling state.
     Complements the getPreferredWidthOfVisibleLines() method to allows to retain horizontal
     scrolling position that is beyond the width of currently visible lines. */
    private int getScrollingWidth() {
        JScrollBar scrollbar = myScrollPane.getHorizontalScrollBar();
        if (scrollbar != null) {
            BoundedRangeModel model = scrollbar.getModel();
            if (model != null) {
                return model.getValue() + model.getExtent();
            }
        }
        return 0;
    }

    @Override
    public Dimension getContentSize() {
        return myView.getPreferredSize();
    }

    @Override
    public boolean isScrollPaneAvailable() {
        return true;
    }

    @Override
    public JScrollPane getScrollPane() {
        return myScrollPane;
    }

    @Override
    public Insets getInsets() {
        return myScrollPane.getInsets();
    }

    @Override
    public int logicalPositionToOffset(LogicalPosition pos) {
        return myView.logicalPositionToOffset(pos);
    }

    /**
     * @return information about total number of lines that can be viewed by user. I.e. this is a number of all document
     * lines (considering that single logical document line may be represented on multiple visual lines because of
     * soft wraps appliance) minus number of folded lines
     */
    @Override
    public int getVisibleLineCount() {
        return getVisibleLogicalLinesCount() + getSoftWrapModel().getSoftWrapsIntroducedLinesNumber();
    }

    /**
     * @return number of visible logical lines. Generally, that is a total logical lines number minus number of folded lines
     */
    private int getVisibleLogicalLinesCount() {
        return getDocument().getLineCount() - myFoldingModel.getTotalNumberOfFoldedLines();
    }

    @Override
    public VisualPosition logicalToVisualPosition(LogicalPosition logicalPos) {
        return myView.logicalToVisualPosition(logicalPos, false);
    }

    @Override
    public LogicalPosition visualToLogicalPosition(VisualPosition visiblePos) {
        return myView.visualToLogicalPosition(visiblePos);
    }

    private int offsetToLogicalLine(int offset) {
        int textLength = myDocument.getTextLength();
        if (textLength == 0) {
            return 0;
        }

        if (offset > textLength || offset < 0) {
            throw new IndexOutOfBoundsException("Wrong offset: " + offset + " textLength: " + textLength);
        }

        int lineIndex = myDocument.getLineNumber(offset);
        LOG.assertTrue(lineIndex >= 0 && lineIndex < myDocument.getLineCount());

        return lineIndex;
    }

    private VisualPosition getTargetPosition(int x, int y, boolean trimToLineWidth, @Nullable Caret targetCaret) {
        if (myDocument.getLineCount() == 0) {
            return new VisualPosition(0, 0);
        }
        if (x < 0) {
            x = 0;
        }
        if (y < 0) {
            y = 0;
        }
        int visualLineCount = getVisibleLineCount();
        if (yToVisualLine(y) >= visualLineCount) {
            y = visualLineToY(Math.max(0, visualLineCount - 1));
        }
        VisualPosition visualPosition = xyToVisualPosition(new Point(x, y));
        Caret caret = targetCaret != null ? targetCaret : getCaretModel().getPrimaryCaret();
        if (EditorUtil.isBlockLikeCaret(caret) && !visualPosition.leansRight && visualPosition.column > 0) {
            // Adjustment for block caret when clicking in the second half of the character
            visualPosition = new VisualPosition(visualPosition.line, visualPosition.column - 1, true);
        }
        if (trimToLineWidth && !mySettings.isVirtualSpace()) {
            LogicalPosition logicalPosition = visualToLogicalPosition(visualPosition);
            LogicalPosition lineEndPosition = offsetToLogicalPosition(myDocument.getLineEndOffset(logicalPosition.line));
            if (logicalPosition.column > lineEndPosition.column) {
                visualPosition = logicalToVisualPosition(lineEndPosition.leanForward(true));
            }
            else if (mySoftWrapModel.isInsideSoftWrap(visualPosition)) {
                VisualPosition beforeSoftWrapPosition = myView.logicalToVisualPosition(logicalPosition, true);
                if (visualPosition.line == beforeSoftWrapPosition.line) {
                    visualPosition = beforeSoftWrapPosition;
                }
                else {
                    visualPosition = myView.logicalToVisualPosition(logicalPosition, false);
                }
            }
        }
        return visualPosition;
    }

    private boolean checkIgnore(MouseEvent e) {
        if (!myIgnoreMouseEventsConsecutiveToInitial) {
            myInitialMouseEvent = null;
            return false;
        }

        if (myInitialMouseEvent != null && (e.getComponent() != myInitialMouseEvent.getComponent() || !e.getPoint()
            .equals(myInitialMouseEvent.getPoint()))) {
            myIgnoreMouseEventsConsecutiveToInitial = false;
            myInitialMouseEvent = null;
            return false;
        }

        myIgnoreMouseEventsConsecutiveToInitial = false;
        myInitialMouseEvent = null;

        e.consume();

        return true;
    }

    @RequiredUIAccess
    private void processMouseReleased(MouseEvent e) {
        if (checkIgnore(e)) {
            return;
        }

        if (e.getSource() == myGutterComponent && !(myMousePressedEvent != null && myMousePressedEvent.isConsumed())) {
            myGutterComponent.mouseReleased(e);
        }

        if (getMouseEventArea(e) != EditorMouseEventArea.EDITING_AREA || e.getY() < 0 || e.getX() < 0) {
            return;
        }

        FoldRegion region = getFoldingModel().getFoldingPlaceholderAt(e.getPoint());
        if (region != null && region == myMouseSelectedRegion) {
            getFoldingModel().runBatchFoldingOperation(() -> {
                myFoldingModel.disableScrollingPositionAdjustment();
                region.setExpanded(true);
            });
        }

        // The general idea is to check if the user performed 'caret position change click' (left click most of the time) inside selection
        // and, in the case of the positive answer, clear selection. Please note that there is a possible case that mouse click
        // is performed inside selection, but it triggers the context menu. We don't want to drop the selection then.
        if (myMousePressedEvent != null
            && myKeepSelectionOnMousePress
            && !myLastPressWasAtBlockInlay
            && !myDragStarted
            && myMousePressedEvent.getClickCount() == 1
            && !myMousePressedEvent.isShiftDown()
            && !myMousePressedEvent.isPopupTrigger()
            && !e.isPopupTrigger()
            && !isToggleCaretEvent(myMousePressedEvent)
            && !isCreateRectangularSelectionEvent(myMousePressedEvent)) {
            getSelectionModel().removeSelection();
        }
    }

    private boolean isInsideGutterWhitespaceArea(MouseEvent e) {
        EditorMouseEventArea area = getMouseEventArea(e);
        return area == EditorMouseEventArea.FOLDING_OUTLINE_AREA
            && myGutterComponent.convertX(e.getX()) > myGutterComponent.getWhitespaceSeparatorOffset();
    }

    @Override
    public EditorMouseEventArea getMouseEventArea(MouseEvent e) {
        if (myGutterComponent != e.getSource()) {
            return EditorMouseEventArea.EDITING_AREA;
        }

        int x = myGutterComponent.convertX(e.getX());

        return myGutterComponent.getEditorMouseAreaByOffset(x);
    }

    private void requestFocus() {
        if (!myEditorComponent.hasFocus()) { //IDEA-64501
            ProjectIdeFocusManager.getInstance(myProject).requestFocus(myEditorComponent, true);
        }
    }

    private void validateMousePointer(MouseEvent e, @Nullable EditorMouseEvent editorMouseEvent) {
        if (e.getSource() == myGutterComponent) {
            myGutterComponent.validateMousePointer(e);
        }
        else {
            myGutterComponent.setActiveFoldRegions(Collections.emptyList());
            myDefaultCursor = getDefaultCursor(e, editorMouseEvent);
            updateEditorCursor();
        }
    }

    private void updateEditorCursor() {
        consulo.ui.cursor.Cursor customCursor = getCustomCursor();
        if (customCursor == null && myCursorSetExternally && myEditorComponent.isCursorSet()) {
            Cursor cursor = myEditorComponent.getCursor();
            if (cursor != Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR)
                && cursor != Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR)
                && cursor != EMPTY_CURSOR
                && (!Platform.current().os().isMac() || cursor != MacUIUtil.getInvertedTextCursor())) {
                // someone else has set cursor, don't touch it
                return;
            }
        }

        UIUtil.setCursor(myEditorComponent, customCursor == null ? myDefaultCursor : TargetAWT.to(customCursor));
        myCursorSetExternally = false;
    }

    private Cursor getDefaultCursor(MouseEvent e, @Nullable EditorMouseEvent editorMouseEvent) {
        Cursor result = null;
        if (getSelectionModel().hasSelection() && (e.getModifiersEx() & (InputEvent.BUTTON1_DOWN_MASK | InputEvent.BUTTON2_DOWN_MASK)) == 0) {
            int offset = editorMouseEvent == null ? logicalPositionToOffset(xyToLogicalPosition(e.getPoint())) : editorMouseEvent.getOffset();
            if (getSelectionModel().getSelectionStart() <= offset && offset < getSelectionModel().getSelectionEnd()) {
                result = Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR);
            }
        }
        if (result == null) {
            FoldRegion foldRegion = editorMouseEvent == null ? myFoldingModel.getFoldingPlaceholderAt(e.getPoint())
                : editorMouseEvent.getCollapsedFoldRegion();
            if (foldRegion != null && !(foldRegion instanceof CustomFoldRegion)) {
                result = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
            }
        }
        return result == null ? Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR) : result;
    }

    @RequiredUIAccess
    private void runMouseDraggedCommand(MouseEvent e) {
        if (myCommandProcessor == null || myMousePressedEvent != null && myMousePressedEvent.isConsumed()) {
            return;
        }
        myCommandProcessor.newCommand()
            .project(myProject)
            .document(getDocument())
            .groupId(MOUSE_DRAGGED_GROUP)
            .run(() -> processMouseDragged(e));
    }

    @RequiredUIAccess
    private void processMouseDragged(MouseEvent e) {
        if (!SwingUtilities.isLeftMouseButton(e) && !SwingUtilities.isMiddleMouseButton(e)
            || (Registry.is("editor.disable.drag.with.right.button") && SwingUtilities.isRightMouseButton(e))) {
            return;
        }

        EditorMouseEventArea eventArea = getMouseEventArea(e);
        if (eventArea == EditorMouseEventArea.ANNOTATIONS_AREA) {
            return;
        }
        if (eventArea == EditorMouseEventArea.LINE_MARKERS_AREA || eventArea == EditorMouseEventArea.FOLDING_OUTLINE_AREA && !isInsideGutterWhitespaceArea(
            e)) {
            // The general idea is that we don't want to change caret position on gutter marker area click (e.g. on setting a breakpoint)
            // but do want to allow bulk selection on gutter marker mouse drag. However, when a drag is performed, the first event is
            // a 'mouse pressed' event, that's why we remember target line on 'mouse pressed' processing and use that information on
            // further dragging (if any).
            if (myDragOnGutterSelectionStartLine >= 0) {
                mySelectionModel.removeSelection();
                myCaretModel.moveToOffset(
                    myDragOnGutterSelectionStartLine < myDocument.getLineCount()
                        ? myDocument.getLineStartOffset(myDragOnGutterSelectionStartLine)
                        : myDocument.getTextLength()
                );
            }
            myDragOnGutterSelectionStartLine = -1;
        }

        boolean columnSelectionDragEvent = isColumnSelectionDragEvent(e);
        boolean toggleCaretEvent = isToggleCaretEvent(e);
        boolean addRectangularSelectionEvent = isAddRectangularSelectionEvent(e);
        boolean columnSelectionDrag = isColumnMode() && !myLastPressCreatedCaret || columnSelectionDragEvent;
        if (!columnSelectionDragEvent && toggleCaretEvent && !myLastPressCreatedCaret) {
            return; // ignoring drag after removing a caret
        }

        if (myLastPressWasAtBlockInlay) {
            return; // ignoring drag originating over block inlay
        }

        Rectangle visibleArea = getScrollingModel().getVisibleArea();

        int x = e.getX();

        if (e.getSource() == myGutterComponent) {
            x = 0;
        }

        int dx = 0;
        if (x < visibleArea.x && visibleArea.x > 0) {
            dx = x - visibleArea.x;
        }
        else if (x > visibleArea.x + visibleArea.width) {
            dx = x - visibleArea.x - visibleArea.width;
        }

        int dy = 0;
        int y = e.getY();
        if (y < visibleArea.y && visibleArea.y > 0) {
            dy = y - visibleArea.y;
        }
        else if (y > visibleArea.y + visibleArea.height && visibleArea.y + visibleArea.height < myEditorComponent.getHeight()) {
            dy = y - visibleArea.y - visibleArea.height;
        }
        if (dx == 0 && dy == 0) {
            myScrollingTimer.stop();

            SelectionModel selectionModel = getSelectionModel();
            Caret leadCaret = getLeadCaret();
            int oldSelectionStart = leadCaret.getLeadSelectionOffset();
            VisualPosition oldVisLeadSelectionStart = leadCaret.getLeadSelectionPosition();
            int oldCaretOffset = getCaretModel().getOffset();
            boolean multiCaretSelection = columnSelectionDrag || toggleCaretEvent;
            VisualPosition newVisualCaret = getTargetPosition(x, y, !multiCaretSelection, leadCaret);
            LogicalPosition newLogicalCaret = visualToLogicalPosition(newVisualCaret);
            if (multiCaretSelection) {
                myMultiSelectionInProgress = true;
                myRectangularSelectionInProgress = columnSelectionDrag || addRectangularSelectionEvent;
                myTargetMultiSelectionPosition = xyToVisualPosition(new Point(Math.max(x, 0), Math.max(y, 0)));
            }
            else {
                getCaretModel().moveToVisualPosition(newVisualCaret);
            }

            int newCaretOffset = getCaretModel().getOffset();
            newVisualCaret = getCaretModel().getVisualPosition();
            int caretShift = newCaretOffset - mySavedSelectionStart;

            if (myMousePressedEvent != null && getMouseEventArea(myMousePressedEvent) != EditorMouseEventArea.EDITING_AREA &&
                getMouseEventArea(myMousePressedEvent) != EditorMouseEventArea.LINE_NUMBERS_AREA) {
                selectionModel.setSelection(oldSelectionStart, newCaretOffset);
            }
            else if (multiCaretSelection) {
                if (myLastMousePressedLocation != null
                    && (myCurrentDragIsSubstantial || !newLogicalCaret.equals(myLastMousePressedLocation))) {
                    createSelectionTill(newLogicalCaret);
                    blockActionsIfNeeded(e, myLastMousePressedLocation, newLogicalCaret);
                }
            }
            else if (getMouseSelectionState() != MOUSE_SELECTION_STATE_NONE) {
                if (caretShift < 0) {
                    int newSelection = newCaretOffset;
                    if (getMouseSelectionState() == MOUSE_SELECTION_STATE_WORD_SELECTED) {
                        newSelection = myCaretModel.getWordAtCaretStart();
                    }
                    else if (getMouseSelectionState() == MOUSE_SELECTION_STATE_LINE_SELECTED) {
                        newSelection = logicalPositionToOffset(visualToLogicalPosition(new VisualPosition(
                            getCaretModel().getVisualPosition().line,
                            0
                        )));
                    }
                    if (newSelection < 0) {
                        newSelection = newCaretOffset;
                    }
                    selectionModel.setSelection(mySavedSelectionEnd, newSelection);
                    getCaretModel().moveToOffset(newSelection);
                }
                else {
                    int newSelection = newCaretOffset;
                    if (getMouseSelectionState() == MOUSE_SELECTION_STATE_WORD_SELECTED) {
                        newSelection = myCaretModel.getWordAtCaretEnd();
                    }
                    else if (getMouseSelectionState() == MOUSE_SELECTION_STATE_LINE_SELECTED) {
                        newSelection = logicalPositionToOffset(visualToLogicalPosition(new VisualPosition(
                            getCaretModel().getVisualPosition().line + 1,
                            0
                        )));
                    }
                    if (newSelection < 0) {
                        newSelection = newCaretOffset;
                    }
                    selectionModel.setSelection(mySavedSelectionStart, newSelection);
                    getCaretModel().moveToOffset(newSelection);
                }
                cancelAutoResetForMouseSelectionState();
            }
            else if (!myKeepSelectionOnMousePress) {
                // There is a possible case that lead selection position should be adjusted in accordance with the mouse move direction.
                // E.g. consider situation when user selects the whole line by clicking at 'line numbers' area. 'Line end' is considered
                // to be lead selection point then. However, when mouse is dragged down we want to consider 'line start' to be
                // lead selection point.
                if ((myMousePressArea == EditorMouseEventArea.LINE_NUMBERS_AREA
                    || myMousePressArea == EditorMouseEventArea.LINE_MARKERS_AREA)
                    && selectionModel.hasSelection()) {
                    if (newCaretOffset >= selectionModel.getSelectionEnd()) {
                        oldSelectionStart = selectionModel.getSelectionStart();
                        oldVisLeadSelectionStart = selectionModel.getSelectionStartPosition();
                    }
                    else if (newCaretOffset <= selectionModel.getSelectionStart()) {
                        oldSelectionStart = selectionModel.getSelectionEnd();
                        oldVisLeadSelectionStart = selectionModel.getSelectionEndPosition();
                    }
                }
                if (oldVisLeadSelectionStart != null) {
                    setSelectionAndBlockActions(e, oldVisLeadSelectionStart, oldSelectionStart, newVisualCaret, newCaretOffset);
                }
                else {
                    setSelectionAndBlockActions(e, oldSelectionStart, newCaretOffset);
                }
                cancelAutoResetForMouseSelectionState();
            }
            else if (caretShift != 0 && myMousePressedEvent != null) {
                if (mySettings.isDndEnabled()) {
                    if (!myDragStarted) {
                        myDragStarted = true;
                        boolean isCopy = UIUtil.isControlKeyDown(e) || isViewer() || !getDocument().isWritable();
                        mySavedCaretOffsetForDNDUndoHack = oldCaretOffset;
                        getContentComponent().getTransferHandler()
                            .exportAsDrag(getContentComponent(), e, isCopy ? TransferHandler.COPY : TransferHandler.MOVE);
                    }
                }
                else {
                    selectionModel.removeSelection();
                }
            }
        }
        else {
            myScrollingTimer.start(dx, dy);
            onSubstantialDrag(e);
        }
    }

    private void clearDnDContext() {
        if (myDraggedRange != null) {
            myDraggedRange.dispose();
            myDraggedRange = null;
        }
        myGutterComponent.myDnDInProgress = false;
    }

    private void createSelectionTill(LogicalPosition targetPosition) {
        List<CaretState> caretStates = new ArrayList<>(myCaretStateBeforeLastPress);
        if (myRectangularSelectionInProgress) {
            caretStates.addAll(EditorModificationUtil.calcBlockSelectionState(this, myLastMousePressedLocation, targetPosition));
        }
        else {
            LogicalPosition selectionStart = myLastMousePressedLocation;
            LogicalPosition selectionEnd = targetPosition;
            if (getMouseSelectionState() != MOUSE_SELECTION_STATE_NONE) {
                int newCaretOffset = logicalPositionToOffset(targetPosition);
                if (newCaretOffset < mySavedSelectionStart) {
                    selectionStart = offsetToLogicalPosition(mySavedSelectionEnd);
                    if (getMouseSelectionState() == MOUSE_SELECTION_STATE_LINE_SELECTED) {
                        targetPosition = selectionEnd = visualToLogicalPosition(new VisualPosition(offsetToVisualLine(newCaretOffset), 0));
                    }
                }
                else {
                    selectionStart = offsetToLogicalPosition(mySavedSelectionStart);
                    int selectionEndOffset = Math.max(newCaretOffset, mySavedSelectionEnd);
                    if (getMouseSelectionState() == MOUSE_SELECTION_STATE_WORD_SELECTED) {
                        targetPosition = selectionEnd = offsetToLogicalPosition(selectionEndOffset);
                    }
                    else if (getMouseSelectionState() == MOUSE_SELECTION_STATE_LINE_SELECTED) {
                        targetPosition = selectionEnd =
                            visualToLogicalPosition(new VisualPosition(offsetToVisualLine(selectionEndOffset) + 1, 0));
                    }
                }
                cancelAutoResetForMouseSelectionState();
            }
            caretStates.add(new CaretState(targetPosition, selectionStart, selectionEnd));
        }
        myCaretModel.setCaretsAndSelections(caretStates);
    }

    private Caret getLeadCaret() {
        List<Caret> allCarets = myCaretModel.getAllCarets();
        Caret firstCaret = allCarets.get(0);
        if (firstCaret == myCaretModel.getPrimaryCaret()) {
            return allCarets.get(allCarets.size() - 1);
        }
        return firstCaret;
    }

    private void setSelectionAndBlockActions(MouseEvent mouseDragEvent, int startOffset, int endOffset) {
        mySelectionModel.setSelection(startOffset, endOffset);
        if (myCurrentDragIsSubstantial || startOffset != endOffset) {
            onSubstantialDrag(mouseDragEvent);
        }
    }

    private void setSelectionAndBlockActions(
        MouseEvent mouseDragEvent,
        VisualPosition startPosition,
        int startOffset,
        VisualPosition endPosition,
        int endOffset
    ) {
        mySelectionModel.setSelection(startPosition, startOffset, endPosition, endOffset);
        if (myCurrentDragIsSubstantial || startOffset != endOffset || !Comparing.equal(startPosition, endPosition)) {
            onSubstantialDrag(mouseDragEvent);
        }
    }

    private void blockActionsIfNeeded(
        MouseEvent mouseDragEvent,
        LogicalPosition startPosition,
        LogicalPosition endPosition
    ) {
        if (myCurrentDragIsSubstantial || !startPosition.equals(endPosition)) {
            onSubstantialDrag(mouseDragEvent);
        }
    }

    private void onSubstantialDrag(MouseEvent mouseDragEvent) {
        IdeEventQueueProxy.getInstance().blockNextEventsForActions(mouseDragEvent);
        myCurrentDragIsSubstantial = true;
    }

    @Override
    public void updateCaretCursor() {
        myUpdateCursor = true;
        if (myCaretCursor.myIsShown) {
            myCaretCursor.myStartTime = System.currentTimeMillis();
        }
        else {
            myCaretCursor.myIsShown = true;
            myCaretCursor.repaint();
        }
    }

    @Override
    public boolean isRtlLocation(VisualPosition visualPosition) {
        return myView.isRtlLocation(visualPosition);
    }

    @Override
    public boolean isAtBidiRunBoundary(VisualPosition visualPosition) {
        return myView.isAtBidiRunBoundary(visualPosition);
    }

    private void setCursorPosition() {
        if (mySettings.isAnimatedCaret()) {
            EditorCaretMoveService.getInstance().setCursorPosition(this);
        }
        else {
            EditorCaretMoveService.getInstance().setCursorPositionImmediately(this);
        }
    }

    List<CaretUpdate> calculateCaretUpdates() {
        List<CaretUpdate> updates = new ArrayList<>();
        for (Caret caret : getCaretModel().getAllCarets()) {
            boolean isRtl = caret.isAtRtlLocation();
            VisualPosition caretPosition = caret.getVisualPosition();
            Point2D pos1 = visualPositionToPoint2D(caretPosition.leanRight(!isRtl));
            Point2D pos2 = visualPositionToPoint2D(new VisualPosition(
                caretPosition.line,
                Math.max(0, caretPosition.column + (isRtl ? -1 : 1)),
                isRtl
            ));
            float width = (float) Math.abs(pos2.getX() - pos1.getX());
            if (!isRtl && myInlayModel.hasInlineElementAt(caretPosition)) {
                width = Math.min(width, (float) Math.ceil(myView.getPlainSpaceWidth()));
            }
            updates.add(new CaretUpdate(pos1, caret.getLogicalPosition(), width, caret, isRtl));
        }
        return updates;
    }

    @Override
    public boolean setCaretVisible(boolean b) {
        boolean old = myCaretCursor.isActive();
        if (b) {
            myCaretCursor.activate();
        }
        else {
            myCaretCursor.passivate();
        }
        return old;
    }

    @Override
    public boolean setCaretEnabled(boolean enabled) {
        boolean old = myCaretCursor.isEnabled();
        myCaretCursor.setEnabled(enabled);
        return old;
    }

    @Override
    public boolean isEmbeddedIntoDialogWrapper() {
        return myEmbeddedIntoDialogWrapper;
    }

    @Override
    @RequiredUIAccess
    public void setEmbeddedIntoDialogWrapper(boolean b) {
        assertIsDispatchThread();

        myEmbeddedIntoDialogWrapper = b;
        myScrollPane.setFocusable(!b);
        myEditorComponent.setFocusCycleRoot(!b);
        myEditorComponent.setFocusable(b);
    }

    public static class CaretRectangle {
        public final Point2D myPoint;
        public final float myWidth;
        public final Caret myCaret;
        public final boolean myIsRtl;

        CaretRectangle(Point2D point, float width, Caret caret, boolean isRtl) {
            myPoint = point;
            myWidth = Math.max(width, 2);
            myCaret = caret;
            myIsRtl = isRtl;
        }
    }

    public float getCaretBlinkOpacity() {
        return myCaretCursor.getBlinkOpacity();
    }

    class CaretCursor {
        private CaretRectangle[] myLocations;
        private boolean myEnabled;

        @SuppressWarnings("FieldAccessedSynchronizedAndUnsynchronized")
        protected boolean myIsShown;
        protected long myStartTime;
        protected float myBlinkOpacity = 1.0f;

        private CaretCursor() {
            myLocations = new CaretRectangle[]{new CaretRectangle(new Point(0, 0), 0, null, false)};
            setEnabled(true);
        }

        public boolean isEnabled() {
            return myEnabled;
        }

        public void setEnabled(boolean enabled) {
            myEnabled = enabled;
        }

        private void activate() {
            boolean blink = mySettings.isBlinkCaret();
            int blinkPeriod = mySettings.getCaretBlinkPeriod();
            synchronized (ourCaretBlinkingCommand) {
                ourCaretBlinkingCommand.myEditor = DesktopEditorImpl.this;
                ourCaretBlinkingCommand.setBlinkCaret(blink);
                ourCaretBlinkingCommand.setBlinkPeriod(blinkPeriod);
                myIsShown = true;
                myBlinkOpacity = 1.0f;
            }
        }

        public boolean isActive() {
            synchronized (ourCaretBlinkingCommand) {
                return myIsShown;
            }
        }

        void setActive(boolean active) {
            synchronized (ourCaretBlinkingCommand) {
                myIsShown = active;
            }
        }

        void setFullOpacity() {
            synchronized (ourCaretBlinkingCommand) {
                myIsShown = true;
                myBlinkOpacity = 1.0f;
            }
        }

        float getBlinkOpacity() {
            synchronized (ourCaretBlinkingCommand) {
                return myBlinkOpacity;
            }
        }

        void setBlinkOpacity(float opacity) {
            synchronized (ourCaretBlinkingCommand) {
                myBlinkOpacity = opacity;
            }
        }

        long getStartTime() {
            synchronized (ourCaretBlinkingCommand) {
                return myStartTime;
            }
        }

        void setStartTime(long startTime) {
            synchronized (ourCaretBlinkingCommand) {
                myStartTime = startTime;
            }
        }

        private void passivate() {
            synchronized (ourCaretBlinkingCommand) {
                myIsShown = false;
            }
        }

        void setPositions(CaretRectangle[] locations) {
            myStartTime = System.currentTimeMillis();
            myLocations = locations;
        }

        protected void repaint() {
            myView.repaintCarets();
        }

        @Nullable CaretRectangle[] getCaretLocations(boolean onlyIfShown) {
            if (onlyIfShown && (!isEnabled() || !myIsShown || isRendererMode() || !IJSwingUtilities.hasFocus(getContentComponent()))) {
                return null;
            }
            return myLocations;
        }
    }

    private class ScrollingTimer {
        private Timer myTimer;
        private static final int TIMER_PERIOD = 100;
        private static final int CYCLE_SIZE = 20;
        private int myXCycles;
        private int myYCycles;
        private int myDx;
        private int myDy;
        private int xPassedCycles;
        private int yPassedCycles;

        private void start(int dx, int dy) {
            myDx = 0;
            myDy = 0;
            if (dx > 0) {
                myXCycles = CYCLE_SIZE / dx + 1;
                myDx = 1 + dx / CYCLE_SIZE;
            }
            else if (dx < 0) {
                myXCycles = -CYCLE_SIZE / dx + 1;
                myDx = -1 + dx / CYCLE_SIZE;
            }

            if (dy > 0) {
                myYCycles = CYCLE_SIZE / dy + 1;
                myDy = 1 + dy / CYCLE_SIZE;
            }
            else if (dy < 0) {
                myYCycles = -CYCLE_SIZE / dy + 1;
                myDy = -1 + dy / CYCLE_SIZE;
            }

            if (myTimer != null) {
                return;
            }

            myTimer = TimerUtil.createNamedTimer(
                "Editor scroll timer",
                TIMER_PERIOD,
                e -> {
                    if (isDisposed()) {
                        stop();
                        return;
                    }
                    myCommandProcessor.newCommand()
                        .project(myProject)
                        .document(getDocument())
                        .name(CodeEditorLocalize.moveCursorCommandName())
                        .groupId(DocCommandGroupId.noneGroupId(getDocument()))
                        .run(() -> {
                            int oldSelectionStart = mySelectionModel.getLeadSelectionOffset();
                            VisualPosition caretPosition =
                                myMultiSelectionInProgress ? myTargetMultiSelectionPosition : getCaretModel().getVisualPosition();
                            int column = caretPosition.column;
                            xPassedCycles++;
                            if (xPassedCycles >= myXCycles) {
                                xPassedCycles = 0;
                                column += myDx;
                            }

                            int line = caretPosition.line;
                            yPassedCycles++;
                            if (yPassedCycles >= myYCycles) {
                                yPassedCycles = 0;
                                line += myDy;
                            }

                            line = Math.max(0, line);
                            column = Math.max(0, column);
                            VisualPosition pos = new VisualPosition(line, column);
                            if (!myMultiSelectionInProgress) {
                                getCaretModel().moveToVisualPosition(pos);
                                getScrollingModel().scrollToCaret(ScrollType.RELATIVE);
                            }

                            int newCaretOffset = getCaretModel().getOffset();
                            int caretShift = newCaretOffset - mySavedSelectionStart;

                            if (getMouseSelectionState() != MOUSE_SELECTION_STATE_NONE) {
                                if (caretShift < 0) {
                                    int newSelection = newCaretOffset;
                                    if (getMouseSelectionState() == MOUSE_SELECTION_STATE_WORD_SELECTED) {
                                        newSelection = myCaretModel.getWordAtCaretStart();
                                    }
                                    else if (getMouseSelectionState() == MOUSE_SELECTION_STATE_LINE_SELECTED) {
                                        newSelection = logicalPositionToOffset(visualToLogicalPosition(new VisualPosition(
                                            getCaretModel().getVisualPosition().line,
                                            0
                                        )));
                                    }
                                    if (newSelection < 0) {
                                        newSelection = newCaretOffset;
                                    }
                                    mySelectionModel.setSelection(validateOffset(mySavedSelectionEnd), newSelection);
                                    getCaretModel().moveToOffset(newSelection);
                                }
                                else {
                                    int newSelection = newCaretOffset;
                                    if (getMouseSelectionState() == MOUSE_SELECTION_STATE_WORD_SELECTED) {
                                        newSelection = myCaretModel.getWordAtCaretEnd();
                                    }
                                    else if (getMouseSelectionState() == MOUSE_SELECTION_STATE_LINE_SELECTED) {
                                        newSelection = logicalPositionToOffset(visualToLogicalPosition(new VisualPosition(
                                            getCaretModel().getVisualPosition().line + 1,
                                            0
                                        )));
                                    }
                                    if (newSelection < 0) {
                                        newSelection = newCaretOffset;
                                    }
                                    mySelectionModel.setSelection(validateOffset(mySavedSelectionStart), newSelection);
                                    getCaretModel().moveToOffset(newSelection);
                                }
                                return;
                            }

                            if (myMultiSelectionInProgress && myLastMousePressedLocation != null) {
                                myTargetMultiSelectionPosition = pos;
                                LogicalPosition newLogicalPosition = visualToLogicalPosition(pos);
                                getScrollingModel().scrollTo(newLogicalPosition, ScrollType.RELATIVE);
                                createSelectionTill(newLogicalPosition);
                            }
                            else {
                                mySelectionModel.setSelection(oldSelectionStart, getCaretModel().getOffset());
                            }
                        });
                }
            );
            myTimer.start();
        }

        private void stop() {
            if (myTimer != null) {
                myTimer.stop();
                myTimer = null;
            }
        }

        private int validateOffset(int offset) {
            if (offset < 0) {
                return 0;
            }
            if (offset > myDocument.getTextLength()) {
                return myDocument.getTextLength();
            }
            return offset;
        }
    }

    @Override
    @RequiredUIAccess
    public void setVerticalScrollbarOrientation(int type) {
        assertIsDispatchThread();
        if (myScrollBarOrientation == type) {
            return;
        }
        int currentHorOffset = myScrollingModel.getHorizontalScrollOffset();
        myScrollBarOrientation = type;
        myScrollPane.setLayout(type == VERTICAL_SCROLLBAR_LEFT ? new LeftHandScrollbarLayout() : new ScrollPaneLayout());
        getMarkupModel().updateErrorStripePanel();
        myScrollingModel.scrollHorizontally(currentHorOffset);
    }

    @Override
    public void setVerticalScrollbarVisible(boolean b) {
        myScrollPane.setVerticalScrollBarPolicy(
            b ? ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS : ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER
        );
    }

    @Override
    public void setFitContentHeight(boolean fit) {
        myFitContentHeight = fit;
        if (fit) {
            myScrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        }
    }

    @Override
    public void setHorizontalScrollbarVisible(boolean b) {
        myScrollPane.setHorizontalScrollBarPolicy(
            b ? ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED : ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        );
    }

    @Override
    public int getVerticalScrollbarOrientation() {
        return myScrollBarOrientation;
    }

    public boolean isMirrored() {
        return myScrollBarOrientation != EditorEx.VERTICAL_SCROLLBAR_RIGHT;
    }

    public JScrollBar getVerticalScrollBar() {
        return myVerticalScrollBar;
    }

    public JPanel getPanel() {
        return myPanel;
    }

    @MouseSelectionState
    private int getMouseSelectionState() {
        return myMouseSelectionState;
    }

    private void setMouseSelectionState(@MouseSelectionState int mouseSelectionState) {
        if (getMouseSelectionState() == mouseSelectionState) {
            return;
        }

        myMouseSelectionState = mouseSelectionState;
        myMouseSelectionChangeTimestamp = System.currentTimeMillis();

        myMouseSelectionStateAlarm.cancelAllRequests();
        if (myMouseSelectionState != MOUSE_SELECTION_STATE_NONE) {
            if (myMouseSelectionStateResetRunnable == null) {
                myMouseSelectionStateResetRunnable = () -> resetMouseSelectionState(null, null);
            }
            myMouseSelectionStateAlarm.addRequest(
                myMouseSelectionStateResetRunnable,
                Registry.intValue("editor.mouseSelectionStateResetTimeout"),
                Application.get().getModalityStateForComponent(myEditorComponent)
            );
        }
    }

    private void resetMouseSelectionState(@Nullable MouseEvent event, @Nullable EditorMouseEvent editorMouseEvent) {
        setMouseSelectionState(MOUSE_SELECTION_STATE_NONE);

        MouseEvent e = event != null ? event : myMouseMovedEvent;
        if (e != null) {
            validateMousePointer(e, editorMouseEvent);
        }
    }

    private void cancelAutoResetForMouseSelectionState() {
        myMouseSelectionStateAlarm.cancelAllRequests();
    }

    void replaceInputMethodText(InputMethodEvent e) {
        if (isReleased) {
            return;
        }
        getInputMethodRequests();
        myInputMethodRequestsHandler.replaceInputMethodText(e);
    }

    @RequiredUIAccess
    void inputMethodCaretPositionChanged(InputMethodEvent e) {
        if (isReleased) {
            return;
        }
        getInputMethodRequests();
        myInputMethodRequestsHandler.setInputMethodCaretPosition(e);
    }

    InputMethodRequests getInputMethodRequests() {
        if (myInputMethodRequestsHandler == null) {
            myInputMethodRequestsHandler = new MyInputMethodHandler();
            myInputMethodRequestsSwingWrapper = new MyInputMethodHandleSwingThreadWrapper(myInputMethodRequestsHandler);
        }
        return myInputMethodRequestsSwingWrapper;
    }

    @Override
    public boolean processKeyTyped(KeyEvent e) {
        myLastTypedActionTimestamp = -1;
        if (e.getID() != KeyEvent.KEY_TYPED) {
            return false;
        }
        char c = e.getKeyChar();
        if (UIUtil.isReallyTypedEvent(e)) { // Hack just like in javax.swing.text.DefaultEditorKit.DefaultKeyTypedAction
            myLastTypedActionTimestamp = e.getWhen();
            myLastTypedAction = Character.toString(c);
            processKeyTyped(c);
            return true;
        }
        else {
            return false;
        }
    }

    public void recordLatencyAwareAction(String actionId, long timestampMs) {
        myLastTypedActionTimestamp = timestampMs;
        myLastTypedAction = actionId;
    }

    void measureTypingLatency() {
        if (myLastTypedActionTimestamp != -1) {
            myLatencyPublisher.recordTypingLatency(this, myLastTypedAction, System.currentTimeMillis() - myLastTypedActionTimestamp);
            myLastTypedActionTimestamp = -1;
        }
    }

    public boolean isProcessingTypedAction() {
        return myLastTypedActionTimestamp != -1;
    }

    @RequiredUIAccess
    public void beforeModalityStateChanged() {
        ((DesktopScrollingModelImpl) myScrollingModel).beforeModalityStateChanged();
    }

    EditorDropHandler getDropHandler() {
        return myDropHandler;
    }

    @Override
    public void setDropHandler(EditorDropHandler dropHandler) {
        myDropHandler = dropHandler;
    }

    private EditorMouseEvent createEditorMouseEvent(MouseEvent e) {
        Point point = e.getPoint();
        EditorMouseEventArea area = getMouseEventArea(e);
        boolean inEditingArea = area == EditorMouseEventArea.EDITING_AREA;
        EditorLocation location = new EditorLocation(this, inEditingArea ? point : new Point(0, point.y));
        VisualPosition visualPosition = location.getVisualPosition();
        LogicalPosition logicalPosition = location.getLogicalPosition();
        int offset = location.getOffset();
        int relX = point.x - myEditorComponent.getInsets().left;
        Inlay<?> inlayCandidate = inEditingArea ? myInlayModel.getElementAt(location, true) : null;
        Inlay<?> inlay = inlayCandidate == null ||
            (inlayCandidate.getPlacement() == Inlay.Placement.BELOW_LINE ||
                inlayCandidate.getPlacement() == Inlay.Placement.ABOVE_LINE) &&
                inlayCandidate.getWidthInPixels() <= relX ? null : inlayCandidate;
        FoldRegion foldRegionCandidate = inEditingArea ? myFoldingModel.getFoldingPlaceholderAt(location, true) : null;
        FoldRegion foldRegion = foldRegionCandidate instanceof CustomFoldRegion &&
            ((CustomFoldRegion) foldRegionCandidate).getWidthInPixels() <= relX ? null : foldRegionCandidate;
        GutterIconRenderer gutterIconRenderer = inEditingArea ? null : myGutterComponent.getGutterRenderer(point);
        boolean overText = inlayCandidate == null &&
            (foldRegionCandidate == null || foldRegion != null) &&
            offsetToLogicalPosition(offset).equals(logicalPosition);
        InputDetails inputDetails = DesktopAWTInputDetails.convert(myPanel, e);
        return new EditorMouseEvent(this, e, inputDetails, e.isPopupTrigger(), area, offset, logicalPosition, visualPosition,
            overText, foldRegion, inlay, gutterIconRenderer);
    }

    private static class MyInputMethodHandleSwingThreadWrapper implements InputMethodRequests {
        private final InputMethodRequests myDelegate;

        private MyInputMethodHandleSwingThreadWrapper(InputMethodRequests delegate) {
            myDelegate = delegate;
        }

        @Override
        public Rectangle getTextLocation(TextHitInfo offset) {
            return execute(() -> myDelegate.getTextLocation(offset));
        }

        @Override
        public TextHitInfo getLocationOffset(int x, int y) {
            return execute(() -> myDelegate.getLocationOffset(x, y));
        }

        @Override
        public int getInsertPositionOffset() {
            return execute(myDelegate::getInsertPositionOffset);
        }

        @Override
        public AttributedCharacterIterator getCommittedText(
            int beginIndex,
            int endIndex,
            AttributedCharacterIterator.Attribute[] attributes
        ) {
            return execute(() -> myDelegate.getCommittedText(beginIndex, endIndex, attributes));
        }

        @Override
        public int getCommittedTextLength() {
            return execute(myDelegate::getCommittedTextLength);
        }

        @Override
        public AttributedCharacterIterator cancelLatestCommittedText(AttributedCharacterIterator.@Nullable Attribute[] attributes) {
            return null;
        }

        @Override
        public AttributedCharacterIterator getSelectedText(AttributedCharacterIterator.Attribute[] attributes) {
            return execute(() -> myDelegate.getSelectedText(attributes));
        }

        private static <T> T execute(Supplier<T> computable) {
            return UIUtil.invokeAndWaitIfNeeded(computable);
        }
    }

    private class MyInputMethodHandler implements InputMethodRequests {
        private String composedText;
        private ProperTextRange composedTextRange;

        @Override
        public Rectangle getTextLocation(TextHitInfo offset) {
            if (isDisposed()) {
                return new Rectangle();
            }
            Point caret = logicalPositionToXY(getCaretModel().getLogicalPosition());
            Rectangle r = new Rectangle(caret, new Dimension(1, getLineHeight()));
            Point p = getLocationOnScreen(getContentComponent());
            r.translate(p.x, p.y);
            return r;
        }

        @Override
        public @Nullable TextHitInfo getLocationOffset(int x, int y) {
            if (composedText != null) {
                Point p = getLocationOnScreen(getContentComponent());
                p.x = x - p.x;
                p.y = y - p.y;
                int pos = logicalPositionToOffset(xyToLogicalPosition(p));
                if (composedTextRange.containsOffset(pos)) {
                    return TextHitInfo.leading(pos - composedTextRange.getStartOffset());
                }
            }
            return null;
        }

        private Point getLocationOnScreen(Component component) {
            Point location = new Point();
            SwingUtilities.convertPointToScreen(location, component);
            if (LOG.isDebugEnabled() && !component.isShowing()) {
                Class<?> type = component.getClass();
                Component parent = component.getParent();
                while (parent != null && !parent.isShowing()) {
                    type = parent.getClass();
                    parent = parent.getParent();
                }
                String message = type.getName() + " is not showing";
                if (parent != null) {
                    message += " on visible  " + parent.getClass().getName();
                }
                LOG.debug(message);
            }
            return location;
        }

        @Override
        public int getInsertPositionOffset() {
            int composedStartIndex = 0;
            int composedEndIndex = 0;
            if (composedText != null) {
                composedStartIndex = composedTextRange.getStartOffset();
                composedEndIndex = composedTextRange.getEndOffset();
            }

            int caretIndex = getCaretModel().getOffset();

            if (caretIndex < composedStartIndex) {
                return caretIndex;
            }
            if (caretIndex < composedEndIndex) {
                return composedStartIndex;
            }
            return caretIndex - (composedEndIndex - composedStartIndex);
        }

        private String getText(int startIdx, int endIdx) {
            if (startIdx >= 0 && endIdx > startIdx) {
                CharSequence chars = getDocument().getImmutableCharSequence();
                return chars.subSequence(startIdx, endIdx).toString();
            }

            return "";
        }

        @Override
        public AttributedCharacterIterator getCommittedText(
            int beginIndex,
            int endIndex,
            AttributedCharacterIterator.Attribute[] attributes
        ) {
            int composedStartIndex = 0;
            int composedEndIndex = 0;
            if (composedText != null) {
                composedStartIndex = composedTextRange.getStartOffset();
                composedEndIndex = composedTextRange.getEndOffset();
            }

            String committed;
            if (beginIndex < composedStartIndex) {
                if (endIndex <= composedStartIndex) {
                    committed = getText(beginIndex, endIndex - beginIndex);
                }
                else {
                    int firstPartLength = composedStartIndex - beginIndex;
                    committed = getText(beginIndex, firstPartLength) + getText(composedEndIndex, endIndex - beginIndex - firstPartLength);
                }
            }
            else {
                committed = getText(beginIndex + composedEndIndex - composedStartIndex, endIndex - beginIndex);
            }

            return new AttributedString(committed).getIterator();
        }

        @Override
        public int getCommittedTextLength() {
            int length = getDocument().getTextLength();
            if (composedText != null) {
                length -= composedText.length();
            }
            return length;
        }

        @Override
        public AttributedCharacterIterator cancelLatestCommittedText(AttributedCharacterIterator.@Nullable Attribute[] attributes) {
            return null;
        }

        @Override
        public AttributedCharacterIterator getSelectedText(AttributedCharacterIterator.@Nullable Attribute[] attributes) {
            if (myCharKeyPressed) {
                myNeedToSelectPreviousChar = true;
            }
            String text = getSelectionModel().getSelectedText();
            return text == null ? null : new AttributedString(text).getIterator();
        }

        private void createComposedString(int composedIndex, AttributedCharacterIterator text) {
            StringBuffer strBuf = new StringBuffer();

            // create attributed string with no attributes
            for (char c = text.setIndex(composedIndex); c != CharacterIterator.DONE; c = text.next()) {
                strBuf.append(c);
            }

            composedText = new String(strBuf);
        }

        @RequiredUIAccess
        private void setInputMethodCaretPosition(InputMethodEvent e) {
            if (composedText != null) {
                int dot = composedTextRange.getStartOffset();

                TextHitInfo caretPos = e.getCaret();
                if (caretPos != null) {
                    dot += caretPos.getInsertionIndex();
                }

                getCaretModel().moveToOffset(dot);
                getScrollingModel().scrollToCaret(ScrollType.RELATIVE);
            }
        }

        private boolean hasRelevantCommittedText(InputMethodEvent e) {
            if (e.getCommittedCharacterCount() <= 0) {
                return false;
            }
            AttributedCharacterIterator text = e.getText();
            return text == null || text.first() != 0xA5 /* Yen character */;
        }

        private void replaceInputMethodText(InputMethodEvent e) {
            if (myNeedToSelectPreviousChar && Platform.current().os().isMac()
                && (Registry.is("ide.mac.pressAndHold.brute.workaround") || Registry.is("ide.mac.pressAndHold.workaround")
                && (hasRelevantCommittedText(e) || e.getCaret() == null))) {
                // This is required to support input of accented characters using press-and-hold method (http://support.apple.com/kb/PH11264).
                // JDK currently properly supports this functionality only for TextComponent/JTextComponent descendants.
                // For our editor component we need this workaround.
                // After https://bugs.openjdk.java.net/browse/JDK-8074882 is fixed, this workaround should be replaced with a proper solution.
                myNeedToSelectPreviousChar = false;
                getCaretModel().runForEachCaret(caret -> {
                    int caretOffset = caret.getOffset();
                    if (caretOffset > 0) {
                        caret.setSelection(caretOffset - 1, caretOffset);
                    }
                });
            }

            int commitCount = e.getCommittedCharacterCount();
            AttributedCharacterIterator text = e.getText();

            // old composed text deletion
            Document doc = getDocument();

            if (composedText != null) {
                if (!isViewer() && doc.isWritable()) {
                    CommandProcessor.getInstance().newCommand()
                        .project(myProject)
                        .document(getDocument())
                        .groupId(getDocument())
                        .inUndoTransparentAction()
                        .inWriteAction()
                        .run(() -> {
                            int docLength = doc.getTextLength();
                            ProperTextRange range = composedTextRange.intersection(new TextRange(0, docLength));
                            if (range != null) {
                                doc.deleteString(range.getStartOffset(), range.getEndOffset());
                            }
                        });
                }
                composedText = null;
            }

            if (text != null) {
                text.first();

                // committed text insertion
                if (commitCount > 0) {
                    for (char c = text.current(); commitCount > 0; c = text.next(), commitCount--) {
                        if (c >= 0x20 && c != 0x7F) { // Hack just like in javax.swing.text.DefaultEditorKit.DefaultKeyTypedAction
                            processKeyTyped(c);
                        }
                    }
                }

                // new composed text insertion
                if (!isViewer() && doc.isWritable()) {
                    int composedTextIndex = text.getIndex();
                    if (composedTextIndex < text.getEndIndex()) {
                        createComposedString(composedTextIndex, text);

                        CommandProcessor.getInstance().newCommand()
                            .project(myProject)
                            .document(getDocument())
                            .groupId(getDocument())
                            .inUndoTransparentAction()
                            .inWriteAction()
                            .run(() -> EditorModificationUtil.insertStringAtCaret(DesktopEditorImpl.this, composedText, false, false));

                        composedTextRange = ProperTextRange.from(getCaretModel().getOffset(), composedText.length());
                    }
                }
            }
        }
    }

    /**
     * A press, a drag or a release while input given before it still waits - for a background write action to let go of
     * write-intent - runs after that input: moving the caret first would put the waiting input where the user clicked. The point of
     * the event is kept on the character it was made on, so text that input inserts before it moves it along.
     *
     * @return true when the event is left for later
     */
    @RequiredUIAccess
    private boolean runAfterPendingInput(MouseEvent e, Consumer<MouseEvent> handler) {
        ApplicationEx application = (ApplicationEx) Application.get();
        if (!application.isInputPending() || application.isInsideInput()) {
            return false;
        }

        // the gutter shares the vertical coordinates of the text, but not the horizontal ones
        boolean inGutter = e.getComponent() == myGutterComponent;
        int offset = logicalPositionToOffset(xyToLogicalPosition(new Point(inGutter ? 0 : e.getX(), e.getY())));
        Point anchor = offsetToXY(offset);
        RangeMarker marker = myDocument.createRangeMarker(offset, offset);
        application.runInput(UIAccess.current(), () -> {
            try {
                if (isReleased) {
                    return;
                }
                Point moved = marker.isValid() ? offsetToXY(marker.getStartOffset()) : anchor;
                int x = inGutter ? e.getX() : e.getX() + moved.x - anchor.x;
                int y = e.getY() + moved.y - anchor.y;
                handler.accept(new MouseEvent(
                    e.getComponent(),
                    e.getID(),
                    e.getWhen(),
                    e.getModifiersEx(),
                    x,
                    y,
                    e.getClickCount(),
                    e.isPopupTrigger(),
                    e.getButton()
                ));
            }
            finally {
                marker.dispose();
            }
        });
        return true;
    }

    private class MyMouseAdapter extends MouseAdapter {
        @Override
        @RequiredUIAccess
        public void mousePressed(MouseEvent e) {
            requestFocus();
            if (runAfterPendingInput(e, this::mousePressed)) {
                return;
            }
            if (SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger() && myLineFrameResize.pressed(e.getY())) {
                myLineFrameTooltip.hideTooltip();
                e.consume();
                return;
            }
            runMousePressedCommand(e);
        }

        @Override
        @RequiredUIAccess
        public void mouseReleased(MouseEvent e) {
            if (runAfterPendingInput(e, this::mouseReleased)) {
                return;
            }
            myMousePressArea = null;
            myLastMousePressedLocation = null;
            if (myLineFrameResize.released()) {
                e.consume();
                return;
            }
            runMouseReleasedCommand(e);
            if (!e.isConsumed() && myMousePressedEvent != null && !myMousePressedEvent.isConsumed()
                && Math.abs(e.getX() - myMousePressedEvent.getX()) < EditorImplUtil.getSpaceWidth(Font.PLAIN, DesktopEditorImpl.this)
                && Math.abs(e.getY() - myMousePressedEvent.getY()) < getLineHeight()) {
                runMouseClickedCommand(e);
            }
        }

        @Override
        public void mouseEntered(MouseEvent e) {
            runMouseEnteredCommand(e);
        }

        @Override
        public void mouseExited(MouseEvent e) {
            myLineFrameResize.exited();
            myLineFrameTooltip.hideTooltip();
            runMouseExitedCommand(e);
            EditorMouseEvent event = createEditorMouseEvent(e);
            if (event.getArea() == EditorMouseEventArea.LINE_MARKERS_AREA) {
                myGutterComponent.mouseExited(e);
            }
        }

        @RequiredUIAccess
        private void runMousePressedCommand(MouseEvent e) {
            myLastPressWasAtBlockInlay = false;
            myLastMousePressedLocation = xyToLogicalPosition(e.getPoint());
            myCaretStateBeforeLastPress = isToggleCaretEvent(e) ? myCaretModel.getCaretsAndSelections() : Collections.emptyList();
            myCurrentDragIsSubstantial = false;
            myDragStarted = false;
            clearDnDContext();

            boolean forceProcessing = false;
            myMousePressedEvent = e;
            EditorMouseEvent event = createEditorMouseEvent(e);

            myExpectedCaretOffset = logicalPositionToOffset(myLastMousePressedLocation);
            try {
                for (EditorMouseListener mouseListener : myMouseListeners) {
                    boolean wasConsumed = event.isConsumed();
                    mouseListener.mousePressed(event);
                    //noinspection deprecation
                    if (!wasConsumed && event.isConsumed() && mouseListener instanceof EditorPopupHandler) {
                        // compatibility with legacy code, this logic should be removed along with EditorPopupHandler
                        forceProcessing = true;
                    }
                    if (isReleased) {
                        return;
                    }
                }
            }
            finally {
                myExpectedCaretOffset = -1;
            }

            if (event.getArea() == EditorMouseEventArea.LINE_MARKERS_AREA
                || event.getArea() == EditorMouseEventArea.FOLDING_OUTLINE_AREA && !isInsideGutterWhitespaceArea(e)) {
                myDragOnGutterSelectionStartLine = AWTEditorUtil.yPositionToLogicalLine(DesktopEditorImpl.this, e);
            }

            if (event.isConsumed() && !forceProcessing) {
                return;
            }

            if (myCommandProcessor != null) {
                myCommandProcessor.newCommand()
                    .project(myProject)
                    .document(getDocument())
                    .groupId(DocCommandGroupId.noneGroupId(getDocument()))
                    .run(() -> {
                        if (processMousePressed(e) && myProject != null && !myProject.isDefault()) {
                            IdeDocumentHistory.getInstance(myProject).includeCurrentCommandAsNavigation();
                        }
                    });
            }
            else {
                processMousePressed(e);
            }

            invokePopupIfNeeded(event);
        }

        private void runMouseClickedCommand(MouseEvent e) {
            EditorMouseEvent event = createEditorMouseEvent(e);
            for (EditorMouseListener listener : myMouseListeners) {
                listener.mouseClicked(event);
                if (isReleased) {
                    return;
                }
                if (event.isConsumed()) {
                    e.consume();
                    return;
                }
            }
        }

        @RequiredUIAccess
        private void runMouseReleasedCommand(MouseEvent e) {
            myMultiSelectionInProgress = false;
            myDragOnGutterSelectionStartLine = -1;
            myScrollingTimer.stop();

            if (e.isConsumed()) {
                return;
            }

            EditorMouseEvent event = createEditorMouseEvent(e);
            for (EditorMouseListener listener : myMouseListeners) {
                listener.mouseReleased(event);
                if (isReleased || event.isConsumed()) {
                    return;
                }
            }

            invokePopupIfNeeded(event);
            if (event.isConsumed()) {
                return;
            }

            if (myCommandProcessor != null) {
                myCommandProcessor.newCommand()
                    .project(myProject)
                    .document(getDocument())
                    .groupId(DocCommandGroupId.noneGroupId(getDocument()))
                    .run(() -> processMouseReleased(e));
            }
            else {
                processMouseReleased(e);
            }
        }

        private void runMouseEnteredCommand(MouseEvent e) {
            EditorMouseEvent event = createEditorMouseEvent(e);
            for (EditorMouseListener listener : myMouseListeners) {
                listener.mouseEntered(event);
                if (isReleased) {
                    return;
                }
                if (event.isConsumed()) {
                    e.consume();
                    return;
                }
            }
        }

        private void runMouseExitedCommand(MouseEvent e) {
            EditorMouseEvent event = createEditorMouseEvent(e);
            for (EditorMouseListener listener : myMouseListeners) {
                listener.mouseExited(event);
                if (isReleased) {
                    return;
                }
                if (event.isConsumed()) {
                    e.consume();
                    return;
                }
            }
        }

        @RequiredUIAccess
        private boolean processMousePressed(MouseEvent e) {
            if (myMouseSelectionState != MOUSE_SELECTION_STATE_NONE
                && System.currentTimeMillis() - myMouseSelectionChangeTimestamp > Registry.intValue(
                "editor.mouseSelectionStateResetTimeout")) {
                resetMouseSelectionState(e, null);
            }

            int x = e.getX();
            int y = e.getY();

            if (x < 0) x = 0;
            if (y < 0) y = 0;

            EditorMouseEventArea eventArea = getMouseEventArea(e);
            myMousePressArea = eventArea;
            if (eventArea == EditorMouseEventArea.FOLDING_OUTLINE_AREA) {
                FoldRegion range = myGutterComponent.findFoldingAnchorAt(x, y);
                if (range != null) {
                    boolean expansion = !range.isExpanded();
                    //UIEventLogger.EditorFoldingIconClicked.log(expansion, e.isAltDown());

                    int scrollShift = expansion ? 0 : visualLineToY(yToVisualLine(y)) - getScrollingModel().getVerticalScrollOffset();
                    getFoldingModel().runBatchFoldingOperation(() -> {
                        range.setExpanded(expansion);
                        if (e.isAltDown()) {
                            for (FoldRegion region : myFoldingModel.getAllFoldRegions()) {
                                if (region.getStartOffset() >= range.getStartOffset() && region.getEndOffset() <= range.getEndOffset()) {
                                    region.setExpanded(expansion);
                                }
                            }
                        }
                    }, true, false);
                    if (!expansion) {
                        int newY = visualLineToY(offsetToVisualLine(range.getStartOffset()));
                        EditorInternalUtil.runWithAnimationDisabled(DesktopEditorImpl.this, () -> myScrollingModel.scrollVertically(newY - scrollShift));
                    }
                    myGutterComponent.updateSize();
                    validateMousePointer(e, null);
                    e.consume();
                    return false;
                }
            }

            if (e.getSource() == myGutterComponent) {
                if (!tweakSelectionIfNecessary(e)) {
                    myGutterComponent.mousePressed(e);
                }
                if (e.isConsumed()) return false;
                x = 0;
            }

            Caret selectionCaret = null;
            int oldSelectionStart = mySelectionModel.getLeadSelectionOffset();

            int oldStart = mySelectionModel.getSelectionStart();
            int oldEnd = mySelectionModel.getSelectionEnd();

            LogicalPosition oldBlockStart = null;

            if (isColumnMode()) {
                List<CaretState> caretsAndSelections = getCaretModel().getCaretsAndSelections();

                CaretState originalCaret = caretsAndSelections.get(0);
                oldBlockStart = Objects.equals(originalCaret.getCaretPosition(), originalCaret.getSelectionEnd())
                    ? originalCaret.getSelectionStart()
                    : originalCaret.getSelectionEnd();
            }

            boolean toggleCaret = e.getSource() != myGutterComponent && isToggleCaretEvent(e);
            boolean lastPressCreatedCaret = myLastPressCreatedCaret;
            if (e.getClickCount() == 1) {
                myLastPressCreatedCaret = false;
            }
            myLastPressWasAtBlockInlay =
                eventArea == EditorMouseEventArea.EDITING_AREA && hasBlockInlay(e.getPoint());
            boolean clickOnBreakpointOverLineNumbers =
                eventArea == EditorMouseEventArea.LINE_NUMBERS_AREA && ExperimentalUI.isNewUI() && BreakpointEditorUtil.isBreakPointsOnLineNumbers();
            // Don't move the caret when the mouse is pressed in the gutter line markers area
            // (a place where breakpoints, 'override'/'implements' and other icons are drawn) or in the "annotations" area.
            //
            // For example, we don't want to change the caret position
            // when the user sets a new breakpoint by clicking at the 'line markers' area.
            // Also, don't move the caret when the context menu for an inlay is invoked.
            //
            // Also, don't move the caret too early if mouse pressed over line numbers area,
            // the user might just set a new breakpoint and not selecting lines.
            boolean moveCaret = (eventArea == EditorMouseEventArea.LINE_NUMBERS_AREA && !clickOnBreakpointOverLineNumbers) ||
                isInsideGutterWhitespaceArea(e) ||
                eventArea == EditorMouseEventArea.EDITING_AREA && !myLastPressWasAtBlockInlay;
            assert !(moveCaret && clickOnBreakpointOverLineNumbers);
            // We don't know which caret we want to work with yet
            VisualPosition visualPosition = getTargetPosition(x, y, true, null);
            if (clickOnBreakpointOverLineNumbers) {
                // However, we should save the information about the first position to correctly initiate drag,
                // if the user needs it instead of breakpoint setting.
                mySuppressedByBreakpointsLastPressPosition = visualPosition;
            }
            else if (moveCaret) {
                mySuppressedByBreakpointsLastPressPosition = null;
                LogicalPosition pos = visualToLogicalPosition(visualPosition);
                if (toggleCaret) {
                    Caret caret = getCaretModel().getCaretAt(visualPosition);
                    if (e.getClickCount() == 1) {
                        if (caret == null) {
                            myLastPressCreatedCaret = !EditorUtil.checkMaxCarets(DesktopEditorImpl.this) && getCaretModel().addCaret(visualPosition) != null;
                        }
                        else {
                            getCaretModel().removeCaret(caret);
                        }
                    }
                    else if (e.getClickCount() == 3 && lastPressCreatedCaret) {
                        getCaretModel().moveToVisualPosition(visualPosition);
                    }
                }
                else if (e.getSource() != myGutterComponent && isCreateRectangularSelectionEvent(e)) {
                    CaretState anchorCaretState = myCaretModel.getCaretsAndSelections().get(0);
                    LogicalPosition anchor = Objects.equals(anchorCaretState.getCaretPosition(), anchorCaretState.getSelectionStart()) ?
                        anchorCaretState.getSelectionEnd() : anchorCaretState.getSelectionStart();
                    if (anchor == null) anchor = myCaretModel.getLogicalPosition();
                    mySelectionModel.setBlockSelection(anchor, pos);
                }
                else {
                    selectionCaret = eventArea == EditorMouseEventArea.EDITING_AREA &&
                        SwingUtilities.isRightMouseButton(e) &&
                        getCaretModel().getCaretCount() > 1
                        ? getSelectionCaret(pos) : null;
                    if (selectionCaret == null) {
                        getCaretModel().removeSecondaryCarets();
                        getCaretModel().moveToVisualPosition(visualPosition);
                    }
                    else {
                        selectionCaret.moveToVisualPosition(visualPosition);
                    }
                }
            }

            if (e.isPopupTrigger()) return false;

            requestFocus();

            int caretOffset = getCaretModel().getOffset();

            int newStart = mySelectionModel.getSelectionStart();
            int newEnd = mySelectionModel.getSelectionEnd();

            Point p = new Point(x, y);
            myMouseSelectedRegion = myFoldingModel.getFoldingPlaceholderAt(p);
            myKeepSelectionOnMousePress = selectionCaret != null ||
                mySelectionModel.hasSelection() &&
                    caretOffset >= mySelectionModel.getSelectionStart() &&
                    caretOffset <= mySelectionModel.getSelectionEnd() &&
                    !isPointAfterSelectionEnd(p) &&
                    (SwingUtilities.isLeftMouseButton(e) && mySettings.isDndEnabled() ||
                        SwingUtilities.isRightMouseButton(e));

            boolean isNavigation = oldStart == oldEnd && newStart == newEnd && oldStart != newStart;
            if (eventArea == EditorMouseEventArea.LINE_NUMBERS_AREA && e.getClickCount() == 1) {
                if (clickOnBreakpointOverLineNumbers) {
                    //do nothing here and set/unset a breakpoint if possible in XLineBreakpointManager
                    return false;
                }
                else {
                    // Move the caret to the end of the selection, that is, the beginning of the next line.
                    // This is more consistent with the caret placement on "Extend line selection" and on dragging through the line numbers area.
                    selectLineAtCaret(true);
                }
                return isNavigation;
            }

            if (moveCaret) {
                if (e.isShiftDown() && !e.isControlDown() && !e.isAltDown() && !e.isMetaDown()) {
                    if (oldBlockStart != null) {
                        mySelectionModel.setBlockSelection(oldBlockStart, getCaretModel().getLogicalPosition());
                    }
                    else {
                        int startToUse;
                        if (getMouseSelectionState() != MOUSE_SELECTION_STATE_NONE) {
                            if (caretOffset < mySavedSelectionStart) {
                                startToUse = mySavedSelectionEnd;
                            }
                            else {
                                startToUse = mySavedSelectionStart;
                            }
                        }
                        else {
                            startToUse = oldSelectionStart;
                            if (mySelectionModel.isUnknownDirection() && caretOffset > startToUse) {
                                startToUse = Math.min(oldStart, oldEnd);
                            }
                        }
                        mySelectionModel.setSelection(startToUse, caretOffset);
                    }
                }
                else if (!myKeepSelectionOnMousePress && getSelectionModel().hasSelection()
                    && !isCreateRectangularSelectionEvent(e) && e.getClickCount() == 1) {
                    if (!toggleCaret) {
                        setMouseSelectionState(MOUSE_SELECTION_STATE_NONE);
                        mySelectionModel.setSelection(caretOffset, caretOffset);
                    }
                }
                else if (e.getButton() == MouseEvent.BUTTON1
                    && (eventArea == EditorMouseEventArea.EDITING_AREA || eventArea == EditorMouseEventArea.LINE_NUMBERS_AREA)
                    && (!toggleCaret || lastPressCreatedCaret)
                    && !(myMouseSelectedRegion instanceof CustomFoldRegion)) {
                    switch (e.getClickCount()) {
                        case 2:
                            selectWordAtCaret(mySettings.isMouseClickSelectionHonorsCamelWords() && mySettings.isCamelWords());
                            break;

                        case 3:
                            if (eventArea == EditorMouseEventArea.EDITING_AREA &&
                                HONOR_CAMEL_HUMPS_ON_TRIPLE_CLICK && mySettings.isCamelWords()) {
                                // We want to differentiate between triple and quadruple clicks when 'select by camel humps' is on. The former
                                // is assumed to select 'hump' while the latter points to the whole word.
                                selectWordAtCaret(false);
                                break;
                            }
                            //noinspection fallthrough
                        case 4:
                            // Triple and quadruple clicks on the line number reset the selection to a single line,
                            // except that in this case we keep the caret at the beginning of this line, not the next line.
                            selectLineAtCaret(false);
                            mySelectionModel.setUnknownDirection(true);
                            break;
                    }
                }
            }

            return isNavigation;
        }

        private boolean isPointAfterSelectionEnd(Point p) {
            VisualPosition selectionEndPosition = myCaretModel.getCurrentCaret().getSelectionEndPosition();
            Point selectionEnd = visualPositionToXY(selectionEndPosition);
            return p.y >= selectionEnd.y + getLineHeight() ||
                p.y >= selectionEnd.y && p.x > selectionEnd.x && xyToVisualPosition(p).column > selectionEndPosition.column;
        }

        private Caret getSelectionCaret(LogicalPosition logicalPosition) {
            int offset = logicalPositionToOffset(logicalPosition);
            for (Caret caret : getCaretModel().getAllCarets()) {
                if (offset >= caret.getSelectionStart() && offset <= caret.getSelectionEnd()) {
                    return caret;
                }
            }
            return null;
        }
    }

    private static boolean isColumnSelectionDragEvent(MouseEvent e) {
        return isMouseActionEvent(e, IdeActions.ACTION_EDITOR_CREATE_RECTANGULAR_SELECTION_ON_MOUSE_DRAG);
    }

    private static boolean isToggleCaretEvent(MouseEvent e) {
        return isMouseActionEvent(e, IdeActions.ACTION_EDITOR_ADD_OR_REMOVE_CARET) || isAddRectangularSelectionEvent(e);
    }

    private static boolean isAddRectangularSelectionEvent(MouseEvent e) {
        return isMouseActionEvent(e, IdeActions.ACTION_EDITOR_ADD_RECTANGULAR_SELECTION_ON_MOUSE_DRAG);
    }

    private static boolean isCreateRectangularSelectionEvent(MouseEvent e) {
        return isMouseActionEvent(e, IdeActions.ACTION_EDITOR_CREATE_RECTANGULAR_SELECTION);
    }

    private static boolean isMouseActionEvent(MouseEvent e, String actionId) {
        KeymapManager keymapManager = KeymapManager.getInstance();
        if (keymapManager == null) {
            return false;
        }
        Keymap keymap = keymapManager.getActiveKeymap();
        MouseShortcut mouseShortcut = KeymapUtil.createMouseShortcut(e);
        String[] mappedActions = keymap.getActionIds(mouseShortcut);
        if (!ArrayUtil.contains(actionId, mappedActions)) {
            return false;
        }
        if (mappedActions.length < 2 || e.getID() == MouseEvent.MOUSE_DRAGGED /* 'normal' actions are not invoked on mouse drag */) {
            return true;
        }
        ActionManager actionManager = ActionManager.getInstance();
        for (String mappedActionId : mappedActions) {
            if (actionId.equals(mappedActionId)) {
                continue;
            }
            AnAction action = actionManager.getAction(mappedActionId);
            AnActionEvent actionEvent = AnActionEvent.createFromAnAction(
                action,
                e,
                ActionPlaces.MAIN_MENU,
                DataManager.getInstance().getDataContext(e.getComponent())
            );
            if (ActionImplUtil.lastUpdateAndCheckDumb(action, actionEvent, false)) {
                return false;
            }
        }
        return true;
    }

    private void selectWordAtCaret(boolean honorCamelCase) {
        mySelectionModel.selectWordAtCaret(honorCamelCase);
        setMouseSelectionState(MOUSE_SELECTION_STATE_WORD_SELECTED);
        mySavedSelectionStart = mySelectionModel.getSelectionStart();
        mySavedSelectionEnd = mySelectionModel.getSelectionEnd();
        getCaretModel().moveToOffset(mySavedSelectionEnd);
    }

    /**
     * Allows to answer if given event should tweak editor selection.
     *
     * @param e event for occurred mouse action
     * @return {@code true} if action that produces given event will trigger editor selection change; {@code false} otherwise
     */
    private boolean tweakSelectionEvent(MouseEvent e) {
        return getSelectionModel().hasSelection()
            && e.getButton() == MouseEvent.BUTTON1
            && e.isShiftDown()
            && getMouseEventArea(e) == EditorMouseEventArea.LINE_NUMBERS_AREA;
    }

    /**
     * Checks if editor selection should be changed because of click at the given point at gutter and proceeds if necessary.
     * <p/>
     * The main idea is that selection can be changed during left mouse clicks on the gutter line numbers area with hold
     * {@code Shift} button. The selection should be adjusted if necessary.
     *
     * @param e event for mouse click on gutter area
     * @return {@code true} if editor's selection is changed because of the click; {@code false} otherwise
     */
    private boolean tweakSelectionIfNecessary(MouseEvent e) {
        if (!tweakSelectionEvent(e)) {
            return false;
        }

        int startSelectionOffset = getSelectionModel().getSelectionStart();
        int startVisLine = offsetToVisualLine(startSelectionOffset);

        int endSelectionOffset = getSelectionModel().getSelectionEnd();
        int endVisLine = offsetToVisualLine(endSelectionOffset - 1);

        int clickVisLine = yToVisualLine(e.getPoint().y);

        if (clickVisLine < startVisLine) {
            // Expand selection at backward direction.
            int startOffset = logicalPositionToOffset(visualToLogicalPosition(new VisualPosition(clickVisLine, 0)));
            getSelectionModel().setSelection(startOffset, endSelectionOffset);
            getCaretModel().moveToOffset(startOffset);
        }
        else if (clickVisLine > endVisLine) {
            // Expand selection at forward direction.
            int endLineOffset = EditorImplUtil.getVisualLineEndOffset(this, clickVisLine);
            getSelectionModel().setSelection(getSelectionModel().getSelectionStart(), endLineOffset);
            getCaretModel().moveToOffset(endLineOffset, true);
        }
        else if (startVisLine == endVisLine) {
            // Remove selection
            getSelectionModel().removeSelection();
        }
        else if (getSelectionModel().getLeadSelectionOffset() == endSelectionOffset) {
            // Reduce selection in backward direction.
            if (clickVisLine == startVisLine) {
                clickVisLine++;
            }
            int startOffset = logicalPositionToOffset(visualToLogicalPosition(new VisualPosition(clickVisLine, 0)));
            getSelectionModel().setSelection(startOffset, endSelectionOffset);
            getCaretModel().moveToOffset(startOffset);
        }
        else {
            // Reduce selection is forward direction.
            if (clickVisLine == endVisLine) {
                clickVisLine--;
            }
            int endLineOffset = EditorImplUtil.getVisualLineEndOffset(this, clickVisLine);
            getSelectionModel().setSelection(startSelectionOffset, endLineOffset);
            getCaretModel().moveToOffset(endLineOffset);
        }
        e.consume();
        return true;
    }

    /**
     * Enter click-and-drag selection mode: select lines only.
     */
    private void selectLineAtCaret(boolean moveToEnd) {
        Caret caret = getCaretModel().getCurrentCaret();
        caret.selectLineAtCaret();
        setMouseSelectionState(MOUSE_SELECTION_STATE_LINE_SELECTED);
        mySavedSelectionStart = caret.getSelectionStart();
        mySavedSelectionEnd = caret.getSelectionEnd();
        if (moveToEnd) {
            caret.moveToOffset(mySavedSelectionEnd);
        }
    }

    boolean useEditorAntialiasing() {
        return myUseEditorAntialiasing;
    }

    @Override
    public void setUseEditorAntialiasing(boolean value) {
        myUseEditorAntialiasing = value;
    }

    private class MyMouseMotionListener implements MouseMotionListener {
        @Override
        @RequiredUIAccess
        public void mouseDragged(MouseEvent e) {
            if (runAfterPendingInput(e, this::mouseDragged)) {
                return;
            }
            if (myDraggedRange != null || myGutterComponent.myDnDInProgress) {
                return; // on Mac we receive events even if drag-n-drop is in progress
            }
            if (myLineFrameResize.dragged(e.getY())) {
                return;
            }
            validateMousePointer(e, null);
            EditorMouseEvent event = createEditorMouseEvent(e);

            for (EditorMouseMotionListener listener : myMouseMotionListeners) {
                listener.mouseDragged(event);
                if (isReleased) {
                    return;
                }
            }

            if (event.isConsumed()) {
                return;
            }

            runMouseDraggedCommand(e);
            if (event.getArea() == EditorMouseEventArea.LINE_MARKERS_AREA) {
                myGutterComponent.mouseDragged(e);
            }
        }

        @Override
        @RequiredUIAccess
        public void mouseMoved(MouseEvent e) {
            EditorMouseEvent event = createEditorMouseEvent(e);

            if (getMouseSelectionState() != MOUSE_SELECTION_STATE_NONE) {
                if (myMousePressedEvent != null && myMousePressedEvent.getComponent() == e.getComponent()) {
                    Point lastPoint = myMousePressedEvent.getPoint();
                    Point point = e.getPoint();
                    int deadZone = Registry.intValue("editor.mouseSelectionStateResetDeadZone");
                    if (Math.abs(lastPoint.x - point.x) >= deadZone || Math.abs(lastPoint.y - point.y) >= deadZone) {
                        resetMouseSelectionState(e, event);
                    }
                }
                else {
                    validateMousePointer(e, event);
                }
            }
            else {
                validateMousePointer(e, event);
            }

            myMouseMovedEvent = e;

            if (e.getSource() == myGutterComponent) {
                myGutterComponent.mouseMoved(e);
            }

            updateLineFrameEdge(e);

            for (EditorMouseMotionListener listener : myMouseMotionListeners) {
                listener.mouseMoved(event);
                if (isReleased) {
                    return;
                }
            }
        }

        @RequiredUIAccess
        private void updateLineFrameEdge(MouseEvent e) {
            LineFrameEdgeHit hit = myLineFrameResize.moved(e.getY());
            if (hit == null) {
                myLineFrameTooltip.hideTooltip();
                return;
            }
            if (e.getSource() == myGutterComponent && hit.resize().enabled()) {
                UIUtil.setCursor(myGutterComponent, Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
            }
            myLineFrameTooltip.showTooltip(e.getComponent(), e.getPoint(), hit.resize().tooltip().get());
        }
    }

    private static class ExplosionPainter extends AbstractPainter {
        private final Point myExplosionLocation;
        private final Image myImage;
       
        private final Disposable myPainterListenersDisposable;

        private static final long TIME_PER_FRAME = 30;
        private final int myWidth;
        private final int myHeight;
        private long lastRepaintTime = System.currentTimeMillis();
        private int frameIndex;
        private static final int TOTAL_FRAMES = 8;

        private final AtomicBoolean nrp = new AtomicBoolean(true);

        ExplosionPainter(Point explosionLocation, Image image, Disposable painterListenersDisposable) {
            myExplosionLocation = new Point(explosionLocation.x, explosionLocation.y);
            myImage = image;
            myPainterListenersDisposable = painterListenersDisposable;
            myWidth = myImage.getWidth(null);
            myHeight = myImage.getHeight(null);
        }

        @Override
        public void executePaint(Component component, Graphics2D g) {
            if (!nrp.get()) {
                return;
            }

            long currentTimeMillis = System.currentTimeMillis();

            float alpha = 1 - (float) frameIndex / TOTAL_FRAMES;
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            Image scaledImage = ImageUtil.scaleImage(myImage, alpha);

            int x = myExplosionLocation.x - scaledImage.getWidth(null) / 2;
            int y = myExplosionLocation.y - scaledImage.getHeight(null) / 2;

            Application application = Application.get();
            if (currentTimeMillis - lastRepaintTime < TIME_PER_FRAME) {
                UIUtil.drawImage(g, scaledImage, x, y, null);
                application
                    .getLastUIAccess()
                    .getScheduler()
                    .schedule(() -> component.repaint(x, y, myWidth, myHeight), TIME_PER_FRAME, TimeUnit.MILLISECONDS);
                return;
            }
            lastRepaintTime = currentTimeMillis;
            frameIndex++;
            UIUtil.drawImage(g, scaledImage, x, y, null);
            if (frameIndex == TOTAL_FRAMES) {
                nrp.set(false);
                application.invokeLater(() -> Disposer.dispose(myPainterListenersDisposable));
                component.repaint(x, y, myWidth, myHeight);
            }
            component.repaint(x, y, myWidth, myHeight);
        }

        @Override
        public boolean needsRepaint() {
            return nrp.get();
        }

    }

    @RequiredUIAccess
    static boolean handleDrop(DesktopEditorImpl editor, Transferable t, int dropAction) {
        EditorDropHandler dropHandler = editor.getDropHandler();

        boolean singleClickForDisablingBreakpoint =
            XDebuggerSettingsManager.getInstance().getGeneralSettings().isSingleClickForDisablingBreakpoint();
        if (singleClickForDisablingBreakpoint) {
            try {
                if (t.isDataFlavorSupported(GutterDraggableObject.flavor)
                    && t.getTransferData(GutterDraggableObject.flavor) instanceof GutterIconRenderer gutterIconRenderer) {
                    GutterDraggableObject object = gutterIconRenderer.getDraggableObject();
                    if (object != null) {
                        object.remove();
                        Point mouseLocationOnScreen = MouseInfo.getPointerInfo().getLocation();
                        JComponent editorComponent = editor.getComponent();
                        Point editorComponentLocationOnScreen = editorComponent.getLocationOnScreen();
                        Disposable painterListenersDisposable = Disposable.newDisposable("PainterListenersDisposable");
                        Disposer.register(editor.getDisposable(), painterListenersDisposable);
                        ExplosionPainter painter = new ExplosionPainter(
                            new Point(
                                mouseLocationOnScreen.x - editorComponentLocationOnScreen.x,
                                mouseLocationOnScreen.y - editorComponentLocationOnScreen.y
                            ),
                            editor.getGutterComponentEx().getDragImage(gutterIconRenderer),
                            painterListenersDisposable
                        );
                        IdeGlassPaneUtil.installPainter(editorComponent, painter, painterListenersDisposable);
                        return true;
                    }
                }
            }
            catch (UnsupportedFlavorException | IOException e) {
                LOG.warn(e);
            }
        }

        if (dropHandler != null && dropHandler.canHandleDrop(t.getTransferDataFlavors())) {
            dropHandler.handleDrop(t, editor.getProject(), null, dropAction);
            return true;
        }

        int caretOffset = editor.getCaretModel().getOffset();
        if (editor.myDraggedRange != null && editor.myDraggedRange.getStartOffset() <= caretOffset && caretOffset < editor.myDraggedRange.getEndOffset()) {
            return false;
        }

        if (editor.myDraggedRange != null) {
            editor.getCaretModel().moveToOffset(editor.mySavedCaretOffsetForDNDUndoHack);
        }

        CommandProcessor.getInstance().newCommand()
            .project(editor.myProject)
            .document(editor.getDocument())
            .name(CodeEditorLocalize.pasteCommandName())
            .groupId(DND_COMMAND_KEY)
            .run(() -> {
                try {
                    editor.getSelectionModel().removeSelection();

                    int offset;
                    if (editor.myDraggedRange != null) {
                        editor.getCaretModel().moveToOffset(caretOffset);
                        offset = caretOffset;
                    }
                    else {
                        offset = editor.getCaretModel().getOffset();
                    }
                    if (editor.getDocument().getRangeGuard(offset, offset) != null) {
                        return;
                    }

                    editor.putUserData(LAST_PASTED_REGION, null);

                    EditorActionHandler pasteHandler = EditorActionManager.getInstance().getActionHandler(IdeActions.ACTION_EDITOR_PASTE);
                    LOG.assertTrue(pasteHandler instanceof EditorTextInsertHandler, String.valueOf(pasteHandler));
                    ((EditorTextInsertHandler) pasteHandler).execute(editor, editor.getDataContext(), () -> t);

                    TextRange range = editor.getUserData(LAST_PASTED_REGION);
                    if (range != null) {
                        editor.getCaretModel().moveToOffset(range.getStartOffset());
                        editor.getSelectionModel().setSelection(range.getStartOffset(), range.getEndOffset());
                    }
                }
                catch (Exception exception) {
                    LOG.error(exception);
                }
            });

        return true;
    }

    private static class MyTransferHandler extends TransferHandler {
        private static DesktopEditorImpl getEditor(JComponent comp) {
            EditorComponentImpl editorComponent = (EditorComponentImpl) comp;
            return editorComponent.getEditor();
        }

        @Override
        @RequiredUIAccess
        public boolean importData(TransferSupport support) {
            return support.getComponent() instanceof JComponent component
                && handleDrop(getEditor(component), support.getTransferable(), support.getDropAction());
        }

        @Override
        public boolean canImport(JComponent comp, DataFlavor[] transferFlavors) {
            DesktopEditorImpl editor = getEditor(comp);
            EditorDropHandler dropHandler = editor.getDropHandler();
            if (dropHandler != null && dropHandler.canHandleDrop(transferFlavors)) {
                return true;
            }

            //should be used a better representation class
            boolean singleClickForDisablingBreakpoint =
                XDebuggerSettingsManager.getInstance().getGeneralSettings().isSingleClickForDisablingBreakpoint();
            if (singleClickForDisablingBreakpoint && ArrayUtil.contains(GutterDraggableObject.flavor, transferFlavors)) {
                return true;
            }

            if (editor.isViewer()) {
                return false;
            }

            int offset = editor.getCaretModel().getOffset();
            return editor.getDocument().getRangeGuard(offset, offset) == null
                && ArrayUtil.contains(DataFlavor.stringFlavor, transferFlavors);
        }

        @Override
        protected @Nullable Transferable createTransferable(JComponent c) {
            DesktopEditorImpl editor = getEditor(c);
            String s = editor.getSelectionModel().getSelectedText();
            if (s == null) {
                return null;
            }
            int selectionStart = editor.getSelectionModel().getSelectionStart();
            int selectionEnd = editor.getSelectionModel().getSelectionEnd();
            editor.myDraggedRange = editor.getDocument().createRangeMarker(selectionStart, selectionEnd);

            return new StringSelection(s);
        }

        @Override
        public int getSourceActions(JComponent c) {
            return COPY_OR_MOVE;
        }

        @Override
        @RequiredUIAccess
        protected void exportDone(JComponent source, @Nullable Transferable data, int action) {
            if (data == null) {
                return;
            }

            Component last = DnDManager.getInstance().getLastDropHandler();

            if (last != null && !(last instanceof EditorComponentImpl) && !(last instanceof EditorGutterComponentImpl)) {
                return;
            }

            DesktopEditorImpl editor = getEditor(source);
            if (action == MOVE && !editor.isViewer() && editor.myDraggedRange != null) {
                removeDraggedOutFragment(editor);
            }

            editor.clearDnDContext();
        }

        @RequiredUIAccess
        private static void removeDraggedOutFragment(DesktopEditorImpl editor) {
            if (!FileDocumentManager.getInstance().requestWriting(editor.getDocument(), editor.getProject())) {
                return;
            }
            CommandProcessor.getInstance().newCommand()
                .project(editor.myProject)
                .document(editor.getDocument())
                .name(CodeEditorLocalize.moveSelectionCommandName())
                .groupId(DND_COMMAND_KEY)
                .inWriteAction()
                .run(() -> {
                    Document doc = editor.getDocument();
                    doc.startGuardedBlockChecking();
                    try {
                        doc.deleteString(editor.myDraggedRange.getStartOffset(), editor.myDraggedRange.getEndOffset());
                    }
                    catch (ReadOnlyFragmentModificationException e) {
                        EditorActionManager.getInstance().getReadonlyFragmentModificationHandler(doc).handle(e);
                    }
                    finally {
                        doc.stopGuardedBlockChecking();
                    }
                });
        }
    }

    @Override
    public EditorGutter getGutter() {
        return getGutterComponentEx();
    }

    @Override
    public boolean isInDistractionFreeMode() {
        return FileEditorUtil.isRealFileEditor(this) && (Registry.is("editor.distraction.free.mode") || isInPresentationMode());
    }

    boolean isInPresentationMode() {
        return UISettings.getInstance().getPresentationMode() && FileEditorUtil.isRealFileEditor(this);
    }

    public MouseListener getMouseListener() {
        return myMouseListener;
    }

    @Override
    public EditorViewImpl getView() {
        return myView;
    }

    @Override
    public int[] visualLineToYRange(int visualLine) {
        return myView.visualLineToYRange(visualLine);
    }

    /**
     * If true, the editor is in special "clean" mode when editor's content is being rendered on sticky lines panel.
     * This allows suppressing visual elements like caret row background, vertical indent lines, right margin line, etc.
     */
    @Override
    public boolean isStickyLinePainting() {
        return myIsStickyLinePainting;
    }

    @Override
    public int getStickyLinesPanelHeight() {
        if (myStickyLinesManager == null || !getSettings().isStickyLineShown()) {
            return 0;
        }
        return myStickyLinesManager.panelHeight();
    }

    public void setStickyLinePainting(boolean stickyLinePainting) {
        myIsStickyLinePainting = stickyLinePainting;
    }

    public int getStickyLinesPanelWidth() {
        return myScrollPane.getWidth() - myVerticalScrollBar.getWidth();
    }

    private @Nullable Pair<StickyLinesManager, StickyLinesPanel> createStickyLinesPanel() {
        if (myProject != null && myKind == EditorKind.MAIN_EDITOR && !isMirrored()) {
            StickyLinesModel stickyModel = StickyLinesModel.getModel(myDocumentMarkupModel.getDelegate());
            VisualStickyLines visualStickyLines = new VisualStickyLines(this, stickyModel);
            StickyLineShadowPainter shadowPainter = new StickyLineShadowPainter();
            StickyLinesPanel stickyPanel = new StickyLinesPanel(this, shadowPainter, visualStickyLines);
            StickyLinesManager stickyManager = new StickyLinesManager(
                this, stickyModel,
                stickyPanel,
                shadowPainter,
                visualStickyLines,
                myDisposable
            );
            return Pair.create(stickyManager, stickyPanel);
        }
        else {
            return null;
        }
    }

    @Override
    @RequiredUIAccess
    public void codeStyleSettingsChanged(CodeStyleSettingsChangeEvent event) {
        if (myProject != null) {
            if (event.getPsiFile() != null) {
                PsiFile editorFile = PsiDocumentManager.getInstance(myProject).getCachedPsiFile(getDocument());
                if (editorFile != event.getPsiFile()) {
                    return;
                }
            }
            int oldTabSize = EditorUtil.getTabSize(this);
            mySettings.reinitSettings();
            int newTabSize = EditorUtil.getTabSize(this);
            if (oldTabSize != newTabSize) {
                reinitSettings(false);
            }
            else {
                // cover the case of right margin update
                myEditorComponent.repaint();
            }
        }
    }

    /**
     * Returns the instance of the character grid corresponding to this editor
     * <p>
     * A non-{@code null} value is only returned when the character grid mode is enabled,
     * see {@link EditorSettings#setCharacterGridWidthMultiplier(Float)}.
     * </p>
     *
     * @return the current character grid instance or {@code null} if the editor is not in the grid mode
     */
    public @Nullable CharacterGrid getCharacterGrid() {
        if (getSettings().getCharacterGridWidthMultiplier() == null) {
            myCharacterGrid = null;
            return null;
        }
        else {
            if (myCharacterGrid == null) {
                myCharacterGrid = new CharacterGridImpl(this);
            }
            return myCharacterGrid;
        }
    }

    @TestOnly
    void validateState() {
        myView.validateState();
        mySoftWrapModel.validateState();
        myFoldingModel.validateState();
        myCaretModel.validateState();
        myInlayModel.validateState();
    }

    private boolean myFitContentHeight;
    private boolean myHorizontalScrollBarShown;

    private class MyScrollPane extends JBScrollPane {
        private MyScrollPane() {
            super(0);
            setupCorners();
        }

        @Override
        public void setUI(ScrollPaneUI ui) {
            super.setUI(ui);
            // disable standard Swing key-bindings
            setInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, null);
        }

        @Override
        public void layout() {
            if (isInDistractionFreeMode()) {
                // re-calc gutter extra size after editor size is set
                // & layout once again to avoid blinking
                myGutterComponent.updateSize(true, true);
            }
            super.layout();
            if (myFitContentHeight) {
                boolean shown = getHorizontalScrollBar().isVisible();
                if (shown != myHorizontalScrollBarShown) {
                    myHorizontalScrollBarShown = shown;
                    revalidate();
                }
            }
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            if (!myFitContentHeight || isPreferredSizeSet()) {
                return size;
            }
            Insets insets = getInsets();
            int height = insets.top + insets.bottom + myEditorComponent.getPreferredSize().height;
            Border viewportBorder = getViewportBorder();
            if (viewportBorder != null) {
                Insets borderInsets = viewportBorder.getBorderInsets(this);
                height += borderInsets.top + borderInsets.bottom;
            }
            JViewport columnHeader = getColumnHeader();
            if (columnHeader != null && columnHeader.isVisible()) {
                height += columnHeader.getPreferredSize().height;
            }
            JScrollBar horizontalScrollBar = getHorizontalScrollBar();
            if (horizontalScrollBar != null && horizontalScrollBar.isVisible()) {
                height += horizontalScrollBar.getPreferredSize().height;
            }
            return new Dimension(size.width, height);
        }

        @Override
        protected void processMouseWheelEvent(MouseWheelEvent e) {
            if (myFitContentHeight && !e.isShiftDown()) {
                Container outer = SwingUtilities.getAncestorOfClass(JScrollPane.class, getParent());
                if (outer != null) {
                    outer.dispatchEvent(SwingUtilities.convertMouseEvent(this, e, outer));
                    e.consume();
                    return;
                }
            }
            if (mySettings.isWheelFontChangeEnabled()) {
                if (AWTEditorUtil.isChangeFontSize(e)) {
                    int size = myScheme.getEditorFontSize() - e.getWheelRotation();
                    if (size >= MIN_FONT_SIZE) {
                        setFontSize(size, SwingUtilities.convertPoint(this, e.getPoint(), getViewport()));
                    }
                    return;
                }
            }

            super.processMouseWheelEvent(e);
        }

        @Override
        protected void setupCorners() {
            super.setupCorners();
            setBorder(new TablessBorder());
        }
    }

    private class TablessBorder extends SideBorder {
        private TablessBorder() {
            super(JBColor.border(), SideBorder.ALL);
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            if (c instanceof JComponent component && component.getInsets().top > 0) {
                g.setColor(UIUtil.getPanelBackground());
                g.fillRect(x, y, width, 1);
                g.setColor(Gray._50.withAlpha(90));
                g.fillRect(x, y, width, 1);
            }
        }

        @Override
        public Insets getBorderInsets(Component c) {
            FileEditorsSplitters splitters = AWTComponentProviderUtil.findParent(c, FileEditorsSplitters.class);

            boolean thereIsSomethingAbove = !Platform.current().os().isMac()
                || UISettings.getInstance().getShowMainToolbar()
                || UISettings.getInstance().getShowNavigationBar()
                || toolWindowIsNotEmpty();
            //noinspection ConstantConditions
            Component header = myHeaderPanel == null ? null : ArrayUtil.getFirstElement(myHeaderPanel.getComponents());
            int tabPlacement = UISettings.getInstance().getEditorTabPlacement();
            boolean paintTop = thereIsSomethingAbove
                && header == null
                && tabPlacement != SwingConstants.TOP
                && tabPlacement != UISettings.PLACEMENT_EDITOR_TAB_NONE;
            return splitters == null ? JBUI.emptyInsets() : JBUI.insetsTop(paintTop ? 1 : 0);
        }

        private boolean toolWindowIsNotEmpty() {
            if (myProject == null) {
                return false;
            }
            ToolWindowManagerEx m = ToolWindowManagerEx.getInstanceEx(myProject);
            return m != null && !m.getIdsOn(ToolWindowAnchor.TOP).isEmpty();
        }

        @Override
        public boolean isBorderOpaque() {
            return true;
        }
    }

    private class MyHeaderPanel extends JPanel {
        private int myOldHeight;

        private MyHeaderPanel() {
            super(new BorderLayout());
        }

        @Override
        public void revalidate() {
            myOldHeight = getHeight();
            super.revalidate();
        }

        @Override
        protected void validateTree() {
            int height = myOldHeight;
            super.validateTree();
            height -= getHeight();

            if (height != 0 && !(myOldHeight == 0 && getComponentCount() > 0 && TargetAWT.to(getPermanentHeaderComponent()) == getComponent(0))) {
                myVerticalScrollBar.setValue(myVerticalScrollBar.getValue() - height);
            }
            myOldHeight = getHeight();
        }
    }

    private class MyTextDrawingCallback implements TextDrawingCallback {
        @Override
        public void drawChars(Graphics g, char[] data, int start, int end, int x, int y, Color color, Object f) {
            FontInfo fontInfo = (FontInfo) f;

            myView.drawChars(g, data, start, end, x, y, color, fontInfo);
        }
    }

    private static class NullEditorHighlighter extends EmptyEditorHighlighter {
        private static final TextAttributes NULL_ATTRIBUTES = new TextAttributes();

        NullEditorHighlighter() {
            super(NULL_ATTRIBUTES);
        }

        @Override
        public void setColorScheme(EditorColorsScheme scheme) {
        }
    }

    @Override
    public int getInlayWidth(Inlay<?> inlay, EditorCustomElementRenderer renderer) {
        return renderer instanceof ContentInlayRenderer contentRenderer
            ? myContentInlays.widthOf(contentRenderer.getContent(inlay))
            : renderer.calcWidthInPixels(inlay);
    }

    public DesktopEditorContentInlays getContentInlays() {
        return myContentInlays;
    }
}
