// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.desktop.awt.ui.popup;

import consulo.annotation.DeprecationInfo;
import consulo.application.Application;
import consulo.application.ApplicationManager;
import consulo.ui.ModalityState;
import consulo.application.ui.ApplicationWindowStateService;
import consulo.application.ui.WindowStateService;
import consulo.application.ui.wm.IdeFocusManager;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorKeys;
import consulo.codeEditor.EditorPopupHelper;
import consulo.component.ComponentManager;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.dataContext.DataProvider;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ui.ex.awt.popup.AWTPopup;
import consulo.desktop.awt.ui.impl.glassPane.IdeGlassPaneImpl;
import consulo.ide.impl.idea.ui.WindowMoveListener;
import consulo.ide.impl.idea.ui.WindowResizeListener;
import consulo.ide.impl.idea.ui.popup.PopupPositionManager;
import consulo.language.editor.ui.awt.HintUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.os.UnixOperationSystem;
import consulo.project.Project;
import consulo.project.ui.ProjectWindowStateService;
import consulo.project.ui.internal.ProjectIdeFocusManager;
import consulo.project.ui.internal.ToolWindowManagerEx;
import consulo.project.ui.internal.WindowManagerEx;
import consulo.project.ui.util.ProjectUIUtil;
import consulo.project.ui.wm.IdeFrame;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.WindowManager;
import consulo.ui.Point2D;
import consulo.ui.PopupPosition;
import consulo.ui.Size2D;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.InputDetails;
import consulo.ui.ex.JBColor;
import consulo.ui.ex.RelativePoint;
import consulo.ui.ex.UiActivity;
import consulo.ui.ex.UiActivityMonitor;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.touchBar.TouchBarController;
import consulo.ui.ex.awt.*;
import consulo.ui.ex.awt.accessibility.AccessibleContextUtil;
import consulo.ui.ex.awt.internal.IdeEventQueueProxy;
import consulo.ui.ex.awt.speedSearch.SpeedSearch;
import consulo.ui.ex.awt.util.Alarm;
import consulo.ui.ex.awt.util.ListenerUtil;
import consulo.ui.ex.awt.util.ScreenUtil;
import consulo.ui.RelativePoint2D;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.internal.TouchBarControllerInternal;
import consulo.ui.ex.popup.*;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.ui.ex.toolWindow.ToolWindowFloatingDecorator;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.WeakList;
import consulo.util.dataholder.Key;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static java.awt.event.MouseEvent.*;
import static java.awt.event.WindowEvent.WINDOW_ACTIVATED;
import static java.awt.event.WindowEvent.WINDOW_GAINED_FOCUS;

public class AbstractPopup implements AWTPopup, ScreenAreaConsumer {
    // Popup size stored with DimensionService is null first time
    // In this case you can put Dimension in content client properties to adjust size
    // Zero or negative values (with/height or both) would be ignored (actual values would be obtained from preferred size)
    public static final String FIRST_TIME_SIZE = "FirstTimeSize";

    private static final Logger LOG = Logger.getInstance(AbstractPopup.class);

    private PopupComponent myPopup;
    private MyContentPanel myContent;

    private @Nullable Predicate<? super JBPopup> myPinCallback;
    private List<AnAction> myHeaderRightActions = List.of();
    private ComponentPopupBuilderImpl.@Nullable CancelButtonInfo myCancelButtonInfo;
    private JComponent myPreferredFocusedComponent;
    private boolean myRequestFocus;
    private boolean myFocusable;
    private boolean myForcedHeavyweight;
    private boolean myLocateWithinScreen;
    private boolean myResizable;

    @Override
    public void setResizable(boolean resizable) {
        myResizable = resizable;
    }
    private WindowResizeListener myResizeListener;
    private WindowMoveListener myMoveListener;
    private JPanel myHeaderPanel;
    private CaptionPanel myCaption;
    private JComponent myComponent;
    private String myDimensionServiceKey;
    private Supplier<Boolean> myCallBack;
    private Project myProject;
    private boolean myCancelOnClickOutside;
    private final List<JBPopupListener> myListeners = new CopyOnWriteArrayList<>();
    private boolean myUseDimServiceForXYLocation;
    private MouseChecker myCancelOnMouseOutCallback;
    private Canceller myMouseOutCanceller;
    private boolean myCancelOnWindow;
    private boolean myCancelOnWindowDeactivation = true;
    private Dimension myForcedSize;
    private Point myForcedLocation;
    private boolean myCancelKeyEnabled;
    private boolean myLocateByContent;
    private Dimension myMinSize;
    private List<Object> myUserData;
    private boolean myShadowed;

    private float myAlpha;
    private float myLastAlpha;

    private MaskProvider myMaskProvider;

    private Window myWindow;
    private boolean myInStack;
    private MyWindowListener myWindowListener;

    private boolean myModalContext;

    private Component[] myFocusOwners;
    private Border myPopupBorder;
    private Dimension myRestoreWindowSize;
    protected Component myOwner;
    private Component myRequestorComponent;
    private boolean myHeaderAlwaysFocusable;
    private boolean myMovable;
    private JComponent myHeaderComponent;

    InputEvent myDisposeEvent;

    private Runnable myFinalRunnable;
    private @Nullable Runnable myOkHandler;
    private @Nullable Predicate<? super KeyEvent> myKeyEventHandler;

    protected boolean myOk;
    private final List<Runnable> myResizeListeners = new ArrayList<>();

    /** the content of the popup this one was shown beside, watched for as long as this popup lives */
    private @Nullable JComponent myBesideContent;
    private @Nullable HierarchyBoundsListener myBesideListener;

    private static final WeakList<JBPopup> all = new WeakList<>();

    private boolean mySpeedSearchAlwaysShown;

    protected final SpeedSearch mySpeedSearch = new SpeedSearch() {
        boolean searchFieldShown;

        @Override
        public void update() {
            mySpeedSearchPatternField.getTextEditor().setBackground(UIUtil.getTextFieldBackground());
            onSpeedSearchPatternChanged();
            mySpeedSearchPatternField.setText(getFilter());
            if (!mySpeedSearchAlwaysShown) {
                if (isHoldingFilter() && !searchFieldShown) {
                    setHeaderComponent(mySpeedSearchPatternField);
                    searchFieldShown = true;
                }
                else if (!isHoldingFilter() && searchFieldShown) {
                    setHeaderComponent(null);
                    searchFieldShown = false;
                }
            }
        }

        @Override
        public void noHits() {
            mySpeedSearchPatternField.getTextEditor().setBackground(LightColors.RED);
        }
    };

    protected SearchTextField mySpeedSearchPatternField;
    private boolean myNativePopup;
    private boolean myMayBeParent;
    private JLabel myAdComponent;
    private boolean myDisposed;
    private boolean myNormalWindowLevel;

    private UiActivity myActivityKey;
    private Disposable myProjectDisposable;

    private volatile State myState = State.NEW;

    void setNormalWindowLevel(boolean normalWindowLevel) {
        myNormalWindowLevel = normalWindowLevel;
    }

    private enum State {
        NEW,
        INIT,
        SHOWING,
        SHOWN,
        CANCEL,
        DISPOSE
    }

    private void debugState(String message, State... states) {
        if (LOG.isDebugEnabled()) {
            LOG.debug(hashCode() + " - " + message);
            if (!Application.get().isDispatchThread()) {
                LOG.debug("unexpected thread");
            }
            for (State state : states) {
                if (state == myState) {
                    return;
                }
            }
            LOG.debug(new IllegalStateException("myState=" + myState));
        }
    }

