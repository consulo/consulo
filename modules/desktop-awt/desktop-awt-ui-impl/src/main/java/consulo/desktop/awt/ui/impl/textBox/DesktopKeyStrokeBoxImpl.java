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
package consulo.desktop.awt.ui.impl.textBox;

import consulo.application.util.registry.Registry;
import consulo.desktop.awt.ui.impl.DesktopShortcutCapture;
import consulo.desktop.awt.ui.impl.base.SwingComponentDelegate;
import consulo.desktop.awt.ui.impl.event.DesktopAWTInputDetails;
import consulo.desktop.awt.ui.impl.facade.FromSwingComponentWrapper;
import consulo.localize.LocalizeValue;
import consulo.platform.Platform;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.ex.KeyStrokeBox;
import consulo.ui.ex.action.util.ShortcutUtil;
import consulo.ui.ex.awt.JBTextField;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.impl.internal.keymap.KeyStrokeAdapter;
import org.jspecify.annotations.Nullable;

import java.awt.AWTEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
public class DesktopKeyStrokeBoxImpl extends SwingComponentDelegate<DesktopKeyStrokeBoxImpl.KeyStrokeField> implements KeyStrokeBox {
    public class KeyStrokeField extends JBTextField implements FromSwingComponentWrapper, DesktopShortcutCapture {
        private int myLastPressedKeyCode = KeyEvent.VK_UNDEFINED;

        KeyStrokeField() {
            enableEvents(AWTEvent.KEY_EVENT_MASK);
            setFocusTraversalKeysEnabled(false);
        }

        @Override
        protected void processKeyEvent(KeyEvent e) {
            int keyCode = e.getKeyCode();
            int modifiers = e.getModifiersEx();

            if (modifiers == 0 && (keyCode == KeyEvent.VK_ESCAPE || keyCode == KeyEvent.VK_ENTER)) {
                super.processKeyEvent(e);
                return;
            }

            if (keyCode == KeyEvent.VK_TAB && (modifiers & ~InputEvent.SHIFT_DOWN_MASK) == 0) {
                if (e.getID() == KeyEvent.KEY_PRESSED) {
                    if (modifiers == 0) {
                        transferFocus();
                    }
                    else {
                        transferFocusBackward();
                    }
                }
                e.consume();
                return;
            }

            if (e.getID() != KeyEvent.KEY_TYPED && !isModifierKey(keyCode) && !isUnknownKey(e)) {
                boolean pressed = e.getID() == KeyEvent.KEY_PRESSED;
                // a window manager may keep the press of alt and an arrow to itself, and only the release arrives
                boolean pressSkipped = !pressed
                    && Platform.current().os().isLinux()
                    && (e.isAltDown() || e.isAltGraphDown())
                    && myLastPressedKeyCode != keyCode;

                if (pressed || pressSkipped) {
                    KeyStroke keyStroke = toPressed(TargetAWT.from(KeyStrokeAdapter.getDefaultKeyStroke(e)));
                    if (keyStroke != null) {
                        changeValue(keyStroke, true);
                    }
                }

                if (pressed) {
                    myLastPressedKeyCode = keyCode;
                }
            }

            e.consume();
        }

        @Override
        public void enableInputMethods(boolean enable) {
            super.enableInputMethods(enable && Registry.is("ide.settings.keymap.input.method.enabled"));
        }

        @Override
        public Component toUIComponent() {
            return DesktopKeyStrokeBoxImpl.this;
        }
    }

    private @Nullable KeyStroke myValue;

    @Override
    protected KeyStrokeField createComponent() {
        KeyStrokeField field = new KeyStrokeField();
        TextFieldPlaceholderFunction.install(field);
        return field;
    }

    private static boolean isModifierKey(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.VK_SHIFT, KeyEvent.VK_ALT, KeyEvent.VK_CONTROL, KeyEvent.VK_ALT_GRAPH, KeyEvent.VK_META -> true;
            default -> false;
        };
    }

    private static boolean isUnknownKey(KeyEvent e) {
        return e.getKeyCode() == KeyEvent.VK_UNDEFINED && e.getExtendedKeyCode() == KeyEvent.VK_UNDEFINED;
    }

    private static @Nullable KeyStroke toPressed(@Nullable KeyStroke keyStroke) {
        return keyStroke == null || !keyStroke.isOnKeyRelease()
            ? keyStroke
            : KeyStroke.of(keyStroke.getKeyCode(), keyStroke.getModifiers(), false);
    }

    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private void changeValue(@Nullable KeyStroke value, boolean fireListeners) {
        boolean changed = !Objects.equals(myValue, value);
        myValue = value;
        toAWTComponent().setText(value == null ? "" : ShortcutUtil.getKeystrokeText(value));

        if (changed && fireListeners) {
            getListenerDispatcher(ValueComponentEvent.class)
                .onEvent(new ValueComponentEvent(this, value, DesktopAWTInputDetails.currentEvent(toAWTComponent())));
        }
    }

    @Override
    public @Nullable KeyStroke getValue() {
        return myValue;
    }

    @RequiredUIAccess
    @Override
    public void setValue(@Nullable KeyStroke value, boolean fireListeners) {
        changeValue(value, fireListeners);
    }

    @Override
    public void setPlaceholder(LocalizeValue text) {
        toAWTComponent().putClientProperty("JTextField.placeholderText", text.getNullIfEmpty());
    }
}
