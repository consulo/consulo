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

import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import consulo.ui.event.details.InputDetails;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.event.details.ProgrammaticInputDetails;
import consulo.ui.ex.KeyStrokeBox;
import consulo.ui.ex.action.util.ShortcutUtil;
import io.qt.core.QEvent;
import io.qt.gui.QKeyEvent;
import io.qt.widgets.QLineEdit;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.Objects;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public class DesktopQtKeyStrokeBoxImpl extends QtComponentDelegate<QLineEdit> implements KeyStrokeBox {
    private class KeyStrokeLineEdit extends QLineEdit implements DesktopQtShortcutCaptureWidget {
        KeyStrokeLineEdit(QWidget parent) {
            super(parent);
            setReadOnly(true);
        }

        /**
         * Taken here rather than in {@code keyPressEvent}, which is not called for tab - the widget moves the focus on
         * its own before that.
         */
        @Override
        public boolean event(QEvent event) {
            QEvent.Type type = event.type();
            if ((type == QEvent.Type.KeyPress || type == QEvent.Type.ShortcutOverride) && event instanceof QKeyEvent keyEvent) {
                EnumSet<ModifiedInputDetails.Modifier> modifiers = DesktopQtInputDetails.modifiers(keyEvent.modifiers());
                KeyCode keyCode = DesktopQtInputDetails.keyCode(keyEvent, modifiers);
                if (!isLeftToWindow(keyCode, modifiers)) {
                    event.accept();
                    if (type == QEvent.Type.KeyPress && keyCode != null && !isModifierKey(keyCode)) {
                        changeValue(KeyStroke.of(keyCode, modifiers, false), true, DesktopQtInputDetails.keyboard(this, keyEvent));
                    }
                    return true;
                }
            }
            return super.event(event);
        }
    }

    private @Nullable KeyStroke myValue;
    private LocalizeValue myPlaceholder = LocalizeValue.empty();

    @Override
    protected QLineEdit createQt(QWidget parent) {
        return new KeyStrokeLineEdit(parent);
    }

    @Override
    protected void initialize(QLineEdit component) {
        super.initialize(component);
        component.setPlaceholderText(myPlaceholder.get());
        updateText(component);
    }

    private static boolean isLeftToWindow(@Nullable KeyCode keyCode, EnumSet<ModifiedInputDetails.Modifier> modifiers) {
        if (keyCode == KeyCode.TAB) {
            return modifiers.isEmpty() || modifiers.equals(EnumSet.of(ModifiedInputDetails.Modifier.SHIFT));
        }
        return modifiers.isEmpty() && (keyCode == KeyCode.ENTER || keyCode == KeyCode.ESCAPE);
    }

    private static boolean isModifierKey(KeyCode keyCode) {
        return keyCode == KeyCode.SHIFT || keyCode == KeyCode.CONTROL || keyCode == KeyCode.ALT || keyCode == KeyCode.META;
    }

    private void updateText(QLineEdit component) {
        component.setText(myValue == null ? "" : ShortcutUtil.getKeystrokeText(myValue));
    }

    private void changeValue(@Nullable KeyStroke value, boolean fireListeners, InputDetails inputDetails) {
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
    public @Nullable KeyStroke getValue() {
        return myValue;
    }

    @RequiredUIAccess
    @Override
    public void setValue(@Nullable KeyStroke value, boolean fireListeners) {
        changeValue(value, fireListeners, ProgrammaticInputDetails.INSTANCE);
    }

    @Override
    public void setPlaceholder(LocalizeValue text) {
        myPlaceholder = text;
        if (myComponent != null) {
            myComponent.setPlaceholderText(text.get());
        }
    }
}