    protected AbstractPopup() {
    }

   
    @SuppressWarnings("ReturnValueIgnored")
    protected AbstractPopup init(
        Project project,
        JComponent component,
        @Nullable JComponent preferredFocusedComponent,
        boolean requestFocus,
        boolean focusable,
        boolean movable,
        String dimensionServiceKey,
        boolean resizable,
        @Nullable String caption,
        @Nullable Supplier<Boolean> callback,
        boolean cancelOnClickOutside,
        @Nullable Set<JBPopupListener> listeners,
        boolean useDimServiceForXYLocation,
        ComponentPopupBuilderImpl.@Nullable CancelButtonInfo cancelButtonInfo,
        @Nullable MouseChecker cancelOnMouseOutCallback,
        boolean cancelOnWindow,
        @Nullable ActiveIcon titleIcon,
        boolean cancelKeyEnabled,
        boolean locateByContent,
        boolean placeWithinScreenBounds,
        @Nullable Dimension minSize,
        float alpha,
        @Nullable MaskProvider maskProvider,
        boolean inStack,
        boolean modalContext,
        @Nullable Component[] focusOwners,
        @Nullable String adText,
        int adTextAlignment,
        boolean headerAlwaysFocusable,
        List<? extends Pair<ActionListener, KeyStroke>> keyboardActions,
        @Nullable Predicate<? super JBPopup> pinCallback,
        boolean mayBeParent,
        boolean showShadow,
        boolean showBorder,
        Color borderColor,
        boolean cancelOnWindowDeactivation,
        @Nullable Predicate<? super KeyEvent> keyEventHandler,
        List<AnAction> headerLeftActions,
        List<AnAction> headerRightActions
    ) {
        assert !requestFocus || focusable : "Incorrect argument combination: requestFocus=true focusable=false";

        all.add(this);

        myActivityKey = new UiActivity.Focus("Popup:" + this);
        myProject = project;
        myComponent = component;
        myPopupBorder = showBorder ? borderColor != null ? PopupBorder.Factory.createColored(borderColor) : PopupBorder.Factory.create(
            true,
            showShadow
        ) : PopupBorder.Factory
            .createEmpty();
        myShadowed = showShadow;
        myContent = createContentPanel(resizable, myPopupBorder, false);
        myMayBeParent = mayBeParent;
        myCancelOnWindowDeactivation = cancelOnWindowDeactivation;

        myContent.add(component, BorderLayout.CENTER);
        if (adText != null) {
            setAdText(adText, adTextAlignment);
        }

        myCancelKeyEnabled = cancelKeyEnabled;
        myLocateByContent = locateByContent;
        myLocateWithinScreen = placeWithinScreenBounds;
        myAlpha = alpha;
        myMaskProvider = maskProvider;
        myInStack = inStack;
        myModalContext = modalContext;
        myFocusOwners = focusOwners;
        myHeaderAlwaysFocusable = headerAlwaysFocusable;
        myMovable = movable;

        ActiveIcon actualIcon = titleIcon == null ? new ActiveIcon(Image.empty(0)) : titleIcon;

        myHeaderPanel = new JPanel(new BorderLayout());

        CaptionPanel customCaptionPanel = UIUtil.getClientProperty(component, CaptionPanel.KEY);
        if (customCaptionPanel != null) {
            myCaption = customCaptionPanel;
        }
        else {
            if (caption != null) {
                if (!caption.isEmpty()) {
                    myCaption = new LabeledTitlePanel(actualIcon.getRegular(), actualIcon.getInactive());
                    ((LabeledTitlePanel) myCaption).setText(caption);
                }
                else {
                    myCaption = new CaptionPanel();
                }
            }
            else {
                myCaption = new CaptionPanel();
                myCaption.setBorder(null);
                myCaption.setPreferredSize(JBUI.emptySize());
            }
            myHeaderPanel.add(myCaption, BorderLayout.NORTH);
        }

        if (myCaption != null) {
            // built when the popup is shown rather than here, so a pin handed to the popup after it is
            // created - the way ListPopup.setCouldPin arrives - still gets its button
            myPinCallback = pinCallback;
            myHeaderRightActions = headerRightActions;
            myCancelButtonInfo = cancelButtonInfo;

            if (!headerLeftActions.isEmpty()) {
                ActionToolbar toolbar = ActionManager.getInstance()
                    .createActionToolbar("PopupLeft", ActionGroup.newImmutableBuilder().addAll(headerLeftActions).build(), true);
                toolbar.setMiniMode(true);
                toolbar.setTargetComponent(myContent);

                myCaption.setLeftComponent(toolbar.getComponent());
            }
        }

        if (myCaption != null && myCaption.getComponentCount() > 0) {
            myCaption.setBorder(JBCurrentTheme.listCellBorderFull());
        }

        setWindowActive(myHeaderAlwaysFocusable);

        myContent.add(myHeaderPanel, BorderLayout.NORTH);

        myForcedHeavyweight = true;
        myResizable = resizable;
        myPreferredFocusedComponent = preferredFocusedComponent;
        myRequestFocus = requestFocus;
        myFocusable = focusable;
        myDimensionServiceKey = dimensionServiceKey;
        myCallBack = callback;
        myCancelOnClickOutside = cancelOnClickOutside;
        myCancelOnMouseOutCallback = cancelOnMouseOutCallback;
        if (listeners != null) {
            myListeners.addAll(listeners);
        }
        myUseDimServiceForXYLocation = useDimServiceForXYLocation;
        myCancelOnWindow = cancelOnWindow;
        myMinSize = minSize;

        for (Pair<ActionListener, KeyStroke> pair : keyboardActions) {
            myContent.registerKeyboardAction(pair.getFirst(), pair.getSecond(), JComponent.WHEN_IN_FOCUSED_WINDOW);
        }

        myKeyEventHandler = keyEventHandler;
        debugState("popup initialized", State.NEW);
        myState = State.INIT;
        return this;
    }

    private void setWindowActive(boolean active) {
        boolean value = myHeaderAlwaysFocusable || active;

        if (myCaption != null) {
            myCaption.setActive(value);
        }
        myContent.repaint();
    }

   
    protected MyContentPanel createContentPanel(boolean resizable, Border border, boolean isToDrawMacCorner) {
        return new MyContentPanel(border);
    }

    @Override
    public void setShowHints(boolean show) {
        if (getContentWindow(myComponent) instanceof RootPaneContainer rootPaneContainer) {
            JRootPane rootPane = rootPaneContainer.getRootPane();
            if (rootPane != null) {
                rootPane.putClientProperty(SHOW_HINTS, show);
            }
        }
    }

    @Override
    public String getDimensionServiceKey() {
        return myDimensionServiceKey;
    }

    public void setDimensionServiceKey(@Nullable String dimensionServiceKey) {
        myDimensionServiceKey = dimensionServiceKey;
    }

    @Override
    public Border getPopupBorder() {
        return myPopupBorder;
    }

    @Override
    public void setAdText(String s, int alignment) {
        if (myAdComponent == null) {
            myAdComponent = HintUtil.createAdComponent(s, JBCurrentTheme.Advertiser.border(), alignment);
            JPanel wrapper = new JPanel(new BorderLayout());
            wrapper.setOpaque(false);
            wrapper.add(myAdComponent, BorderLayout.CENTER);
            myContent.add(wrapper, BorderLayout.SOUTH);
            pack(false, true);
        }
        else {
            myAdComponent.setText(s);
            myAdComponent.setHorizontalAlignment(alignment);
        }
    }

    public static Point getCenterOf(Component aContainer, JComponent content) {
        return getCenterOf(aContainer, content.getPreferredSize());
    }

    private static Point getCenterOf(Component aContainer, Dimension contentSize) {
        JComponent component = getTargetComponent(aContainer);

        Rectangle visibleBounds = component != null ? component.getVisibleRect() : new Rectangle(aContainer.getSize());

        Point containerScreenPoint = visibleBounds.getLocation();
        SwingUtilities.convertPointToScreen(containerScreenPoint, aContainer);
        visibleBounds.setLocation(containerScreenPoint);
        return UIUtil.getCenterPoint(visibleBounds, contentSize);
    }

    @Override
    public void showCenteredInCurrentWindow(ComponentManager project) {
        if (UiInterceptors.tryIntercept(this)) {
            return;
        }

        Window window = getCurrentWindow((Project) project);

        if (window != null && window.isShowing()) {
            showInCenterOf(window);
        }
    }

    public static @Nullable Window getCurrentWindow(Project project) {
        Window window = null;

        WindowManagerEx manager = getWndManager();
        if (manager != null) {
            window = getTargetWindow(manager.getFocusedComponent(project));
        }
        if (window == null) {
            window = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusedWindow();
        }

        // also skip heavy popup
        if ((window == null || !window.isShowing() || window.getType() == Window.Type.POPUP) && manager != null) {
            window = manager.getFrame(project);
        }

        return window;
    }

    private static Window getTargetWindow(Component component) {
        Window res = null;
        while (component != null) {
            if (component instanceof ToolWindowFloatingDecorator fd) {
                return (Window) fd;
            }

            Component parent = component.getParent();

            if (component instanceof Window w) {
                if (ModalityHelper.isModalBlocked(w)) {
                    break;
                }
                res = w;
            }
            component = parent;
        }
        return res;
    }

    @Override
    @RequiredUIAccess
    public void showInCenterOf(Component aComponent) {
        Point popupPoint = getCenterOf(aComponent, getPreferredContentSize());
        show(aComponent, popupPoint.x, popupPoint.y, false);
    }

    @Override
    @RequiredUIAccess
    public void showUnderneathOf(Component aComponent) {
        show(new RelativePoint(aComponent, new Point(JBUIScale.scale(2), aComponent.getHeight())));
    }

    @Override
    @RequiredUIAccess
    public void showUnderneathOf(AnActionEvent e) {
        InputEvent inputEvent = e.getInputEvent();
        Component componentUnder = inputEvent == null ? null : inputEvent.getComponent();

        if (componentUnder != null) {
            showUnderneathOf(componentUnder);
        }
        else {
            showInBestPositionFor(e.getDataContext());
        }
    }

    @Override
    @RequiredUIAccess
    public void show(RelativePoint aPoint) {
        if (UiInterceptors.tryIntercept(this)) {
            return;
        }
        Point screenPoint = aPoint.getScreenPoint();
        show(aPoint.getComponent(), screenPoint.x, screenPoint.y, false);
    }

    @Override
    @RequiredUIAccess
    public void show(RelativePoint2D point) {
        show(new RelativePoint(TargetAWT.to(point.getUIComponent()), TargetAWT.to(point.getUIPoint())));
    }

    @Override
    @RequiredUIAccess
    public void showInScreenCoordinates(Component owner, Point point) {
        show(owner, point.x, point.y, false);
    }

   
    @Override
    public Point getBestPositionFor(DataContext dataContext) {
        Editor editor = dataContext.getData(Editor.KEY);
        if (editor != null && editor.getComponent().isShowing()) {
            return getBestPositionFor(editor).getScreenPoint();
        }
        return relativePointByQuickSearch(dataContext).getScreenPoint();
    }

    @Override
    @RequiredUIAccess
    public void showInBestPositionFor(DataContext dataContext) {
        Editor editor = dataContext.getData(EditorKeys.EDITOR_EVEN_IF_INACTIVE);
        if (editor != null && editor.getComponent().isShowing()) {
            showInBestPositionFor(editor);
        }
        else {
            show(relativePointByQuickSearch(dataContext));
        }
    }

