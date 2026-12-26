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
package consulo.desktop.awt.ui.impl;

import consulo.application.util.SystemInfo;
import consulo.desktop.awt.ui.impl.base.SwingComponentDelegate;
import consulo.desktop.awt.ui.impl.event.DesktopAWTInputDetails;
import consulo.desktop.awt.ui.impl.facade.FromSwingComponentWrapper;
import consulo.eawt.wrapper.GestureUtilitiesWrapper;
import consulo.eawt.wrapper.event.PressureEventWrapper;
import consulo.eawt.wrapper.event.PressureListenerWrapper;
import consulo.platform.Platform;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.ex.MouseShortcutBox;
import consulo.ui.ex.action.MouseShortcut;
import consulo.ui.ex.action.PressureShortcut;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.style.ComponentColors;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
public class DesktopMouseShortcutBoxImpl extends SwingComponentDelegate<DesktopMouseShortcutBoxImpl.MousePad> implements MouseShortcutBox {
    public class MousePad extends JLabel implements FromSwingComponentWrapper, DesktopShortcutCapture {
        private @Nullable MouseShortcut myPressedShortcut;

        MousePad() {
            super(TargetAWT.to(PlatformIconGroup.generalMouse()), SwingConstants.CENTER);
            setHorizontalTextPosition(SwingConstants.CENTER);
            setVerticalTextPosition(SwingConstants.BOTTOM);

            MouseAdapter listener = new MouseAdapter() {
                @Override
                public void mouseWheelMoved(MouseWheelEvent event) {
                    event.consume();
                    take(toMouseShortcut(event));
                }

                @Override
                public void mousePressed(MouseEvent event) {
                    event.consume();
                    myPressedShortcut = toMouseShortcut(event);
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    event.consume();
                    take(myPressedShortcut);
                    myPressedShortcut = null;
                }
            };
            addMouseListener(listener);
            addMouseWheelListener(listener);
        }

        @Override
        public void updateUI() {
            super.updateUI();
            setBorder(BorderFactory.createCompoundBorder(
                JBUI.Borders.customLine(TargetAWT.to(ComponentColors.BORDER)),
                JBUI.Borders.empty(16)
            ));
        }

        private @Nullable MouseShortcut toMouseShortcut(MouseEvent event) {
            int button = TargetAWT.toMouseShortcutButton(event);
            int clickCount = event instanceof MouseWheelEvent ? 1 : event.getClickCount();
            if (button <= 0 || clickCount < 1 || clickCount > myMaxClickCount) {
                return null;
            }
            return new MouseShortcut(button, TargetAWT.fromModifiers(event.getModifiersEx()), clickCount);
        }

        private void take(@Nullable MouseShortcut shortcut) {
            if (shortcut != null) {
                changeValue(shortcut, true);
            }
        }

        private void installPressureListener() {
            GestureUtilitiesWrapper.addGestureListenerTo(this, new PressureListenerWrapper() {
                @Override
                public void pressure(PressureEventWrapper e) {
                    if (e.getStage() == 2) {
                        take(new PressureShortcut(e.getStage()));
                        myPressedShortcut = null;
                    }
                }
            });
        }

        @Override
        public Component toUIComponent() {
            return DesktopMouseShortcutBoxImpl.this;
        }
    }

    private final int myMaxClickCount;

    private @Nullable MouseShortcut myValue;

    public DesktopMouseShortcutBoxImpl(boolean allowDoubleClick) {
        myMaxClickCount = allowDoubleClick ? 2 : 1;
    }

    @Override
    protected MousePad createComponent() {
        MousePad pad = new MousePad();
        updateText(pad);
        if (Platform.current().os().isMac() && SystemInfo.isJetBrainsJvm) {
            pad.installPressureListener();
        }
        return pad;
    }

    private void updateText(MousePad pad) {
        pad.setText(MouseShortcutBox.getPresentableText(myValue).get());
        pad.setForeground(myValue == null ? UIUtil.getContextHelpForeground() : UIUtil.getLabelForeground());
    }

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private void changeValue(@Nullable MouseShortcut value, boolean fireListeners) {
        boolean changed = !Objects.equals(myValue, value);
        myValue = value;
        updateText(toAWTComponent());

        if (changed && fireListeners) {
            getListenerDispatcher(ValueComponentEvent.class)
                .onEvent(new ValueComponentEvent(this, value, DesktopAWTInputDetails.currentEvent(toAWTComponent())));
        }
    }

    @Override
    public @Nullable MouseShortcut getValue() {
        return myValue;
    }

    @RequiredUIAccess
    @Override
    public void setValue(@Nullable MouseShortcut value, boolean fireListeners) {
        changeValue(value, fireListeners);
    }
}
