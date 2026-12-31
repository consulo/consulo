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
package consulo.desktop.qt.ui.impl;

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.Popup;
import consulo.ui.PopupOptions;
import consulo.ui.PopupPosition;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.event.PopupCloseEvent;
import consulo.ui.impl.PopupStyleState;
import consulo.ui.impl.ToastPresentation;
import consulo.ui.style.ComponentColors;
import io.qt.core.QEvent;
import io.qt.core.QMargins;
import io.qt.core.QMetaObject;
import io.qt.core.QObject;
import io.qt.core.QPoint;
import io.qt.core.QRect;
import io.qt.core.QRectF;
import io.qt.core.QSize;
import io.qt.core.QTimer;
import io.qt.core.Qt;
import io.qt.gui.QBrush;
import io.qt.gui.QCloseEvent;
import io.qt.gui.QColor;
import io.qt.gui.QCursor;
import io.qt.gui.QImage;
import io.qt.gui.QGuiApplication;
import io.qt.gui.QKeyEvent;
import io.qt.gui.QMouseEvent;
import io.qt.gui.QPaintEvent;
import io.qt.gui.QPainter;
import io.qt.gui.QPainterPath;
import io.qt.gui.QPalette;
import io.qt.gui.QPen;
import io.qt.gui.QRegion;
import io.qt.gui.QResizeEvent;
import io.qt.gui.QScreen;
import io.qt.widgets.QApplication;
import io.qt.widgets.QFrame;
import io.qt.widgets.QLabel;
import io.qt.widgets.QSizeGrip;
import io.qt.widgets.QToolButton;
import io.qt.widgets.QVBoxLayout;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A frameless surface which floats over the frame.
 * <p/>
 * It is a {@code Qt::ToolTip}, which is neither of the two obvious choices, because those are the two which do not
 * work on wayland. A {@code Qt::Popup} becomes a grabbing {@code xdg_popup} and the compositor dismisses one which
 * was not opened from the input event it holds the serial of - every popup here is raised from a queued ui-access
 * call, the click long over by then, so it was torn down the moment it went up. A {@code Qt::Tool} becomes an
 * ordinary top level, and a wayland top level is not allowed to place itself: the position is dropped and the
 * compositor puts the window where it likes, which on plasma is the middle of the window it belongs to - measured
 * against kwin, a {@code Qt::Tool} asked for the point under a button landed exactly on the centre of the frame.
 * {@code Qt::ToolTip} with a transient parent is the one type qt maps onto an ungrabbed {@code xdg_popup}: placed
 * against its parent, and left standing until it is closed.
 * <p/>
 * The price is that an ungrabbed popup is never handed the keyboard - it stays with the frame - and that qt routes
 * neither the mouse nor the keyboard to it the way it does to a {@code Qt::Popup}. So dismissing on a click
 * outside, dismissing on escape, and the keys the content lives on are all read from an application wide event
 * filter instead of the grab a popup would have had - the same thing {@link DesktopQtMenuImpl#popupDetached} does.
 * <p/>
 * {@link Popup} is sealed, so the two frontend popups implement their own side of it and share only what is here.
 *
 * @author VISTALL
 * @since 2026-08-16
 */
public abstract class DesktopQtPopupImpl extends QtComponentDelegate<QWidget> implements Disposable {
    /** what the border rule of the popup is written against, so it reaches the frame and none of its children */
    private static final String ourObjectName = "consuloQtPopup";

    /** {@code Popup.borderCornerRadius} of the awt look and feel */
    static final int ourCornerRadius = 4;

    private static final int ourArrowWidth = 16;
    private static final int ourArrowHeight = 8;
    private static final int ourArrowInset = 20;

    private static final int ourCloseButtonSize = 16;
    private static final int ourCloseButtonLeftGap = 2;
    private static final int ourCloseButtonRightGap = 8;
    private static final int ourCloseButtonTopGap = 6;

    private static final String ourSkipShadowProperty = "_KDE_NET_WM_SKIP_SHADOW";

    /** what is left between a popup and the popup it was opened beside */
    private static final int ourBesideGap = 5;

    private class DragStrip extends QWidget {
        private @Nullable QPoint myPressOffset;

        private DragStrip(QWidget parent) {
            super(parent);
            setFixedHeight(6);
            setCursor(new QCursor(Qt.CursorShape.SizeAllCursor));
        }

        @Override
        protected void mousePressEvent(QMouseEvent event) {
            if (event.button() == Qt.MouseButton.LeftButton) {
                myPressOffset = event.globalPosition().toPoint().minus(myComponent.pos());
                event.accept();
            }
        }

        @Override
        protected void mouseMoveEvent(QMouseEvent event) {
            QPoint pressOffset = myPressOffset;
            if (pressOffset != null) {
                myAnchorPoint = null;
                myComponent.move(event.globalPosition().toPoint().minus(pressOffset));
                event.accept();
            }
        }

        @Override
        protected void mouseReleaseEvent(QMouseEvent event) {
            myPressOffset = null;
        }
    }

    private class QtPopup extends QFrame {
        private DesktopQtPopupSide mySide = DesktopQtPopupSide.NONE;
        private int myArrowPosition;

        private @Nullable QImage myShadow;
        private @Nullable QSize myShadowSize;
        private @Nullable DesktopQtPopupSide myShadowSide;
        private int myShadowArrowPosition;
        private boolean myShadowGlassy;

        QtPopup() {
            super(null, Qt.WindowType.ToolTip, Qt.WindowType.FramelessWindowHint, Qt.WindowType.WindowStaysOnTopHint);
        }

        /**
         * A rounded border of a style sheet is only drawn by the widget which carries it - a child of it keeps its
         * own square corners and covers the arc, and the window behind the arc stays opaque. Masking the window to
         * the same shape is what takes both away, since a mask clips the whole subtree and the window with it.
         */
        @Override
        protected void resizeEvent(QResizeEvent event) {
            super.resizeEvent(event);

            updateShape();

            placeSizeGrip();
            placeCloseButton();
        }

        @Override
        protected void paintEvent(QPaintEvent event) {
            if (!myOptions.hasArrow()) {
                super.paintEvent(event);
                return;
            }

            QPalette palette = palette();
            ColorValue backgroundColor = myStyle.background(DesktopQtPopupImpl.this.getBackgroundColor());
            QColor background = backgroundColor != null
                ? TargetQt.to(backgroundColor)
                : DesktopQtStyleApplier.themeColor(ComponentColors.LAYOUT, palette.color(QPalette.ColorRole.Window));
            ColorValue borderColor = myStyle.border();
            QColor border = borderColor != null
                ? TargetQt.to(borderColor)
                : DesktopQtStyleApplier.themeColor(ComponentColors.BORDER, palette.color(QPalette.ColorRole.Mid));

            QPainter painter = new QPainter(this);
            try {
                painter.setRenderHint(QPainter.RenderHint.Antialiasing, true);

                if (!testAttribute(Qt.WidgetAttribute.WA_TranslucentBackground)) {
                    QImage behind = snapshot(0);
                    if (behind != null) {
                        painter.drawImage(behind.offset(), behind);
                    }
                }
                painter.drawImage(0, 0, shadow());

                QPainterPath path = outline(0.5);
                if (myStyle.isGlassy()) {
                    paintBackdrop(painter, outline(0));
                    background.setAlphaF(background.alphaF() * ToastPresentation.GLASSY_OPACITY);
                }
                painter.fillPath(path, new QBrush(background));
                painter.setPen(new QPen(border));
                painter.drawPath(path);
            }
            finally {
                painter.end();
            }
        }

        /**
         * The popup is a window of its own, and without a compositor nothing behind a window shows through it - the
         * window it hangs under is what lies behind it, so that is rendered and blurred here and the popup stays
         * opaque. Other popups are left out.
         */
        private void paintBackdrop(QPainter painter, QPainterPath shape) {
            int margin = 2 * ToastPresentation.GLASSY_BLUR;
            QImage snapshot = snapshot(margin);
            if (snapshot == null) {
                return;
            }

            QImage blurred = DesktopQtBlur.blur(snapshot, 2 * ToastPresentation.GLASSY_BLUR);
            painter.save();
            try {
                painter.setClipPath(shape);
                painter.drawImage(snapshot.offset(), blurred);
            }
            finally {
                painter.restore();
            }
        }

        /**
         * The window the popup hangs under, rendered where this popup covers it and {@code margin} around - the
         * offset of the image is where it goes in this popup.
         */
        private @Nullable QImage snapshot(int margin) {
            QWidget window = parentWidget();
            if (window == null) {
                return null;
            }

            QPoint origin = window.mapFromGlobal(mapToGlobal(new QPoint(0, 0)));
            QRect area = new QRect(origin.x() - margin, origin.y() - margin, width() + 2 * margin, height() + 2 * margin)
                .intersected(window.rect());
            if (area.isEmpty()) {
                return null;
            }

            QImage snapshot = new QImage(area.width(), area.height(), QImage.Format.Format_ARGB32_Premultiplied);
            snapshot.fill(palette().color(QPalette.ColorRole.Window));
            QPainter snapshotPainter = new QPainter(snapshot);
            try {
                window.render(snapshotPainter, new QPoint(0, 0), new QRegion(area));
            }
            finally {
                snapshotPainter.end();
            }
            snapshot.setOffset(new QPoint(area.x() - origin.x(), area.y() - origin.y()));
            return snapshot;
        }

        private QImage shadow() {
            QSize size = size();
            QImage shadow = myShadow;
            if (shadow == null || !size.equals(myShadowSize) || mySide != myShadowSide || myArrowPosition != myShadowArrowPosition
                || myStyle.isGlassy() != myShadowGlassy) {
                shadow = DesktopQtPopupShadow.render(outline(0), width(), height());
                if (myStyle.isGlassy()) {
                    QPainter cut = new QPainter(shadow);
                    try {
                        cut.setRenderHint(QPainter.RenderHint.Antialiasing, true);
                        cut.setCompositionMode(QPainter.CompositionMode.CompositionMode_Clear);
                        cut.fillPath(outline(1), new QBrush(new QColor(0, 0, 0)));
                    }
                    finally {
                        cut.end();
                    }
                }
                myShadow = shadow;
                myShadowSize = size;
                myShadowSide = mySide;
                myShadowArrowPosition = myArrowPosition;
                myShadowGlassy = myStyle.isGlassy();
            }
            return shadow;
        }

        void setArrow(boolean shown, boolean atTop) {
            setArrowSide(!shown ? DesktopQtPopupSide.NONE : atTop ? DesktopQtPopupSide.TOP : DesktopQtPopupSide.BOTTOM);
        }

        void setArrowSide(DesktopQtPopupSide side) {
            mySide = side;

            QMargins shadow = shadowInsets();
            myLayout.setContentsMargins(
                shadow.left() + 1 + (side == DesktopQtPopupSide.LEFT ? ourArrowHeight : 0),
                shadow.top() + 1 + (side == DesktopQtPopupSide.TOP ? ourArrowHeight : 0),
                shadow.right() + 1 + closeStripWidth() + (side == DesktopQtPopupSide.RIGHT ? ourArrowHeight : 0),
                shadow.bottom() + 1 + (side == DesktopQtPopupSide.BOTTOM ? ourArrowHeight : 0)
            );

            // the body moves inside the window when the arrow changes sides, and the window need not change size for it
            placeCloseButton();
        }

        /**
         * The body of the popup inside its window - what is left once the shadow and the arrow are taken off.
         */
        private QRect bodyRect() {
            QMargins shadow = shadowInsets();
            int left = shadow.left() + (mySide == DesktopQtPopupSide.LEFT ? ourArrowHeight : 0);
            int top = shadow.top() + (mySide == DesktopQtPopupSide.TOP ? ourArrowHeight : 0);
            int right = shadow.right() + (mySide == DesktopQtPopupSide.RIGHT ? ourArrowHeight : 0);
            int bottom = shadow.bottom() + (mySide == DesktopQtPopupSide.BOTTOM ? ourArrowHeight : 0);
            return new QRect(left, top, width() - left - right, height() - top - bottom);
        }

        void pointArrowAt(int position) {
            myArrowPosition = position;

            updateShape();
            update();
        }

        /**
         * A popup which draws its own shadow keeps the whole window - the shadow is painted over what lies behind
         * it - unless the mask only takes the input, where the shadow shows through a translucent window anyway.
         */
        private void updateShape() {
            if (myOptions.hasArrow() && !isMaskOnlyForInput()) {
                clearMask();
                return;
            }
            setMask(new QRegion(outline(0).toFillPolygon().toPolygon()));
        }

        private QPainterPath outline(double inset) {
            QMargins shadow = shadowInsets();
            QRect bodyRect = bodyRect();
            int left = bodyRect.x();
            int top = bodyRect.y();
            int right = width() - left - bodyRect.width();
            int bottom = height() - top - bodyRect.height();

            QPainterPath body = new QPainterPath();
            body.addRoundedRect(
                new QRectF(left + inset, top + inset, width() - left - right - 2 * inset, height() - top - bottom - 2 * inset),
                ourCornerRadius,
                ourCornerRadius
            );

            if (mySide == DesktopQtPopupSide.NONE) {
                return body;
            }

            double halfWidth = ourArrowWidth / 2.0;
            QPainterPath arrow = new QPainterPath();
            if (mySide.isVertical()) {
                double x = Math.max(
                    shadow.left() + ourCornerRadius + halfWidth,
                    Math.min(width() - shadow.right() - ourCornerRadius - halfWidth, myArrowPosition)
                );
                double baseY = mySide == DesktopQtPopupSide.TOP ? top + inset + 1 : height() - bottom - inset - 1;
                double tipY = mySide == DesktopQtPopupSide.TOP ? shadow.top() + inset : height() - shadow.bottom() - inset;
                arrow.moveTo(x - halfWidth, baseY);
                arrow.lineTo(x, tipY);
                arrow.lineTo(x + halfWidth, baseY);
            }
            else {
                double y = Math.max(
                    shadow.top() + ourCornerRadius + halfWidth,
                    Math.min(height() - shadow.bottom() - ourCornerRadius - halfWidth, myArrowPosition)
                );
                double baseX = mySide == DesktopQtPopupSide.LEFT ? left + inset + 1 : width() - right - inset - 1;
                double tipX = mySide == DesktopQtPopupSide.LEFT ? shadow.left() + inset : width() - shadow.right() - inset;
                arrow.moveTo(baseX, y - halfWidth);
                arrow.lineTo(tipX, y);
                arrow.lineTo(baseX, y + halfWidth);
            }
            arrow.closeSubpath();

            return body.united(arrow);
        }

        @Override
        protected void closeEvent(QCloseEvent event) {
            super.closeEvent(event);

            closed();
        }
    }

    /**
     * Gives back the dismissal the mouse and keyboard grab of a {@code Qt::Popup} used to carry.
     */
    private class DismissWatcher extends QObject {
        @Override
        public boolean eventFilter(QObject watched, QEvent event) {
            // the dialog in front of the popup has the mouse and the keys for itself
            if (mySteppedAside) {
                return super.eventFilter(watched, event);
            }

            QEvent.Type type = event.type();

            // a press reaches the QWindow of the frame before it reaches the widget it lands on, and a window
            // carries no widget to test - the widget the same press is handed to next answers this properly.
            // QApplication#widgetAt cannot be asked instead: wayland tells no one where the pointer is
            if (type == QEvent.Type.MouseButtonPress
                && myOptions.isCancelOnClickOutside()
                && watched instanceof QWidget widget
                && !ownsWidget(widget)) {
                close();
                return false;
            }

            if (type == QEvent.Type.KeyPress && event instanceof QKeyEvent keyEvent) {
                if (myOptions.isCancelOnEscape() && keyEvent.key() == Qt.Key.Key_Escape.value()) {
                    close();

                    // the innermost popup installed its filter last and a filter installed last is called first, so
                    // taking the key here is what leaves the popup which owns this one standing
                    return true;
                }

                // an ungrabbed xdg_popup is never handed the wayland keyboard, so the arrows and the return key the
                // content lives on are delivered to the frame and have to be carried over by hand. qt offers the
                // key twice, to the window and then to the widget it settled on - only the second carries a widget
                if (myOptions.isRequestFocus()
                    && isVisible()
                    && watched instanceof QWidget widget
                    && !ownsWidget(widget)) {
                    QWidget target = keyboardTarget();
                    if (target != null) {
                        QApplication.sendEvent(target, keyEvent);
                        // qt offers a key nothing accepted to the parents of the widget next, and each of them would
                        // carry it over once more
                        keyEvent.accept();
                        return true;
                    }
                }
            }

            return super.eventFilter(watched, event);
        }
    }

    protected final PopupOptions myOptions;
    protected final PopupStyleState myStyle = new PopupStyleState();

    private final QtPopup myPopup;

    private final QVBoxLayout myLayout;

    private final DismissWatcher myDismissWatcher = new DismissWatcher();

    /** hidden behind a modal dialog, see {@link #stepAside} */
    private boolean mySteppedAside;

    private final TargetWatcher myTargetWatcher = new TargetWatcher();
    private @Nullable QWidget myPointedWidget;
    /** the watched widget is a popup this one stands beside, rather than something its arrow points at */
    private boolean myBeside;

    private int myMinimumWidth;
    /** the widest the popup gets beside another one when the room there is less than its content asks for, otherwise 0 */
    private int myWidthLimit;

    private @Nullable QWidget myAnchorWidget;
    private @Nullable QRect myAnchorPoint;

    private @Nullable QSizeGrip mySizeGrip;
    private @Nullable QToolButton myCloseButton;

    private @Nullable QLabel myTitleLabel;
    private @Nullable DragStrip myDragStrip;
    private @Nullable QtComponentDelegate<?> myContent;

    private QMetaObject.@Nullable Connection myFocusConnection;

    private boolean myDisposed;
    private boolean myCloseFired;

    public DesktopQtPopupImpl(PopupOptions options) {
        myOptions = options;

        QtPopup popup = new QtPopup();

        popup.setObjectName(ourObjectName);

        myComponent = popup;
        myPopup = popup;

        // a frameless window carries no chrome of its own, and without a border of some kind the content bleeds
        // into whatever the popup floats over. the rule draws it rather than the frame shape, since only a style
        // sheet can round the corners
        if (options.hasArrow()) {
            popup.setAttribute(Qt.WidgetAttribute.WA_TranslucentBackground, isMaskOnlyForInput());
            popup.setProperty(ourSkipShadowProperty, true);
        }
        else {
            setOwnStyleSheet(DesktopQtStyleApplier.popupFrameStyleSheet(ourObjectName, ourCornerRadius));
        }

        // an ungrabbed xdg_popup is never the active window on wayland - measured on kwin, a shown popup answers
        // isActiveWindow() false - and qt then paints every selection of it out of the Inactive group, so a list
        // in a popup came out with the washed out selection of a window nobody is working in
        popup.setPalette(DesktopQtStyleApplier.alwaysActive(popup.palette()));

        myComponent.setFocusPolicy(options.isRequestFocus() ? Qt.FocusPolicy.StrongFocus : Qt.FocusPolicy.NoFocus);

        // a popup which reports on what the user is doing somewhere else - the lookup is driven from the editor -
        // must not pull the window focus away from where they are working
        if (!options.isRequestFocus()) {
            myComponent.setAttribute(Qt.WidgetAttribute.WA_ShowWithoutActivating, true);
        }

        myLayout = new QVBoxLayout();
        // the rule draws the border inside the rect of the widget, and a child placed at the very corner covers it
        myLayout.setContentsMargins(1, 1, 1, 1);
        myLayout.setSpacing(0);
        myComponent.setLayout(myLayout);

        if (options.isMovable()) {
            DragStrip dragStrip = new DragStrip(myComponent);
            myLayout.addWidget(dragStrip);
            myDragStrip = dragStrip;
        }

        if (options.isResizable()) {
            QSizeGrip sizeGrip = new QSizeGrip(myComponent);
            sizeGrip.resize(sizeGrip.sizeHint());
            mySizeGrip = sizeGrip;
            placeSizeGrip();
        }

        if (options.hasCloseButton()) {
            // not in the layout: the control stands in a strip the layout leaves free beside the content
            QToolButton closeButton = new QToolButton(myComponent);
            closeButton.setAutoRaise(true);
            closeButton.setFocusPolicy(Qt.FocusPolicy.NoFocus);
            closeButton.setIcon(toHostQIcon(PlatformIconGroup.ideNotificationClose()));
            closeButton.setIconSize(new QSize(ourCloseButtonSize, ourCloseButtonSize));
            closeButton.setFixedSize(ourCloseButtonSize, ourCloseButtonSize);
            closeButton.setStyleSheet("QToolButton { border: none; padding: 0px; background: transparent; }");
            closeButton.clicked.connect(() -> close());
            myCloseButton = closeButton;
            myLayout.setContentsMargins(1, 1, 1 + closeStripWidth(), 1);
            placeCloseButton();
        }

        TargetQt.register(myComponent, this);
    }

    @Override
    protected QWidget createQt(QWidget parent) {
        throw new UnsupportedOperationException();
    }

    @Override
    protected void initialize(QWidget component) {
        throw new UnsupportedOperationException();
    }

    @RequiredUIAccess
    public void setTitle(@Nullable String title) {
        QLabel label = myTitleLabel;

        if (title == null || title.isEmpty()) {
            if (label != null) {
                myLayout.removeWidget(label);
                label.dispose();
                myTitleLabel = null;
            }
            return;
        }

        if (label == null) {
            label = new QLabel(myComponent);
            label.setContentsMargins(8, 4, 8, 4);
            myLayout.insertWidget(headerIndex(), label);
            myTitleLabel = label;
        }

        label.setText(title);
    }

    protected void updateFrameStyleSheet() {
        setOwnStyleSheet(DesktopQtStyleApplier.popupFrameStyleSheet(
            ourObjectName,
            ourCornerRadius,
            myStyle.background(getBackgroundColor()),
            myStyle.border()
        ));
    }

    @Override
    @RequiredUIAccess
    public void setBackgroundColor(@Nullable ColorValue background) {
        super.setBackgroundColor(background);

        if (myOptions.hasArrow()) {
            myComponent.setAutoFillBackground(false);
        }
        else {
            updateFrameStyleSheet();
        }

        myComponent.update();
    }

    @RequiredUIAccess
    public void setMinimumWidth(int width) {
        myMinimumWidth = Math.max(width, 0);
        applyMinimumWidth();
    }

    private void applyMinimumWidth() {
        // the layout holds the window at least as wide as its content, unless the window has a minimum of its own
        myComponent.setMinimumWidth(myWidthLimit > 0 ? Math.clamp(myMinimumWidth, 1, myWidthLimit) : myMinimumWidth);
    }

    private void setWidthLimit(int widthLimit) {
        if (myWidthLimit == widthLimit) {
            return;
        }

        myWidthLimit = widthLimit;
        applyMinimumWidth();
    }

    @RequiredUIAccess
    public void setContent(Component content) {
        QtComponentDelegate<?> previous = myContent;
        if (previous != null) {
            QWidget widget = previous.toQtComponent();
            if (widget != null) {
                myLayout.removeWidget(widget);
            }
            previous.setParent(null);
        }

        QtComponentDelegate<?> delegate = (QtComponentDelegate<?>) content;
        delegate.setParent(this);
        delegate.bind(myComponent, null);

        QWidget contentWidget = delegate.toQtComponent();

        // the popup already draws a border of its own, and a list or a tree brings a sunken frame with it - two
        // rules around the same rectangle is what made every popup look double walled
        if (contentWidget instanceof QFrame frame) {
            frame.setFrameShape(QFrame.Shape.NoFrame);
        }

        // the palette of the popup does not reach a widget which was bound with one of its own, and the content is
        // where the selection is actually drawn
        if (contentWidget != null) {
            contentWidget.setPalette(DesktopQtStyleApplier.alwaysActive(contentWidget.palette()));
        }

        myLayout.insertWidget(headerIndex() + (myTitleLabel == null ? 0 : 1), contentWidget);

        if (contentWidget != null && myComponent.isVisible()) {
            contentWidget.show();
        }

        myContent = delegate;

        // nothing lays a window out from above, so a popup is only ever the size it was told to take
        fitToContent();

        placeSizeGrip();
    }

    private int headerIndex() {
        return myDragStrip == null ? 0 : 1;
    }

    private void placeSizeGrip() {
        QSizeGrip sizeGrip = mySizeGrip;
        if (sizeGrip == null) {
            return;
        }

        sizeGrip.move(myComponent.width() - sizeGrip.width() - 1, myComponent.height() - sizeGrip.height() - 1);
        sizeGrip.raise();
    }

    /**
     * The width of the strip the close control stands in, at the end of the body; nothing when there is no such control.
     */
    private int closeStripWidth() {
        return myCloseButton == null ? 0 : ourCloseButtonLeftGap + ourCloseButtonSize + ourCloseButtonRightGap;
    }

    private void placeCloseButton() {
        QToolButton closeButton = myCloseButton;
        if (closeButton == null || closeButton.isDisposed()) {
            return;
        }

        QRect body = myPopup.bodyRect();
        int x = body.x() + body.width() - closeButton.width() - ourCloseButtonRightGap;
        int y = Math.min(body.y() + ourCloseButtonTopGap, body.y() + body.height() - closeButton.height() - 1);
        closeButton.move(Math.max(x, body.x() + 1), Math.max(y, body.y() + 1));
        closeButton.raise();
    }

    /**
     * Opens the popup at a point inside {@code target} rather than against the component as a whole - the popup
     * hangs under whatever the point belongs to, so a caret line is not covered by it.
     */
    @RequiredUIAccess
    protected void showAtComponent(Component target, int x, int y, int anchorHeight) {
        QWidget widget = toQtWidget(target);
        if (widget == null) {
            return;
        }

        setOwner(widget);

        unwatchTarget();
        QRect anchorPoint = new QRect(x, y, 0, Math.max(0, anchorHeight));
        myAnchorPoint = anchorPoint;

        showAtGlobal(placeAtPoint(widget, anchorPoint));
    }

    @RequiredUIAccess
    protected void moveToPoint(int x, int y, int anchorHeight) {
        QWidget widget = myAnchorWidget;
        if (!isVisible() || myAnchorPoint == null || widget == null || widget.isDisposed()) {
            return;
        }

        QRect anchorPoint = new QRect(x, y, 0, Math.max(0, anchorHeight));
        myAnchorPoint = anchorPoint;

        myComponent.move(placeAtPoint(widget, anchorPoint));
    }

    private QPoint placeAtPoint(QWidget widget, QRect anchor) {
        QPoint point = widget.mapToGlobal(new QPoint(anchor.x(), anchor.y()));
        int anchorHeight = anchor.height();
        boolean arrow = myOptions.hasArrow();

        PopupPosition requested = myOptions.getPosition();
        if (arrow && (requested == PopupPosition.END || requested == PopupPosition.START)) {
            return placePointingAtRect(new QRect(point.x(), point.y(), 0, anchorHeight));
        }

        QMargins shadow = shadowInsets();
        int left = arrow ? point.x() - ourArrowInset - shadow.left() : point.x();

        if (myOptions.getPosition() == PopupPosition.TOP) {
            myPopup.setArrow(arrow, false);
            fitToContent();

            QPoint above = new QPoint(left, point.y() - myComponent.height() + shadow.bottom());
            if (fitsAbove(widget, above)) {
                return placePointingAt(above, point.x());
            }
        }

        myPopup.setArrow(arrow, true);
        return placePointingAt(new QPoint(left, point.y() + anchorHeight - shadow.top()), point.x());
    }

    @RequiredUIAccess
    protected void showBeside(QWidget widget, int rowOffset) {
        setOwner(widget);
        fitToContent();

        QPoint right = widget.mapToGlobal(new QPoint(widget.width(), rowOffset));
        QRect available = availableGeometry(right);
        if (available != null && right.x() + myComponent.width() > available.x() + available.width()) {
            QPoint left = widget.mapToGlobal(new QPoint(-myComponent.width(), rowOffset));
            if (left.x() >= available.x()) {
                showAtGlobal(left);
                return;
            }
        }

        showAtGlobal(right);
    }

    /**
     * Opens the popup beside the window of another popup, their tops aligned, or - when it is already up - puts it
     * back there. It is hung under that window, which is what keeps a click in it from dismissing the other popup:
     * its dismiss watcher walks the parents of whatever was pressed, and finds itself among them.
     */
    @RequiredUIAccess
    protected void showBesidePopup(QWidget ownerWidget) {
        checkNotDisposed();

        if (ownerWidget.isDisposed() || !ownerWidget.isVisible()) {
            return;
        }

        if (myComponent.isVisible()) {
            if (myPointedWidget != ownerWidget || !myBeside) {
                unwatchTarget();
                watchBeside(ownerWidget);
            }

            myComponent.move(clampToScreen(fitBeside(ownerWidget)));
            return;
        }

        unwatchTarget();
        setOwner(ownerWidget);
        showAtGlobal(fitBeside(ownerWidget));

        watchBeside(ownerWidget);
    }

    private void watchBeside(QWidget ownerWidget) {
        myPointedWidget = ownerWidget;
        myBeside = true;
        ownerWidget.installEventFilter(myTargetWatcher);
    }

    /**
     * Gives the popup its size and answers the point it stands at: the end side of the widget, or its start side when
     * the popup does not fit the screen at the end. A popup which fits neither is cut to the room of the wider side -
     * kept as wide as its content it would be moved back into the screen, over the widget it stands beside.
     */
    private QPoint fitBeside(QWidget widget) {
        QPoint origin = widget.mapToGlobal(new QPoint(0, 0));
        int endX = origin.x() + widget.width() + ourBesideGap;
        QRect available = availableGeometry(origin);
        if (available == null) {
            setWidthLimit(0);
            fitToContent();
            return new QPoint(endX, origin.y());
        }

        int endRoom = available.x() + available.width() - endX;
        int startRoom = origin.x() - ourBesideGap - available.x();
        int width = Math.max(contentSize().width(), myMinimumWidth);
        boolean atEnd = width <= endRoom || width > startRoom && endRoom >= startRoom;

        int room = atEnd ? endRoom : startRoom;
        setWidthLimit(width > room ? Math.max(room, 1) : 0);
        fitToContent();

        return new QPoint(atEnd ? endX : origin.x() - ourBesideGap - myComponent.width(), origin.y());
    }

    @RequiredUIAccess
    protected void showPointingAtWidget(QWidget widget) {
        QPoint origin = widget.mapToGlobal(new QPoint(0, 0));
        setOwner(widget);
        showAtGlobal(placePointingAtRect(new QRect(origin.x(), origin.y(), widget.width(), widget.height())));

        unwatchTarget();
        myPointedWidget = widget;
        widget.installEventFilter(myTargetWatcher);
    }

    private class TargetWatcher extends QObject {
        @Override
        public boolean eventFilter(QObject watched, QEvent event) {
            QEvent.Type type = event.type();
            QWidget widget = myPointedWidget;
            if (widget != null && watched == widget && (type == QEvent.Type.Resize || type == QEvent.Type.Move) && isVisible()) {
                if (myBeside) {
                    myComponent.move(clampToScreen(fitBeside(widget)));
                }
                else {
                    QPoint origin = widget.mapToGlobal(new QPoint(0, 0));
                    repointAt(new QRect(origin.x(), origin.y(), widget.width(), widget.height()));
                }
            }
            return false;
        }
    }

    private void unwatchTarget() {
        QWidget widget = myPointedWidget;
        myPointedWidget = null;
        myBeside = false;
        if (!myDisposed) {
            setWidthLimit(0);
        }
        if (widget != null && !widget.isDisposed() && !myTargetWatcher.isDisposed()) {
            widget.removeEventFilter(myTargetWatcher);
        }
    }

    private void repointAt(QRect target) {
        PopupPosition position = myOptions.getPosition();
        QPoint placed = clampToScreen(placeBeside(position, target));
        boolean vertical = position == PopupPosition.TOP || position == PopupPosition.BOTTOM;
        myPopup.pointArrowAt(vertical
            ? target.x() + target.width() / 2 - placed.x()
            : target.y() + target.height() / 2 - placed.y());
        myComponent.move(placed);
    }

    private QPoint placePointingAtRect(QRect target) {
        QRect available = availableGeometry(target.topLeft());

        PopupPosition position = myOptions.getPosition();
        QPoint placed = placeBeside(position, target);
        if (available != null && !fits(placed, available)) {
            PopupPosition flipped = switch (position) {
                case TOP -> PopupPosition.BOTTOM;
                case BOTTOM -> PopupPosition.TOP;
                case END -> PopupPosition.START;
                case START -> PopupPosition.END;
            };
            QPoint flippedPlaced = placeBeside(flipped, target);
            if (fits(flippedPlaced, available)) {
                position = flipped;
                placed = flippedPlaced;
            }
            else {
                placeBeside(position, target);
            }
        }

        placed = clampToScreen(placed);
        boolean vertical = position == PopupPosition.TOP || position == PopupPosition.BOTTOM;
        myPopup.pointArrowAt(vertical
            ? target.x() + target.width() / 2 - placed.x()
            : target.y() + target.height() / 2 - placed.y());

        return placed;
    }

    private QPoint placeBeside(PopupPosition position, QRect target) {
        myPopup.setArrowSide(switch (position) {
            case TOP -> DesktopQtPopupSide.BOTTOM;
            case BOTTOM -> DesktopQtPopupSide.TOP;
            case END -> DesktopQtPopupSide.LEFT;
            case START -> DesktopQtPopupSide.RIGHT;
        });
        fitToContent();

        int width = myComponent.width();
        int height = myComponent.height();
        QMargins shadow = shadowInsets();
        int middleY = target.y() + target.height() / 2 - height / 2;
        int startX = target.width() > 0
            ? target.x() + target.width() / 2 - (width - shadow.left() - shadow.right()) / 2 - shadow.left()
            : target.x() - shadow.left();
        return switch (position) {
            case TOP -> new QPoint(startX, target.y() - height + shadow.bottom());
            case BOTTOM -> new QPoint(startX, target.y() + target.height() - shadow.top());
            case END -> new QPoint(target.x() + target.width() - shadow.left(), middleY);
            case START -> new QPoint(target.x() - width + shadow.right(), middleY);
        };
    }

    private boolean fits(QPoint position, QRect available) {
        return position.x() >= available.x()
            && position.y() >= available.y()
            && position.x() + myComponent.width() <= available.x() + available.width()
            && position.y() + myComponent.height() <= available.y() + available.height();
    }

    private static @Nullable QRect availableGeometry(QPoint position) {
        QScreen screen = QApplication.screenAt(position);
        if (screen == null) {
            screen = QApplication.primaryScreen();
        }
        return screen == null ? null : screen.availableGeometry();
    }

    private QPoint placePointingAt(QPoint position, int pointX) {
        fitToContent();

        QPoint placed = clampToScreen(position);
        if (myOptions.hasArrow()) {
            myPopup.pointArrowAt(pointX - placed.x());
        }

        return placed;
    }

    private QSize contentSize() {
        return myComponent.sizeHint().expandedTo(myComponent.minimumSizeHint());
    }

    private void fitToContent() {
        QSize size = contentSize();
        if (myWidthLimit > 0) {
            size.setWidth(Math.min(size.width(), myWidthLimit));
        }
        myComponent.resize(size);
    }

    /**
     * The room a popup with an arrow keeps around its outline for the shadow it draws itself.
     */
    private QMargins shadowInsets() {
        return myOptions.hasArrow() ? DesktopQtPopupShadow.insets() : new QMargins(0, 0, 0, 0);
    }

    private static boolean isMaskOnlyForInput() {
        return QGuiApplication.platformName().startsWith("wayland");
    }

    private static boolean fitsAbove(QWidget widget, QPoint position) {
        return position.y() >= widget.window().mapToGlobal(new QPoint(0, 0)).y();
    }

    /**
     * Hands the popup the window it belongs to, which is what makes it a popup at all: qt only maps a surface onto
     * an {@code xdg_popup} when it has a transient parent, and without one the popup is another top level - listed
     * as a window of its own, stacked on its own, and placed by the compositor rather than by consulo.
     */
    @RequiredUIAccess
    protected void setOwner(@Nullable QWidget owner) {
        myAnchorWidget = owner;
        myAnchorPoint = null;

        QWidget window = owner == null ? QApplication.activeWindow() : owner.window();

        if (window == null || window == myComponent || myComponent.parentWidget() == window) {
            return;
        }

        myComponent.setParent(window, myComponent.windowFlags());

        // re-parenting builds the native window again, and the attributes which belong to it go with it
        if (!myOptions.isRequestFocus()) {
            myComponent.setAttribute(Qt.WidgetAttribute.WA_ShowWithoutActivating, true);
        }
    }

    /**
     * Whether the widget belongs to this popup, counting a popup which was opened against it - a submenu is not
     * something the popup which owns it should be dismissed by. A nested popup is re-parented onto the popup which
     * raised it, so walking the parents is what answers this.
     */
    /**
     * What a key carried over from the frame is handed to - the content itself where it has no inner focus of its
     * own, since a list answers the arrows and the return key from the view inside it.
     */
    protected @Nullable QWidget contentWidget() {
        QtComponentDelegate<?> content = myContent;
        return content == null ? null : content.toQtComponent();
    }

    private @Nullable QWidget keyboardTarget() {
        QWidget contentWidget = contentWidget();
        if (contentWidget == null) {
            return null;
        }

        QWidget focused = contentWidget.focusWidget();
        if (focused != null) {
            return focused;
        }

        // the content is not always the widget which answers the keys - a list put inside a layout leaves the
        // layout widget on top, and that one takes no keys at all
        return contentWidget.focusPolicy() == Qt.FocusPolicy.NoFocus ? firstFocusable(contentWidget) : contentWidget;
    }

    private static @Nullable QWidget firstFocusable(QWidget widget) {
        for (QObject child : widget.children()) {
            if (!(child instanceof QWidget childWidget) || !childWidget.isVisible()) {
                continue;
            }

            if (childWidget.focusPolicy() != Qt.FocusPolicy.NoFocus) {
                return childWidget;
            }

            QWidget nested = firstFocusable(childWidget);
            if (nested != null) {
                return nested;
            }
        }

        return null;
    }

    private boolean ownsWidget(@Nullable QWidget widget) {
        for (QWidget current = widget; current != null; current = current.parentWidget()) {
            if (current == myComponent) {
                return true;
            }
        }

        return false;
    }

    @RequiredUIAccess
    protected void showAtGlobal(QPoint position) {
        checkNotDisposed();

        fitToContent();
        myComponent.move(clampToScreen(position));
        myComponent.show();
        myComponent.raise();

        if (myOptions.isRequestFocus()) {
            myComponent.activateWindow();

            // the keyboard belongs to whatever the popup was built around - a list answers the arrows and the
            // return key itself, and neither the frame around it nor a layout it was put into has to do with them
            QWidget target = keyboardTarget();
            (target == null ? myComponent : target).setFocus();
        }

        QApplication.instance().installEventFilter(myDismissWatcher);

        installFocusWatcher();
    }

    /**
     * Closes the popup once the application stops being the one in front: a popup nobody dismissed would otherwise
     * stand over whatever the user turned to.
     * <p/>
     * What is watched is the application losing its focused window rather than the owner being deactivated - a
     * popup is a window of its own, so showing one deactivates the window it belongs to, and reading that as
     * leaving would close every popup the moment it opened.
     */
    private void installFocusWatcher() {
        if (!myOptions.isCancelOnClickOutside() || myFocusConnection != null) {
            return;
        }

        myFocusConnection = QGuiApplication.instance().focusWindowChanged.connect(window -> {
            if (window == null && !mySteppedAside && isVisible()) {
                close();
            }
        });
    }

    private void uninstallFocusWatcher() {
        QMetaObject.Connection connection = myFocusConnection;
        if (connection == null) {
            return;
        }

        myFocusConnection = null;

        QGuiApplication.instance().focusWindowChanged.disconnect(connection);
    }

    /**
     * A browser turns a popover around by itself when there is no room for it; qt places exactly where it is told,
     * so a popup opened near an edge would be drawn half off the screen.
     */
    private QPoint clampToScreen(QPoint position) {
        QScreen screen = QApplication.screenAt(position);
        if (screen == null) {
            screen = QApplication.primaryScreen();
        }

        if (screen == null) {
            return position;
        }

        QRect available = screen.availableGeometry();
        QSize size = myComponent.size();

        int x = Math.min(position.x(), available.x() + available.width() - size.width());
        int y = Math.min(position.y(), available.y() + available.height() - size.height());

        return new QPoint(Math.max(x, available.x()), Math.max(y, available.y()));
    }

    /**
     * The window the popup was hung under, once {@link #setOwner} has run.
     */
    protected @Nullable QWidget ownerWindow() {
        return myComponent.parentWidget();
    }

    protected static @Nullable QWidget toQtWidget(Component component) {
        return component instanceof QtComponentDelegate<?> delegate ? delegate.toQtComponent() : null;
    }

    @RequiredUIAccess
    protected void checkNotDisposed() {
        if (myDisposed) {
            throw new IllegalArgumentException("Popup already disposed");
        }
    }

    @RequiredUIAccess
    public void pack() {
        if (myDisposed) {
            return;
        }

        DesktopQtGeometry.invalidateHierarchy(myComponent);
        myLayout.invalidate();
        myLayout.activate();

        fitToContent();

        if (!myComponent.isVisible()) {
            return;
        }

        QWidget anchorWidget = myAnchorWidget;
        QRect anchorPoint = myAnchorPoint;
        QWidget besideWidget = myBeside ? myPointedWidget : null;
        if (besideWidget != null && !besideWidget.isDisposed() && besideWidget.isVisible()) {
            // a popup which stands at the start side of another one is held by its far edge, so a new size moves it
            myComponent.move(clampToScreen(fitBeside(besideWidget)));
        }
        else if (anchorPoint != null && anchorWidget != null && !anchorWidget.isDisposed()) {
            myComponent.move(placeAtPoint(anchorWidget, anchorPoint));
        }
        else {
            myComponent.move(clampToScreen(myComponent.pos()));
        }
    }

    @RequiredUIAccess
    public void close() {
        if (myDisposed) {
            return;
        }

        QWidget component = myComponent;
        if (component == null || component.isDisposed()) {
            closed();
            return;
        }

        component.close();

        // a close is not always answered with a close event - a window which is not on screen, one which never
        // opened or went down with the window it hangs under, may be closed without a word - and whoever waits
        // for the close would wait for good
        if (!myDisposed) {
            if (!component.isDisposed()) {
                component.hide();
            }
            closed();
        }
    }

    /**
     * Runs for both an api close and a dismissal by the user, so anything registered as a close listener sees
     * every close.
     */
    @RequiredUIAccess
    private void closed() {
        if (myDisposed) {
            return;
        }

        myDisposed = true;

        QApplication.instance().removeEventFilter(myDismissWatcher);
        unwatchTarget();

        uninstallFocusWatcher();

        fireClosed();

        // the widget is still handling its own close event here, and the watcher may be inside the very filter
        // call which closed the popup - deleting either now would pull the object out from under the running
        // event dispatch
        QTimer.singleShot(0, () -> Disposer.dispose(this));
    }

    private void fireClosed() {
        if (myCloseFired) {
            return;
        }

        myCloseFired = true;

        getListenerDispatcher(PopupCloseEvent.class).onEvent(new PopupCloseEvent((Popup) this, DesktopQtCurrentInput.current(myComponent)));
    }

    /**
     * A popup opened against this one hangs under its window, and qt deletes a window together with the window it
     * hangs under - a popup which outlives this one, however briefly, would be left holding a widget which is gone.
     */
    private void releaseChildPopups() {
        QWidget component = myComponent;
        if (component == null || component.isDisposed()) {
            return;
        }

        for (QObject child : new ArrayList<>(component.children())) {
            if (child instanceof QtPopup popup && !popup.isDisposed()) {
                popup.setParent((QWidget) null);
            }
        }
    }

    @Override
    public boolean isVisible() {
        return !myDisposed && myComponent != null && (mySteppedAside || myComponent.isVisible());
    }

    /**
     * A popup stands over every window, so it would cover a modal dialog which is opened from it. It is hidden while
     * the dialog is up, and is still open for whoever has shown it.
     *
     * @return the popups which are to {@link #comeBack} once the dialog is closed
     */
    static List<DesktopQtPopupImpl> stepAside() {
        List<DesktopQtPopupImpl> popups = new ArrayList<>();
        for (QWidget widget : QApplication.topLevelWidgets()) {
            if (widget.isVisible() && TargetQt.from(widget) instanceof DesktopQtPopupImpl popup && !popup.mySteppedAside) {
                popups.add(popup);
            }
        }
        for (DesktopQtPopupImpl popup : popups) {
            popup.mySteppedAside = true;
            popup.myComponent.hide();
        }
        return popups;
    }

    void comeBack() {
        mySteppedAside = false;
        if (!myDisposed) {
            myComponent.show();
            myComponent.raise();
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;

        QApplication.instance().removeEventFilter(myDismissWatcher);

        unwatchTarget();

        uninstallFocusWatcher();

        // disposed by what it was registered under rather than closed - whoever listens for the close is still told
        fireClosed();

        myAnchorWidget = null;
        myAnchorPoint = null;

        releaseChildPopups();

        disposeQt();

        if (!myDismissWatcher.isDisposed()) {
            myDismissWatcher.dispose();
        }
        if (!myTargetWatcher.isDisposed()) {
            myTargetWatcher.dispose();
        }
    }
}