    @Override
    @RequiredUIAccess
    public void showInFocusCenter() {
        Component focused = getWndManager().getFocusedComponent(myProject);
        if (focused != null) {
            showInCenterOf(focused);
        }
        else {
            WindowManager manager = WindowManager.getInstance();
            JFrame frame = myProject != null ? manager.getFrame(myProject) : manager.findVisibleFrame();
            showInCenterOf(frame.getRootPane());
        }
    }

   
    private RelativePoint relativePointByQuickSearch(DataContext dataContext) {
        Rectangle dominantArea = dataContext.getData(UIExAWTDataKey.DOMINANT_HINT_AREA_RECTANGLE);

        if (dominantArea != null) {
            Component focusedComponent = getWndManager().getFocusedComponent(myProject);
            if (focusedComponent != null) {
                Window window = SwingUtilities.windowForComponent(focusedComponent);
                JLayeredPane layeredPane;
                if (window instanceof JFrame frame) {
                    layeredPane = frame.getLayeredPane();
                }
                else if (window instanceof JDialog dialog) {
                    layeredPane = dialog.getLayeredPane();
                }
                else if (window instanceof JWindow jWindow) {
                    layeredPane = jWindow.getLayeredPane();
                }
                else {
                    throw new IllegalStateException("cannot find parent window: project=" + myProject + "; window=" + window);
                }

                return relativePointWithDominantRectangle(layeredPane, dominantArea);
            }
        }
        RelativePoint location;
        Component contextComponent = dataContext.getData(UIExAWTDataKey.CONTEXT_COMPONENT);
        if (contextComponent == myComponent) {
            location = new RelativePoint(myComponent, new Point());
        }
        else {
            location = JBPopupFactory.getInstance().guessBestPopupLocation(dataContext);
        }
        if (myLocateWithinScreen) {
            Point screenPoint = location.getScreenPoint();
            Rectangle rectangle = new Rectangle(screenPoint, getSizeForPositioning());
            Rectangle screen = ScreenUtil.getScreenRectangle(screenPoint);
            ScreenUtil.moveToFit(rectangle, screen, null);
            location = new RelativePoint(rectangle.getLocation()).getPointOn(location.getComponent());
        }
        return location;
    }

    private Dimension getSizeForPositioning() {
        Dimension size = getSize();
        if (size == null) {
            size = getStoredSize();
        }
        if (size == null) {
            size = myContent.getPreferredSize();
        }
        return size;
    }

    //@Override
    @RequiredUIAccess
    public void showInBestPositionFor(Editor editor) {
        // Intercept before the following assert; otherwise assertion may fail
        if (UiInterceptors.tryIntercept(this)) {
            return;
        }
        assert editor.getComponent().isShowing() : "Editor must be showing on the screen";

        // Set the accessible parent so that screen readers don't announce
        // a window context change -- the tooltip is "logically" hosted
        // inside the component (e.g. editor) it appears on top of.
        AccessibleContextUtil.setParent((Component) myComponent, editor.getContentComponent());
        show(getBestPositionFor(editor));
    }

   
    private RelativePoint getBestPositionFor(Editor editor) {
        DataContext context = editor.getDataContext();
        Rectangle dominantArea = context.getData(UIExAWTDataKey.DOMINANT_HINT_AREA_RECTANGLE);
        if (dominantArea != null && !myRequestFocus) {
            JLayeredPane layeredPane = editor.getContentComponent().getRootPane().getLayeredPane();
            return relativePointWithDominantRectangle(layeredPane, dominantArea);
        }
        else {
            return guessBestPopupLocation(editor);
        }
    }

   
    private RelativePoint guessBestPopupLocation(Editor editor) {
        RelativePoint preferredLocation = RelativePoint.from(EditorPopupHelper.getInstance().guessBestPopupLocation(editor));
        Dimension targetSize = getSizeForPositioning();
        Point preferredPoint = preferredLocation.getScreenPoint();
        Point result = getLocationAboveEditorLineIfPopupIsClippedAtTheBottom(preferredPoint, targetSize, editor);
        if (myLocateWithinScreen) {
            Rectangle rectangle = new Rectangle(result, targetSize);
            Rectangle screen = ScreenUtil.getScreenRectangle(preferredPoint);
            ScreenUtil.moveToFit(rectangle, screen, null);
            result = rectangle.getLocation();
        }
        return toRelativePoint(result, preferredLocation.getComponent());
    }

   
    private static RelativePoint toRelativePoint(Point screenPoint, @Nullable Component component) {
        if (component == null) {
            return RelativePoint.fromScreen(screenPoint);
        }
        SwingUtilities.convertPointFromScreen(screenPoint, component);
        return new RelativePoint(component, screenPoint);
    }

   
    private static Point getLocationAboveEditorLineIfPopupIsClippedAtTheBottom(
        Point originalLocation,
        Dimension popupSize,
        Editor editor
    ) {
        Rectangle preferredBounds = new Rectangle(originalLocation, popupSize);
        Rectangle adjustedBounds = new Rectangle(preferredBounds);
        ScreenUtil.moveRectangleToFitTheScreen(adjustedBounds);
        if (preferredBounds.y - adjustedBounds.y <= 0) {
            return originalLocation;
        }
        int adjustedY = preferredBounds.y - editor.getLineHeight() - popupSize.height;
        if (adjustedY < 0) {
            return originalLocation;
        }
        return new Point(preferredBounds.x, adjustedY);
    }

    @Deprecated
    @DeprecationInfo("Use #addListener()")
    protected void addPopupListener(JBPopupListener listener) {
        myListeners.add(listener);
    }

    private RelativePoint relativePointWithDominantRectangle(JLayeredPane layeredPane, Rectangle bounds) {
        Dimension size = getSizeForPositioning();
        List<Supplier<Point>> optionsToTry =
            Arrays.asList(() -> new Point(bounds.x + bounds.width, bounds.y), () -> new Point(bounds.x - size.width, bounds.y));
        for (Supplier<Point> option : optionsToTry) {
            Point location = option.get();
            SwingUtilities.convertPointToScreen(location, layeredPane);
            Point adjustedLocation = fitToScreenAdjustingVertically(location, size);
            if (adjustedLocation != null) {
                return new RelativePoint(adjustedLocation).getPointOn(layeredPane);
            }
        }

        setDimensionServiceKey(null); // going to cut width
        Point rightTopCorner = new Point(bounds.x + bounds.width, bounds.y);
        Point rightTopCornerScreen = (Point) rightTopCorner.clone();
        SwingUtilities.convertPointToScreen(rightTopCornerScreen, layeredPane);
        Rectangle screen = ScreenUtil.getScreenRectangle(rightTopCornerScreen.x, rightTopCornerScreen.y);
        int spaceOnTheLeft = bounds.x;
        int spaceOnTheRight = screen.x + screen.width - rightTopCornerScreen.x;
        if (spaceOnTheLeft > spaceOnTheRight) {
            myComponent.setPreferredSize(new Dimension(spaceOnTheLeft, Math.max(size.height, JBUIScale.scale(200))));
            return new RelativePoint(layeredPane, new Point(0, bounds.y));
        }
        else {
            myComponent.setPreferredSize(new Dimension(spaceOnTheRight, Math.max(size.height, JBUIScale.scale(200))));
            return new RelativePoint(layeredPane, rightTopCorner);
        }
    }

    // positions are relative to screen
    private static @Nullable Point fitToScreenAdjustingVertically(Point position, Dimension size) {
        Rectangle screenRectangle = ScreenUtil.getScreenRectangle(position);
        Rectangle rectangle = new Rectangle(position, size);
        if (rectangle.height > screenRectangle.height || rectangle.x < screenRectangle.x || rectangle.x + rectangle.width > screenRectangle.x + screenRectangle.width) {
            return null;
        }
        ScreenUtil.moveToFit(rectangle, screenRectangle, null);
        return rectangle.getLocation();
    }

   
    private Dimension getPreferredContentSize() {
        if (myForcedSize != null) {
            return myForcedSize;
        }
        Dimension size = getStoredSize();
        if (size != null) {
            return size;
        }
        return myComponent.getPreferredSize();
    }

    @Override
    public final void closeOk(@Nullable InputEvent e) {
        setOk(true);
        if (myFinalRunnable == null) {
            myFinalRunnable = myOkHandler;
        }
        else if (myOkHandler != null) {
            Runnable prevFinalRunnable = myFinalRunnable;
            myFinalRunnable = () -> {
                try {
                    myOkHandler.run();
                }
                catch (RuntimeException | Error ex) {
                    try {
                        prevFinalRunnable.run();
                    }
                    catch (RuntimeException | Error ex2) {
                        ex.addSuppressed(ex2);
                    }
                    throw ex;
                }
                prevFinalRunnable.run();
            };
        }
        cancel(e);
    }

    @Override
    public final void cancel() {
        InputEvent inputEvent = null;
        AWTEvent event = IdeEventQueueProxy.getInstance().getTrueCurrentEvent();
        if (event instanceof InputEvent ie && myPopup != null) {
            Window window = myPopup.getWindow();
            if (window != null && UIUtil.isDescendingFrom(ie.getComponent(), window)) {
                inputEvent = ie;
            }
        }
        cancel(inputEvent);
    }

    @Override
    public void setRequestFocus(boolean requestFocus) {
        myRequestFocus = requestFocus;
    }

    @Override
    public void cancel(InputEvent e) {
        if (myState == State.CANCEL || myState == State.DISPOSE) {
            return;
        }
        debugState("cancel popup", State.SHOWN);
        myState = State.CANCEL;

        if (isDisposed()) {
            return;
        }

        if (myPopup != null) {
            if (!canClose()) {
                debugState("cannot cancel popup", State.CANCEL);
                myState = State.SHOWN;
                return;
            }
            storeDimensionSize();
            if (myUseDimServiceForXYLocation) {
                JRootPane root = myComponent.getRootPane();
                if (root != null) {
                    Point location = getLocationOnScreen(root.getParent());
                    if (location != null) {
                        storeLocation(fixLocateByContent(location, true));
                    }
                }
            }

            if (e instanceof MouseEvent mouseEvent) {
                IdeEventQueueProxy.getInstance().blockNextEvents(mouseEvent);
            }

            myPopup.hide(false);

            if (ApplicationManager.getApplication() != null) {
                StackingPopupDispatcher.getInstance().onPopupHidden(this);
            }

            disposePopup();
        }

        for (JBPopupListener each : myListeners) {
            each.onClosed(new LightweightWindowEvent(this, myOk));
        }

        Disposer.dispose(this, false);
        if (myProjectDisposable != null) {
            Disposer.dispose(myProjectDisposable);
        }
    }

