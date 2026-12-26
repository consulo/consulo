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

import consulo.desktop.qt.ui.impl.base.DesktopQtImageWidget;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.event.details.InputDetails;
import consulo.ui.event.details.ProgrammaticInputDetails;
import consulo.ui.ex.MouseShortcutBox;
import consulo.ui.ex.action.MouseShortcut;
import consulo.ui.style.ComponentColors;
import io.qt.core.QPoint;
import io.qt.core.Qt;
import io.qt.gui.QColor;
import io.qt.gui.QMouseEvent;
import io.qt.gui.QPaintEvent;
import io.qt.gui.QPainter;
import io.qt.gui.QPalette;
import io.qt.gui.QPen;
import io.qt.gui.QWheelEvent;
import io.qt.widgets.QLabel;
import io.qt.widgets.QVBoxLayout;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public class DesktopQtMouseShortcutBoxImpl extends QtComponentDelegate<DesktopQtMouseShortcutBoxImpl.MousePad> implements MouseShortcutBox {
    private static final int PADDING = 16;
    private static final int SPACING = 8;

    class MousePad extends QWidget {
        private final QLabel myTextLabel;

        private @Nullable MouseShortcut myPressedShortcut;

        MousePad(QWidget parent) {
            super(parent);

            DesktopQtImageWidget imageWidget = new DesktopQtImageWidget(this);
            imageWidget.setImage(PlatformIconGroup.generalMouse());
            myTextLabel = new QLabel(this);

            QVBoxLayout layout = new QVBoxLayout(this);
            layout.setContentsMargins(PADDING, PADDING, PADDING, PADDING);
            layout.setSpacing(SPACING);
            layout.addWidget(imageWidget, 0, Qt.AlignmentFlag.AlignHCenter);
            layout.addWidget(myTextLabel, 0, Qt.AlignmentFlag.AlignHCenter);
        }

        @Override
        protected void paintEvent(QPaintEvent event) {
            QPainter painter = new QPainter(this);
            try {
                QColor fallback = palette().color(QPalette.ColorRole.Mid);
                painter.setPen(new QPen(DesktopQtStyleApplier.themeColor(ComponentColors.BORDER, fallback), 1));
                painter.drawRect(rect().adjusted(0, 0, -1, -1));
            }
            finally {
                painter.end();
            }
        }

        @Override
        protected void mousePressEvent(QMouseEvent event) {
            event.accept();
            press(event, 1);
        }

        @Override
        protected void mouseDoubleClickEvent(QMouseEvent event) {
            event.accept();
            press(event, 2);
        }

        private void press(QMouseEvent event, int clickCount) {
            int button = toShortcutButton(event.button());
            myPressedShortcut = button == 0 || clickCount == 2 && !myAllowDoubleClick
                ? null
                : new MouseShortcut(button, DesktopQtInputDetails.modifiers(event.modifiers()), clickCount);
        }

        @Override
        protected void mouseReleaseEvent(QMouseEvent event) {
            event.accept();
            MouseShortcut shortcut = myPressedShortcut;
            myPressedShortcut = null;
            if (shortcut != null) {
                changeValue(shortcut, true, DesktopQtInputDetails.mouse(this, event));
            }
        }

        @Override
        protected void wheelEvent(QWheelEvent event) {
            event.accept();
            // with alt held down the wheel turns the other axis
            QPoint delta = event.angleDelta();
            int turn = delta.y() != 0 ? delta.y() : delta.x();
            if (turn != 0) {
                int button = turn > 0 ? MouseShortcut.BUTTON_WHEEL_UP : MouseShortcut.BUTTON_WHEEL_DOWN;
                MouseShortcut shortcut = new MouseShortcut(button, DesktopQtInputDetails.modifiers(event.modifiers()), 1);
                changeValue(shortcut, true, DesktopQtInputDetails.mouseAtCursor(this));
            }
        }
    }

    private final boolean myAllowDoubleClick;

    private @Nullable MouseShortcut myValue;

    public DesktopQtMouseShortcutBoxImpl(boolean allowDoubleClick) {
        myAllowDoubleClick = allowDoubleClick;
    }

    @Override
    protected MousePad createQt(QWidget parent) {
        return new MousePad(parent);
    }

    @Override
    protected void initialize(MousePad component) {
        super.initialize(component);
        updateText(component);
    }

    private static int toShortcutButton(Qt.MouseButton button) {
        return switch (button) {
            case LeftButton -> MouseShortcut.BUTTON_LEFT;
            case MiddleButton -> MouseShortcut.BUTTON_MIDDLE;
            case RightButton -> MouseShortcut.BUTTON_RIGHT;
            case BackButton -> 4;
            case ForwardButton -> 5;
            default -> 0;
        };
    }

    private void updateText(MousePad component) {
        component.myTextLabel.setText(MouseShortcutBox.getPresentableText(myValue).get());
    }

    private void changeValue(@Nullable MouseShortcut value, boolean fireListeners, InputDetails inputDetails) {
        boolean changed = !Objects.equals(myValue, value);
        myValue = value;
        if (myComponent != null) {
            updateText(myComponent);
        }
        if (changed && fireListeners) {
            getListenerDispatcher(ValueComponentEvent.class).onEvent(new ValueComponentEvent(this, value, inputDetails));
        }
    }

    @Override
    public @Nullable MouseShortcut getValue() {
        return myValue;
    }

    @RequiredUIAccess
    @Override
    public void setValue(@Nullable MouseShortcut value, boolean fireListeners) {
        changeValue(value, fireListeners, ProgrammaticInputDetails.INSTANCE);
    }
}