    protected void disposePopup() {
        all.remove(this);
        if (myPopup != null) {
            resetWindow();
            myPopup.hide(true);
        }
        myPopup = null;
    }

    @Override
    public boolean canClose() {
        return myCallBack == null || myCallBack.get();
    }

    @Override
    public boolean isVisible() {
        if (myPopup == null) {
            return false;
        }
        Window window = myPopup.getWindow();
        if (window != null && window.isShowing()) {
            return true;
        }
        if (LOG.isDebugEnabled()) {
            LOG.debug("window hidden, popup's state: " + myState);
        }
        return false;
    }

    @Override
    @RequiredUIAccess
    public void show(Component owner) {
        show(owner, -1, -1, true);
    }

    @Override
    @RequiredUIAccess
    public void showBy(consulo.ui.Component component, @Nullable InputDetails inputDetails) {
        if (inputDetails == null) {
            showUnderneathOf(TargetAWT.to(component));
            return;
        }

        Point2D positionOnScreen = inputDetails.getPositionOnScreen();
        show(TargetAWT.to(component), positionOnScreen.x(), positionOnScreen.y(), true);
    }

    @Override
    @RequiredUIAccess
    public void showBy(consulo.ui.Component component, @Nullable InputDetails inputDetails, PopupPosition position) {
        Component owner = TargetAWT.to(component);
        switch (position) {
            case TOP -> show(new RelativePoint(owner, new Point(0, -getContent().getPreferredSize().height)));
            case BOTTOM -> showUnderneathOf(owner);
            default -> showBy(component, inputDetails);
        }
    }

    @Override
    @RequiredUIAccess
    public void showBeside(JBPopup popup) {
        if (isDisposed() || popup.isDisposed()) {
            return;
        }

        JComponent besideContent = popup.getContent();
        if (!besideContent.isShowing()) {
            if (popup.canShow()) {
                // the other popup is on its way up, and until its window is there nothing can be placed against it
                popup.addListener(new JBPopupListener() {
                    @Override
                    public void beforeShown(LightweightWindowEvent event) {
                        popup.removeListener(this);
                        //noinspection SSBasedInspection
                        SwingUtilities.invokeLater(() -> showBeside(popup));
                    }
                });
            }
            return;
        }

        watchBeside(besideContent);
        placeBeside(besideContent);
    }

    /**
     * Places the popup by the size its content asks for now, not by the one it was cut to when it was placed before.
     */
    @RequiredUIAccess
    private void placeBeside(JComponent besideContent) {
        if (!isDisposed()) {
            // a size set before the popup is shown is what it is shown with
            Dimension forcedSize = myState == State.INIT ? myForcedSize : null;
            Dimension size = forcedSize != null ? new Dimension(forcedSize) : myContent.computePreferredSize();
            placeBeside(besideContent, size, forcedSize == null);
        }
    }

    /**
     * Shows the popup beside the content of the other one, or moves it there when it is shown already. The size is
     * applied together with the place: which side is taken depends on it, and it is cut to the room at that side.
     *
     * @param fitHeight whether the height is the one the content asks for, and so has to hold the horizontal scroll bar
     *                  the content gets when it is shown narrower than it asks to be
     */
    @RequiredUIAccess
    private void placeBeside(JComponent besideContent, Dimension size, boolean fitHeight) {
        if (isDisposed() || isBusy() || !besideContent.isShowing() || myState != State.INIT && myState != State.SHOWN) {
            return;
        }

        BesideAdjuster adjuster = new BesideAdjuster(besideContent);
        Rectangle bounds = adjuster.place(size);
        if (fitHeight && bounds.width < myContent.computePreferredSize().width) {
            size = new Dimension(size.width, size.height + getHorizontalScrollBarHeight());
            bounds = adjuster.place(size);
        }

        if (myState == State.INIT) {
            if (!bounds.getSize().equals(size)) {
                // the ad text is a part of the size already
                setSize(bounds.getSize(), false);
            }
            Point besideLocation = besideContent.getLocationOnScreen();
            show(new RelativePoint(besideContent, new Point(bounds.x - besideLocation.x, bounds.y - besideLocation.y)));
            return;
        }

        Window window = getContentWindow(myContent);
        if (window != null && !window.getBounds().equals(bounds)) {
            window.setBounds(bounds);
            updateMaskAndAlpha(window);
        }
    }

    private static class BesideAdjuster extends PopupPositionManager.PositionAdjuster {
        private BesideAdjuster(JComponent besideContent) {
            super(besideContent);
        }

        /**
         * At the right, at the left when only that is wide enough, and at the wider of the two when neither is. What
         * does not fit is cut.
         */
        private Rectangle place(Dimension size) {
            Rectangle right = crop(myScreenRect, positionRight(myScreenRect.getSize()));
            Rectangle left = crop(myScreenRect, positionLeft(myScreenRect.getSize()));

            if (size.width <= right.width || size.width > left.width && right.width >= left.width) {
                return crop(right, new Rectangle(right.x, right.y, size.width, size.height));
            }
            return crop(left, new Rectangle(left.x + left.width - size.width, left.y, size.width, size.height));
        }
    }

    /**
     * Whether the component is in the window of a popup which was shown beside {@code besideContent}, or in a window
     * opened from that one. Such a popup is a companion of the popup the content belongs to, so a press on it is not
     * a press outside of that popup. The component of a press which was not dispatched yet is the window itself, so
     * it is the windows which are compared.
     */
    static boolean isInPopupBeside(@Nullable Component component, JComponent besideContent) {
        Window window = component == null ? null : UIUtil.getWindow(component);
        if (window == null) {
            return false;
        }

        for (JBPopup each : all.toStrongList()) {
            if (each instanceof AbstractPopup popup && popup.myBesideContent == besideContent) {
                Window popupWindow = popup.getPopupWindow();
                if (popupWindow != null && SwingUtilities.isDescendingFrom(window, popupWindow)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void watchBeside(JComponent besideContent) {
        if (myBesideContent == besideContent) {
            return;
        }

        unwatchBeside();

        HierarchyBoundsListener listener = new HierarchyBoundsAdapter() {
            @Override
            @RequiredUIAccess
            public void ancestorMoved(HierarchyEvent e) {
                placeBeside(besideContent);
            }

            @Override
            @RequiredUIAccess
            public void ancestorResized(HierarchyEvent e) {
                placeBeside(besideContent);
            }
        };
        besideContent.addHierarchyBoundsListener(listener);
        myBesideContent = besideContent;
        myBesideListener = listener;
    }

    private void unwatchBeside() {
        JComponent besideContent = myBesideContent;
        HierarchyBoundsListener listener = myBesideListener;
        myBesideContent = null;
        myBesideListener = null;
        if (besideContent != null && listener != null) {
            besideContent.removeHierarchyBoundsListener(listener);
        }
    }

    @RequiredUIAccess
    public void show(Component owner, int aScreenX, int aScreenY, boolean considerForcedXY) {
        if (UiInterceptors.tryIntercept(this)) {
            return;
        }
        if (ApplicationManager.getApplication() != null && ApplicationManager.getApplication().isHeadlessEnvironment()) {
            return;
        }
        if (isDisposed()) {
            throw new IllegalStateException("Popup was already disposed. Recreate a new instance to show again");
        }

        UIAccess.assertIsUIThread();
        assert myState == State.INIT : "Popup was already shown. Recreate a new instance to show again.";

        buildCaptionRightToolbar();

        debugState("show popup", State.INIT);
        myState = State.SHOWING;

        installProjectDisposer();
        addActivity();

        boolean shouldShow = beforeShow();
        if (!shouldShow) {
            removeActivity();
            debugState("rejected to show popup", State.SHOWING);
            myState = State.INIT;
            return;
        }

        prepareToShow();
        installWindowHook(this);

        Dimension sizeToSet = getStoredSize();
        if (myForcedSize != null) {
            sizeToSet = myForcedSize;
        }

        Rectangle screen = ScreenUtil.getScreenRectangle(aScreenX, aScreenY);
        if (myLocateWithinScreen) {
            Dimension preferredSize = myContent.getPreferredSize();
            Object o = myContent.getClientProperty(FIRST_TIME_SIZE);
            if (sizeToSet == null && o instanceof Dimension dimension) {
                int w = dimension.width;
                int h = dimension.height;
                if (w > 0) {
                    preferredSize.width = w;
                }
                if (h > 0) {
                    preferredSize.height = h;
                }
                sizeToSet = preferredSize;
            }
            Dimension size = sizeToSet != null ? sizeToSet : preferredSize;
            if (size.width > screen.width) {
                size.width = screen.width;
                sizeToSet = size;
            }
            if (size.height > screen.height) {
                size.height = screen.height;
                sizeToSet = size;
            }
        }

        if (sizeToSet != null) {
            JBInsets.addTo(sizeToSet, myContent.getInsets());

            sizeToSet.width = Math.max(sizeToSet.width, myContent.getMinimumSize().width);
            sizeToSet.height = Math.max(sizeToSet.height, myContent.getMinimumSize().height);

            myContent.setSize(sizeToSet);
            myContent.setPreferredSize(sizeToSet);
        }

        Point xy = new Point(aScreenX, aScreenY);
        boolean adjustXY = true;
        if (myUseDimServiceForXYLocation) {
            Point storedLocation = getStoredLocation();
            if (storedLocation != null) {
                xy = storedLocation;
                adjustXY = false;
            }
        }

        if (adjustXY) {
            Insets insets = myContent.getInsets();
            if (insets != null) {
                xy.x -= insets.left;
                xy.y -= insets.top;
            }
        }

        if (considerForcedXY && myForcedLocation != null) {
            xy = myForcedLocation;
        }

        fixLocateByContent(xy, false);

        Rectangle targetBounds = new Rectangle(xy, myContent.getPreferredSize());
        if (targetBounds.width > screen.width || targetBounds.height > screen.height) {
            LOG.warn("huge popup requested: " + targetBounds.width + " x " + targetBounds.height);
        }
        Rectangle original = new Rectangle(targetBounds);
        if (myLocateWithinScreen) {
            ScreenUtil.moveToFit(targetBounds, screen, null);
        }

        if (myMouseOutCanceller != null) {
            myMouseOutCanceller.myEverEntered = targetBounds.equals(original);
        }

        myOwner = getFrameOrDialog(owner); // use correct popup owner for non-modal dialogs too
        if (myOwner == null) {
            myOwner = owner;
        }

        myRequestorComponent = owner;

        boolean forcedDialog = myMayBeParent
            || Platform.current().os().isMac() && !isIdeFrame(myOwner) && myOwner != null && myOwner.isShowing();

        PopupComponent.Factory factory = getFactory(myForcedHeavyweight || myResizable, forcedDialog);
        myNativePopup = factory.isNativePopup();
        Component popupOwner = myOwner;
        if (popupOwner instanceof RootPaneContainer root && !(isIdeFrame(myOwner) && !Registry.is("popup.fix.ide.frame.owner"))) {
            // JDK uses cached heavyweight popup for a window ancestor
            popupOwner = root.getRootPane();
            LOG.debug("popup owner fixed for JDK cache");
        }
        if (LOG.isDebugEnabled()) {
            LOG.debug("expected preferred size: " + myContent.getPreferredSize());
        }
        myPopup = factory.getPopup(popupOwner, myContent, targetBounds.x, targetBounds.y, this);

        if (!factory.isNativeBorder()) {
            myContent.initBorder();
        }

        if (LOG.isDebugEnabled()) {
            LOG.debug("  actual preferred size: " + myContent.getPreferredSize());
        }
        if (targetBounds.width != myContent.getWidth() || targetBounds.height != myContent.getHeight()) {
            // JDK uses cached heavyweight popup that is not initialized properly
            LOG.debug("the expected size is not equal to the actual size");
            Window popup = myPopup.getWindow();
            if (popup != null) {
                popup.setSize(targetBounds.width, targetBounds.height);
                if (myContent.getParent().getComponentCount() != 1) {
                    LOG.debug("unexpected count of components in heavy-weight popup");
                }
            }
            else {
                LOG.debug("cannot fix size for non-heavy-weight popup");
            }
        }

        if (myResizable) {
            JRootPane root = myContent.getRootPane();
            final IdeGlassPaneImpl glass = new IdeGlassPaneImpl(root);
            root.setGlassPane(glass);

            int i = Registry.intValue("ide.popup.resizable.border.sensitivity", 4);
            WindowResizeListener resizeListener =
                new WindowResizeListener(myComponent, myMovable ? JBUI.insets(i) : JBUI.insets(0, 0, i, i), null) {
                    private Cursor myCursor;

                    @Override
                    protected void setCursor(Component content, Cursor cursor) {
                        if (myCursor != cursor || myCursor != Cursor.getDefaultCursor()) {
                            glass.setCursor(cursor, this);
                            myCursor = cursor;

                            if (content instanceof JComponent component) {
                                IdeGlassPaneImpl.savePreProcessedCursor(component, content.getCursor());
                            }
                            super.setCursor(content, cursor);
                        }
                    }

                    @Override
                    protected void notifyResized() {
                        myResizeListeners.forEach(Runnable::run);
                    }
                };
            glass.addMousePreprocessor(resizeListener, this);
            glass.addMouseMotionPreprocessor(resizeListener, this);
            myResizeListener = resizeListener;
        }

        if (myCaption != null && myMovable) {
            WindowMoveListener moveListener = new WindowMoveListener(myCaption) {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (e.isConsumed()) {
                        return;
                    }
                    if (UIUtil.isCloseClick(e) && myCaption.isWithinPanel(e)) {
                        cancel();
                    }
                    else {
                        super.mousePressed(e);
                    }
                }
            };
            myCaption.addMouseListener(moveListener);
            myCaption.addMouseMotionListener(moveListener);
            MyContentPanel saved = myContent;
            Disposer.register(this, () -> {
                ListenerUtil.removeMouseListener(saved, moveListener);
                ListenerUtil.removeMouseMotionListener(saved, moveListener);
            });
            myMoveListener = moveListener;
        }

        for (JBPopupListener listener : myListeners) {
            listener.beforeShown(new LightweightWindowEvent(this));
        }

        myPopup.setRequestFocus(myRequestFocus);

        Window window = getContentWindow(myContent);
        if (isIdeFrame(window)) {
            LOG.warn("Lightweight popup is shown using AbstractPopup class. But this class is not supposed to work with lightweight popups.");
        }

        window.setFocusableWindowState(myRequestFocus);
        window.setFocusable(myRequestFocus);

        // Swing popup default always on top state is set in true
        window.setAlwaysOnTop(false);

        if (myFocusable) {
            FocusTraversalPolicy focusTraversalPolicy = new FocusTraversalPolicy() {
                @Override
                public Component getComponentAfter(Container aContainer, Component aComponent) {
                    return getComponent();
                }

                private Component getComponent() {
                    return myPreferredFocusedComponent == null ? myComponent : myPreferredFocusedComponent;
                }

                @Override
                public Component getComponentBefore(Container aContainer, Component aComponent) {
                    return getComponent();
                }

                @Override
                public Component getFirstComponent(Container aContainer) {
                    return getComponent();
                }

                @Override
                public Component getLastComponent(Container aContainer) {
                    return getComponent();
                }

                @Override
                public Component getDefaultComponent(Container aContainer) {
                    return getComponent();
                }
            };
            window.setFocusTraversalPolicy(focusTraversalPolicy);
            Disposer.register(this, () -> window.setFocusTraversalPolicy(null));
        }

        window.setAutoRequestFocus(myRequestFocus);

        String data = getUserData(String.class);
        boolean popupIsSimpleWindow = "TRUE".equals(getContent().getClientProperty("BookmarkPopup"));
        myContent.getRootPane().putClientProperty("SIMPLE_WINDOW", "SIMPLE_WINDOW".equals(data) || popupIsSimpleWindow);

        myWindow = window;
        if (myNormalWindowLevel) {
            myWindow.setType(Window.Type.NORMAL);
        }
        setMinimumSize(myMinSize);

        TouchBarControllerInternal touchBarController = (TouchBarControllerInternal) TouchBarController.getInstance();
        touchBarController.showPopupItems(this, myComponent);

        myPopup.show();
        Rectangle bounds = window.getBounds();

        PopupLocationTracker.register(this);

        if (bounds.width > screen.width || bounds.height > screen.height) {
            ScreenUtil.fitToScreen(bounds);
            window.setBounds(bounds);
        }

        WindowAction.setEnabledFor(myPopup.getWindow(), myResizable);

        myWindowListener = new MyWindowListener();
        window.addWindowListener(myWindowListener);
        window.addComponentListener(myWindowListener);

        if (myWindow != null) {
            // dialog wrapper-based popups do this internally through peer,
            // for other popups like jdialog-based we should exclude them manually, but
            // we still have to be able to use IdeFrame as parent
            if (!myMayBeParent && !(myWindow instanceof Frame)) {
                WindowManager.getInstance().doNotSuggestAsParent(TargetAWT.from(myWindow));
            }
        }

        Runnable afterShow = () -> {
            if (isDisposed()) {
                LOG.debug("popup is disposed after showing");
                removeActivity();
                return;
            }
            if ((myPreferredFocusedComponent instanceof AbstractButton || myPreferredFocusedComponent instanceof JTextField) && myFocusable) {
                IJSwingUtilities.moveMousePointerOn(myPreferredFocusedComponent);
            }

            removeActivity();

            afterShow();
        };

        if (myRequestFocus) {
            if (myPreferredFocusedComponent != null) {
                myPreferredFocusedComponent.requestFocus();
            }
            else {
                _requestFocus();
            }

            window.setAutoRequestFocus(myRequestFocus);

            SwingUtilities.invokeLater(afterShow);
        }
        else {
            //noinspection SSBasedInspection
            SwingUtilities.invokeLater(() -> {
                if (isDisposed()) {
                    removeActivity();
                    return;
                }

                afterShow.run();
            });
        }
        debugState("popup shown", State.SHOWING);
        myState = State.SHOWN;
    }

    private static boolean isIdeFrame(Component component) {
        if (!(component instanceof Window window)) {
            return false;
        }
        consulo.ui.Window uiWindow = TargetAWT.from(window);
        return uiWindow.getUserData(IdeFrame.KEY) != null;
    }

    @Override
    public void focusPreferredComponent() {
        _requestFocus();
    }

    private void installProjectDisposer() {
        Component c = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (c != null) {
            DataContext context = DataManager.getInstance().getDataContext(c);
            Project project = context.getData(Project.KEY);
            if (project != null) {
                myProjectDisposable = () -> {
                    if (!isDisposed()) {
                        Disposer.dispose(this);
                    }
                };
                Disposer.register(project, myProjectDisposable);
            }
        }
    }

    //Sometimes just after popup was shown the WINDOW_ACTIVATED cancels it
    private static void installWindowHook(AbstractPopup popup) {
        if (popup.myCancelOnWindow) {
            popup.myCancelOnWindow = false;
            new Alarm(popup).addRequest(() -> popup.myCancelOnWindow = true, 100);
        }
    }

    private void addActivity() {
        UiActivityMonitor.getInstance().addActivity(myActivityKey);
    }

    private void removeActivity() {
        UiActivityMonitor.getInstance().removeActivity(myActivityKey);
    }

    private void prepareToShow() {
        MouseAdapter mouseAdapter = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                Rectangle bounds = getBoundsOnScreen(myContent);
                if (bounds != null) {
                    bounds.x -= 2;
                    bounds.y -= 2;
                    bounds.width += 4;
                    bounds.height += 4;
                }
                if (bounds == null || !bounds.contains(e.getLocationOnScreen())) {
                    cancel();
                }
            }
        };
        myContent.addMouseListener(mouseAdapter);
        Disposer.register(this, () -> myContent.removeMouseListener(mouseAdapter));

        myContent.addKeyListener(mySpeedSearch);

        if (myCancelOnMouseOutCallback != null || myCancelOnWindow) {
            myMouseOutCanceller = new Canceller();
            Toolkit.getDefaultToolkit()
                .addAWTEventListener(
                    myMouseOutCanceller,
                    MOUSE_EVENT_MASK | WINDOW_ACTIVATED | WINDOW_GAINED_FOCUS | MOUSE_MOTION_EVENT_MASK
                );
        }

        ChildFocusWatcher focusWatcher = new ChildFocusWatcher(myContent) {
            @Override
            protected void onFocusGained(FocusEvent event) {
                setWindowActive(true);
            }

            @Override
            protected void onFocusLost(FocusEvent event) {
                setWindowActive(false);
            }
        };
        Disposer.register(this, focusWatcher);

        mySpeedSearchPatternField = new SearchTextField(false) {
            @Override
            protected void onFieldCleared() {
                mySpeedSearch.reset();
            }
        };
        mySpeedSearchPatternField.getTextEditor().setFocusable(mySpeedSearchAlwaysShown);

        if (mySpeedSearchAlwaysShown) {
            setHeaderComponent(mySpeedSearchPatternField);
            mySpeedSearchPatternField.setBorder(JBUI.Borders.customLine(JBColor.border(), 1, 0, 1, 0));
            mySpeedSearchPatternField.getTextEditor().setBorder(JBUI.Borders.empty(4, 6));
        }

        if (Platform.current().os().isMac()) {
            RelativeFont.TINY.install(mySpeedSearchPatternField);
        }
    }

    private Window updateMaskAndAlpha(Window window) {
        if (window == null) {
            return null;
        }

        if (!window.isDisplayable() || !window.isShowing()) {
            return window;
        }

        WindowManagerEx wndManager = getWndManager();
        if (wndManager == null) {
            return window;
        }

        if (!wndManager.isAlphaModeEnabled(window)) {
            return window;
        }

        if (myAlpha != myLastAlpha) {
            wndManager.setAlphaModeRatio(window, myAlpha);
            myLastAlpha = myAlpha;
        }

        if (myMaskProvider != null) {
            Dimension size = window.getSize();
            Shape mask = myMaskProvider.getMask(size);
            wndManager.setWindowMask(window, mask);
        }

        WindowManagerEx.WindowShadowMode mode =
            myShadowed ? WindowManagerEx.WindowShadowMode.NORMAL : WindowManagerEx.WindowShadowMode.DISABLED;
        WindowManagerEx.getInstanceEx().setWindowShadow(window, mode);

        return window;
    }

    private static WindowManagerEx getWndManager() {
        return ApplicationManager.getApplication() != null ? WindowManagerEx.getInstanceEx() : null;
    }

    @Override
    public boolean isDisposed() {
        return myContent == null;
    }

    protected boolean beforeShow() {
        if (ApplicationManager.getApplication() == null) {
            return true;
        }
        StackingPopupDispatcher.getInstance().onPopupShown(this, myInStack);
        return true;
    }

    protected void afterShow() {
    }

    public final boolean requestFocus() {
        if (!myFocusable) {
            return false;
        }

        getFocusManager().doWhenFocusSettlesDown(this::_requestFocus);

        return true;
    }

    private void _requestFocus() {
        if (!myFocusable) {
            return;
        }

        JComponent toFocus =
            ObjectUtil.chooseNotNull(myPreferredFocusedComponent, mySpeedSearchAlwaysShown ? mySpeedSearchPatternField : null);
        if (toFocus != null) {
            IdeFocusManager.getGlobalInstance().doWhenFocusSettlesDown(() -> {
                if (!myDisposed) {
                    IdeFocusManager.getGlobalInstance().requestFocus(toFocus, true);
                }
            });
        }
    }

    private IdeFocusManager getFocusManager() {
        if (myProject != null) {
            return ProjectIdeFocusManager.getInstance(myProject);
        }
        if (myOwner != null) {
            return IdeFocusManager.findInstanceByComponent(myOwner);
        }
        return IdeFocusManager.findInstance();
    }

    private static JComponent getTargetComponent(Component aComponent) {
        if (aComponent instanceof JComponent jComponent) {
            return jComponent;
        }
        if (aComponent instanceof RootPaneContainer rootPaneContainer) {
            return rootPaneContainer.getRootPane();
        }

        LOG.error("Cannot find target for:" + aComponent);
        return null;
    }

    private PopupComponent.Factory getFactory(boolean forceHeavyweight, boolean forceDialog) {
        if (Registry.is("allow.dialog.based.popups")) {
            boolean noFocus = !myFocusable || !myRequestFocus;
            boolean cannotBeDialog = noFocus;

            if (!cannotBeDialog && (isPersistent() || forceDialog)) {
                return new PopupComponent.Factory.Dialog();
            }
        }
        if (forceHeavyweight) {
            return new PopupComponent.Factory.AwtHeavyweight();
        }
        return new PopupComponent.Factory.AwtDefault();
    }

   
    @Override
    public JComponent getContent() {
        return myContent;
    }

    @Override
    public @Nullable UIAccess getUIAccess() {
        Project project = myProject;
        return project == null ? null : project.getUIAccess();
    }

    public void setCouldPin(@Nullable Predicate<? super JBPopup> couldPin) {
        myPinCallback = couldPin;
    }

    private void buildCaptionRightToolbar() {
        if (myCaption == null) {
            return;
        }

        List<AnAction> rightActions = new ArrayList<>(myHeaderRightActions);

        Predicate<? super JBPopup> pinCallback = myPinCallback;
        if (pinCallback != null) {
            Image icon = ToolWindowManagerEx
                .getInstanceEx(myProject != null ? myProject : ProjectUIUtil.guessCurrentProject((JComponent) myOwner))
                .getLocationIcon(ToolWindowId.FIND, PlatformIconGroup.generalPin_tab());

            rightActions.add(new PinToToolWindowAction(pinCallback::test, icon, this));
        }
        else if (myCancelButtonInfo != null) {
            rightActions.add(new ClosePopupAction(myCancelButtonInfo.tooltipText(), myCancelButtonInfo.icon(), this));
        }

        if (!rightActions.isEmpty()) {
            ActionToolbar toolbar = ActionManager.getInstance()
                .createActionToolbar("PopupRight", ActionGroup.newImmutableBuilder().addAll(rightActions).build(), true);
            toolbar.setMiniMode(true);
            toolbar.setTargetComponent(myContent);

            myCaption.setRightComponent(toolbar.getComponent());
        }
    }

    public void setLocation(RelativePoint p) {
        if (isBusy()) {
            return;
        }

        setLocation(p, myPopup);
    }

    private static void setLocation(RelativePoint p, PopupComponent popup) {
        if (popup == null) {
            return;
        }

        Window wnd = popup.getWindow();
        assert wnd != null;

        wnd.setLocation(p.getScreenPoint());
    }

    @Override
    @RequiredUIAccess
    public void pack(boolean width, boolean height) {
        JComponent besideContent = myBesideContent;
        if (besideContent != null && besideContent.isShowing()) {
            packBeside(besideContent, width, height);
            return;
        }

        Dimension size = calculateSizeForPack(width, height);
        if (size == null) {
            return;
        }

        Window window = getContentWindow(myContent);
        if (window != null) {
            window.setSize(size);
        }
    }

    /**
     * The room of a popup which stands beside another one is that at the sides of the other popup, whichever the new
     * size fits, not what is left of the screen past the place the popup is at.
     */
    @RequiredUIAccess
    private void packBeside(JComponent besideContent, boolean width, boolean height) {
        if (!isVisible() || !width && !height) {
            return;
        }

        Window window = getContentWindow(myContent);
        if (window == null) {
            return;
        }

        Dimension size = myContent.computePreferredSize();
        if (!width) {
            size.width = window.getWidth();
        }
        if (!height) {
            size.height = window.getHeight();
        }
        placeBeside(besideContent, size, height);
    }

    protected @Nullable Dimension calculateSizeForPack(boolean width, boolean height) {
        if (!isVisible() || !width && !height || isBusy()) {
            return null;
        }

        Dimension size = getSize();
        Dimension prefSize = myContent.computePreferredSize();
        Point location = !myLocateWithinScreen ? null : getLocationOnScreen();
        Rectangle screen = location == null ? null : ScreenUtil.getScreenRectangle(location);

        if (width) {
            size.width = prefSize.width;
            if (screen != null) {
                int delta = screen.width + screen.x - location.x;
                if (size.width > delta) {
                    size.width = delta;
                }
            }
        }

        if (height) {
            if (size.width < prefSize.width) {
                // we shrank horizontally - need to increase height to fit the horizontal scrollbar
                prefSize.height += getHorizontalScrollBarHeight();
            }
            size.height = prefSize.height;
            if (screen != null) {
                int delta = screen.height + screen.y - location.y;
                if (size.height > delta) {
                    size.height = delta;
                }
            }
        }

        return size;
    }

    private @Nullable JScrollBar findHorizontalScrollBar() {
        JScrollPane pane = ScrollUtil.findScrollPane(myContent);
        if (pane == null || ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER == pane.getHorizontalScrollBarPolicy()) {
            return null;
        }
        return pane.getHorizontalScrollBar();
    }

    /**
     * The height a horizontal scroll bar takes from the content, zero when the content does not get one.
     */
    private int getHorizontalScrollBarHeight() {
        if (Platform.current().os().isMac() && !Registry.is("mac.scroll.horizontal.gap")) {
            return 0;
        }
        JScrollBar bar = findHorizontalScrollBar();
        return bar == null ? 0 : bar.getPreferredSize().height;
    }

    @Override
    public JComponent getComponent() {
        return myComponent;
    }

    public Project getProject() {
        return myProject;
    }

    @Override
    @RequiredUIAccess
    public void dispose() {
        if (myState == State.SHOWN) {
            LOG.debug("shown popup must be cancelled");
            cancel();
        }
        if (myState == State.DISPOSE) {
            return;
        }

        debugState("dispose popup", State.INIT, State.CANCEL);
        myState = State.DISPOSE;

        if (myDisposed) {
            return;
        }
        myDisposed = true;

        if (LOG.isDebugEnabled()) {
            LOG.debug("start disposing " + myContent);
        }

        Disposer.dispose(this, false);

        UIAccess.assertIsUIThread();

        unwatchBeside();

        if (myPopup != null) {
            cancel(myDisposeEvent);
        }

        if (myContent != null) {
            Container parent = myContent.getParent();
            if (parent != null) {
                parent.remove(myContent);
            }
            myContent.removeAll();
            myContent.removeKeyListener(mySpeedSearch);
        }
        myContent = null;
        myPreferredFocusedComponent = null;
        myComponent = null;
        myCallBack = null;
        myListeners.clear();

        if (myMouseOutCanceller != null) {
            Toolkit toolkit = Toolkit.getDefaultToolkit();
            // it may happen, but have no idea how
            // http://www.jetbrains.net/jira/browse/IDEADEV-21265
            if (toolkit != null) {
                toolkit.removeAWTEventListener(myMouseOutCanceller);
            }
        }
        myMouseOutCanceller = null;

        if (myFinalRunnable != null) {
            ModalityState modalityState = ModalityState.nonModal();
            Runnable finalRunnable = myFinalRunnable;

            getFocusManager().doWhenFocusSettlesDown(() -> {

                if (ModalityState.nonModal().equals(modalityState)) {
                    finalRunnable.run();
                }
                else {
                    LOG.debug("Final runnable of popup is skipped");
                }
                // Otherwise the UI has changed unexpectedly and the action is likely not applicable.
                // And we don't want finalRunnable to perform potentially destructive actions
                //   in the context of a suddenly appeared modal dialog.
            });
            myFinalRunnable = null;
        }

        if (LOG.isDebugEnabled()) {
            LOG.debug("stop disposing content");
        }
    }

    private void resetWindow() {
        if (myWindow != null && getWndManager() != null) {
            getWndManager().resetWindow(myWindow);
            if (myWindowListener != null) {
                myWindow.removeComponentListener(myWindowListener);
                myWindow.removeWindowListener(myWindowListener);
            }

            if (myWindow instanceof RootPaneContainer container) {
                JRootPane root = container.getRootPane();
                root.putClientProperty(KEY, null);
                if (root.getGlassPane() instanceof IdeGlassPaneImpl) {
                    // replace installed glass pane with the default one: JRootPane.createGlassPane()
                    JPanel glass = new JPanel();
                    glass.setName(root.getName() + ".glassPane");
                    glass.setVisible(false);
                    glass.setOpaque(false);
                    root.setGlassPane(glass);
                }
            }

            myWindow = null;
            myWindowListener = null;
        }
    }

    public void storeDimensionSize() {
        if (myDimensionServiceKey != null) {
            Dimension size = myContent.getSize();
            JBInsets.removeFrom(size, myContent.getInsets());
            getWindowStateService(myProject).putSize(myDimensionServiceKey, new Size2D(size.width, size.height));
        }
    }

    private void storeLocation(Point xy) {
        if (myDimensionServiceKey != null) {
            getWindowStateService(myProject).putLocation(myDimensionServiceKey, new Point2D(xy.x, xy.y));
        }
    }

    public static class MyContentPanel extends JPanel implements DataProvider, UiDataProvider {
        private final Border myBorder;

        private @Nullable DataProvider myDataProvider;

        public MyContentPanel(Border border) {
            super(new BorderLayout());
            myBorder = border;
            putClientProperty(UIUtil.TEXT_COPY_ROOT, Boolean.TRUE);
        }

        public void initBorder() {
            setBorder(myBorder);
        }

        public Dimension computePreferredSize() {
            if (isPreferredSizeSet()) {
                Dimension setSize = getPreferredSize();
                setPreferredSize(null);
                Dimension result = getPreferredSize();
                setPreferredSize(setSize);
                return result;
            }
            return getPreferredSize();
        }

        @Override
        public @Nullable Object getData(Key dataId) {
            return myDataProvider != null ? myDataProvider.getData(dataId) : null;
        }

        @Override
        public void uiDataSnapshot(DataSink sink) {
        }

        public void setDataProvider(@Nullable DataProvider dataProvider) {
            myDataProvider = dataProvider;
        }
    }

    public boolean isCancelOnClickOutside() {
        return myCancelOnClickOutside;
    }

    public boolean isCancelOnWindowDeactivation() {
        return myCancelOnWindowDeactivation;
    }

    private class Canceller implements AWTEventListener {
        private boolean myEverEntered;

        @Override
        public void eventDispatched(AWTEvent event) {
            switch (event.getID()) {
                case WINDOW_ACTIVATED:
                case WINDOW_GAINED_FOCUS:
                    if (myCancelOnWindow && myPopup != null && isCancelNeeded((WindowEvent) event, myPopup.getWindow())) {
                        cancel();
                    }
                    break;
                case MOUSE_ENTERED:
                    if (withinPopup(event)) {
                        myEverEntered = true;
                    }
                    break;
                case MOUSE_MOVED:
                case MOUSE_PRESSED:
                    if (myCancelOnMouseOutCallback != null && myEverEntered && !withinPopup(event)) {
                        if (myCancelOnMouseOutCallback.check((MouseEvent) event)) {
                            cancel();
                        }
                    }
                    break;
            }
        }

        private boolean withinPopup(AWTEvent event) {
            MouseEvent mouse = (MouseEvent) event;
            Rectangle bounds = getBoundsOnScreen(myContent);
            return bounds != null && bounds.contains(mouse.getLocationOnScreen());
        }
    }

    @Override
    public void setLocation(Point screenPoint) {
        if (myPopup == null) {
            myForcedLocation = screenPoint;
        }
        else if (!isBusy()) {
            Insets insets = myContent.getInsets();
            if (insets != null && (insets.top != 0 || insets.left != 0)) {
                screenPoint = new Point(screenPoint.x - insets.left, screenPoint.y - insets.top);
            }
            moveTo(myContent, screenPoint, myLocateByContent ? myHeaderPanel.getPreferredSize() : null);
        }
    }

    public static Window moveTo(JComponent content, Point screenPoint, Dimension headerCorrectionSize) {
        Window wnd = getContentWindow(content);
        if (wnd != null) {
            wnd.setCursor(Cursor.getDefaultCursor());
            if (headerCorrectionSize != null) {
                screenPoint.y -= headerCorrectionSize.height;
            }
            wnd.setLocation(screenPoint);
        }
        return wnd;
    }

    private static Window getContentWindow(Component content) {
        Window window = SwingUtilities.getWindowAncestor(content);
        if (window == null) {
            if (LOG.isDebugEnabled()) {
                LOG.debug("no window ancestor for " + content);
            }
        }
        return window;
    }

   
    @Override
    public Point getLocationOnScreen() {
        Window window = getContentWindow(myContent);
        Point screenPoint = window == null ? new Point() : window.getLocation();
        fixLocateByContent(screenPoint, false);
        Insets insets = myContent.getInsets();
        if (insets != null) {
            screenPoint.x += insets.left;
            screenPoint.y += insets.top;
        }
        return screenPoint;
    }

    @Override
    public void setSize(Dimension size) {
        setSize(size, true);
    }

    private void setSize(Dimension size, boolean adjustByContent) {
        if (isBusy()) {
            return;
        }

        Dimension toSet = new Dimension(size);
        if (adjustByContent) {
            toSet.height += getAdComponentHeight();
        }
        if (myPopup == null) {
            myForcedSize = toSet;
        }
        else {
            updateMaskAndAlpha(setSize(myContent, toSet));
        }
    }

    protected final int getAdComponentHeight() {
        return myAdComponent != null ? myAdComponent.getPreferredSize().height + JBUIScale.scale(1) : 0;
    }

    @Override
    public Dimension getSize() {
        if (myPopup != null) {
            Window popupWindow = getContentWindow(myContent);
            if (popupWindow != null) {
                Dimension size = popupWindow.getSize();
                size.height -= getAdComponentHeight();
                return size;
            }
        }
        return myForcedSize;
    }

    @Override
    public void moveToFitScreen() {
        if (myPopup == null || isBusy()) {
            return;
        }

        Window popupWindow = getContentWindow(myContent);
        if (popupWindow == null) {
            return;
        }
        Rectangle bounds = popupWindow.getBounds();

        ScreenUtil.moveRectangleToFitTheScreen(bounds);
        setLocation(bounds.getLocation());
        setSize(bounds.getSize(), false);
    }

    public static Window setSize(JComponent content, Dimension size) {
        Window popupWindow = getContentWindow(content);
        if (popupWindow == null) {
            return null;
        }
        JBInsets.addTo(size, content.getInsets());
        content.setPreferredSize(size);
        popupWindow.pack();
        return popupWindow;
    }

    @Override
    public void setCaption(String title) {
        if (myCaption instanceof LabeledTitlePanel titlePanel) {
            titlePanel.setText(title);
        }
    }

    protected void setSpeedSearchAlwaysShown() {
        assert myState == State.INIT;
        mySpeedSearchAlwaysShown = true;
    }

    private class MyWindowListener extends WindowAdapter implements ComponentListener {

        @Override
        public void windowOpened(WindowEvent e) {
            updateMaskAndAlpha(myWindow);
        }

        @Override
        public void windowClosing(WindowEvent e) {
            close();
        }

        @Override
        public void componentResized(ComponentEvent e) {
        }

        @Override
        public void componentMoved(ComponentEvent e) {
        }

        @Override
        public void componentShown(ComponentEvent e) {
        }

        @Override
        public void componentHidden(ComponentEvent e) {
            if (isWaylandToolkit()) {
                close();
            }
        }

        private void close() {
            resetWindow();
            cancel();
        }
    }

    @Override
    public boolean isPersistent() {
        return !myCancelOnClickOutside && !myCancelOnWindow;
    }

    @Override
    public boolean isNativePopup() {
        return myNativePopup;
    }

    @Override
    public void setUiVisible(boolean visible) {
        if (myPopup != null) {
            if (visible) {
                myPopup.show();
                Window window = getPopupWindow();
                if (window != null && myRestoreWindowSize != null) {
                    window.setSize(myRestoreWindowSize);
                    myRestoreWindowSize = null;
                }
            }
            else {
                Window window = getPopupWindow();
                if (window != null) {
                    myRestoreWindowSize = window.getSize();
                    window.setVisible(false);
                }
            }
        }
    }

    public Window getPopupWindow() {
        return myPopup != null ? myPopup.getWindow() : null;
    }

    public void setUserData(List<Object> userData) {
        myUserData = userData;
    }

    @Override
    public <T> T getUserData(Class<T> userDataClass) {
        if (myUserData != null) {
            for (Object o : myUserData) {
                if (userDataClass.isInstance(o)) {
                    return userDataClass.cast(o);
                }
            }
        }
        return null;
    }

    @Override
    public boolean isModalContext() {
        return myModalContext;
    }

    @Override
    public boolean isFocused() {
        if (myComponent != null && isFocused(new Component[]{SwingUtilities.getWindowAncestor(myComponent)})) {
            return true;
        }
        return isFocused(myFocusOwners);
    }

    public static boolean isFocused(@Nullable Component[] components) {
        if (components == null) {
            return false;
        }

        Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();

        if (owner == null) {
            return false;
        }

        Window wnd = UIUtil.getWindow(owner);

        for (Component each : components) {
            if (each != null && SwingUtilities.isDescendingFrom(owner, each)) {
                Window eachWindow = UIUtil.getWindow(each);
                if (eachWindow == wnd) {
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    public boolean isCancelKeyEnabled() {
        return myCancelKeyEnabled;
    }

   
    public CaptionPanel getTitle() {
        return myCaption;
    }

    private void setHeaderComponent(JComponent c) {
        boolean doRevalidate = false;
        if (myHeaderComponent != null) {
            myHeaderPanel.remove(myHeaderComponent);
            myHeaderComponent = null;
            doRevalidate = true;
        }

        if (c != null) {
            myHeaderPanel.add(c, BorderLayout.CENTER);
            myHeaderComponent = c;

            if (isVisible()) {
                Dimension size = myContent.getSize();
                if (size.height < c.getPreferredSize().height * 2) {
                    size.height += c.getPreferredSize().height;
                    // the size of the content, so the ad text is counted already
                    setSize(size, false);
                }
            }

            doRevalidate = true;
        }

        if (doRevalidate) {
            myContent.revalidate();
        }
    }

    public void setWarning(LocalizeValue text) {
        JBLabel label = new JBLabel(text.get(), PlatformIconGroup.generalBalloonwarning(), SwingConstants.CENTER);
        label.setOpaque(true);
        Color color = TargetAWT.to(HintUtil.getInformationColor());
        label.setBackground(color);
        label.setBorder(BorderFactory.createLineBorder(color, 3));
        myHeaderPanel.add(label, BorderLayout.SOUTH);
    }

    @Override
    public void addListener(JBPopupListener listener) {
        myListeners.add(listener);
    }

    @Override
    public void removeListener(JBPopupListener listener) {
        myListeners.remove(listener);
    }

    protected void onSpeedSearchPatternChanged() {
    }

    @Override
    public Component getOwner() {
        return myRequestorComponent;
    }

    @Override
    public void setMinimumSize(Dimension size) {
        //todo: consider changing only the caption panel minimum size
        Dimension sizeFromHeader = myHeaderPanel.getPreferredSize();

        if (sizeFromHeader == null) {
            sizeFromHeader = myHeaderPanel.getMinimumSize();
        }

        if (sizeFromHeader == null) {
            int minimumSize = myWindow.getGraphics().getFontMetrics(myHeaderPanel.getFont()).getHeight();
            sizeFromHeader = new Dimension(minimumSize, minimumSize);
        }

        if (size == null) {
            myMinSize = sizeFromHeader;
        }
        else {
            int width = Math.max(size.width, sizeFromHeader.width);
            int height = Math.max(size.height, sizeFromHeader.height);
            myMinSize = new Dimension(width, height);
        }

        if (myWindow != null) {
            Rectangle screenRectangle = ScreenUtil.getScreenRectangle(myWindow.getLocation());
            int width = Math.min(screenRectangle.width, myMinSize.width);
            int height = Math.min(screenRectangle.height, myMinSize.height);
            myWindow.setMinimumSize(new Dimension(width, height));
        }
    }

    public void setOkHandler(Runnable okHandler) {
        myOkHandler = okHandler;
    }

    @Override
    public void setFinalRunnable(Runnable finalRunnable) {
        myFinalRunnable = finalRunnable;
    }

    public void setOk(boolean ok) {
        myOk = ok;
    }

    @Override
    public void setDataProvider(DataProvider dataProvider) {
        if (myContent != null) {
            myContent.setDataProvider(dataProvider);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        Predicate<? super KeyEvent> handler = myKeyEventHandler;
        if (handler != null && handler.test(e)) {
            return true;
        }
        if (isCloseRequest(e) && myCancelKeyEnabled && !mySpeedSearch.isHoldingFilter()) {
            cancel(e);
            return true;
        }
        return false;
    }

    @Override
    public Dimension getHeaderPreferredSize() {
        return myHeaderPanel.getPreferredSize();
    }

    @Override
    public Dimension getFooterPreferredSize() {
        return myAdComponent == null ? new Dimension(0, 0) : myAdComponent.getPreferredSize();
    }

    @Deprecated
    public static boolean isCloseRequest(KeyEvent e) {
        return UIUtil.isCloseRequest(e);
    }

    private Point fixLocateByContent(Point location, boolean save) {
        Dimension size = !myLocateByContent ? null : myHeaderPanel.getPreferredSize();
        if (size != null) {
            location.y -= save ? -size.height : size.height;
        }
        return location;
    }

    protected boolean isBusy() {
        return myResizeListener != null && myResizeListener.isBusy() || myMoveListener != null && myMoveListener.isBusy();
    }

    /**
     * Returns the first frame (or dialog) ancestor of the component.
     * Note that this method returns the component itself if it is a frame (or dialog).
     *
     * @param component the component used to find corresponding frame (or dialog)
     * @return the first frame (or dialog) ancestor of the component; or {@code null}
     * if the component is not a frame (or dialog) and is not contained inside a frame (or dialog)
     * @see UIUtil#getWindow
     */
    private static Component getFrameOrDialog(Component component) {
        while (component != null) {
            if (component instanceof Window) {
                return component;
            }
            component = component.getParent();
        }
        return null;
    }

    private static @Nullable Point getLocationOnScreen(@Nullable Component component) {
        return component == null || !component.isShowing() ? null : component.getLocationOnScreen();
    }

    private static @Nullable Rectangle getBoundsOnScreen(@Nullable Component component) {
        Point point = getLocationOnScreen(component);
        return point == null ? null : new Rectangle(point, component.getSize());
    }

   
    public static List<JBPopup> getChildPopups(Component component) {
        return ContainerUtil.filter(
            all.toStrongList(),
            popup -> {
                Component owner = popup.getOwner();
                while (owner != null) {
                    if (owner.equals(component)) {
                        return true;
                    }
                    owner = owner.getParent();
                }
                return false;
            }
        );
    }

    @Override
    public boolean canShow() {
        return myState == State.INIT;
    }

   
    @Override
    public Rectangle getConsumedScreenBounds() {
        return myWindow.getBounds();
    }

    @Override
    public Window getUnderlyingWindow() {
        return myWindow.getOwner();
    }

    /**
     * Passed listener will be notified if popup is resized by user (using mouse)
     */
    public void addResizeListener(Runnable runnable, Disposable parentDisposable) {
        myResizeListeners.add(runnable);
        Disposer.register(parentDisposable, () -> myResizeListeners.remove(runnable));
    }

    /**
     * Tells whether the popup should be closed when some window becomes activated/focused
     */
    private boolean isCancelNeeded(WindowEvent event, @Nullable Window popup) {
        Window window = event.getWindow();
        if (window == null || popup == null) {
            return true;
        }

        if (SwingUtilities.isDescendingFrom(window, popup) || !myFocusable && SwingUtilities.isDescendingFrom(popup, window)) {
            return false;
        }

        if (isWaylandToolkit()) {
            return !Objects.equals(window, popup.getOwner());
        }

        return true;
    }

    private static boolean isWaylandToolkit() {
        return Platform.current().os() instanceof UnixOperationSystem os && os.isWayland();
    }

    private @Nullable Point getStoredLocation() {
        if (myDimensionServiceKey == null) {
            return null;
        }
        Point2D location = getWindowStateService(myProject).getLocation(myDimensionServiceKey);
        return TargetAWT.to(location);
    }

    public void setForcedHeavyweight(boolean forcedHeavyweight) {
        myForcedHeavyweight = forcedHeavyweight;
    }

    private @Nullable Dimension getStoredSize() {
        if (myDimensionServiceKey == null) {
            return null;
        }
        Size2D size = getWindowStateService(myProject).getSize(myDimensionServiceKey);
        return TargetAWT.to(size);
    }

   
    private static WindowStateService getWindowStateService(@Nullable Project project) {
        return project == null ? ApplicationWindowStateService.getInstance() : ProjectWindowStateService.getInstance(project);
    }
}
