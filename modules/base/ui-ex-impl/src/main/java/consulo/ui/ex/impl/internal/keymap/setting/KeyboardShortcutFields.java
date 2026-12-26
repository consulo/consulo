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
package consulo.ui.ex.impl.internal.keymap.setting;

import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.ex.KeyStrokeBox;
import consulo.ui.ex.action.KeyboardShortcut;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The first stroke of a keyboard shortcut, and the second one behind a check box.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class KeyboardShortcutFields {
    private final KeyStrokeField myFirstStroke;
    private final KeyStrokeField mySecondStroke;
    private final CheckBox mySecondStrokeEnabled;
    private final VerticalLayout myLayout = VerticalLayout.create(Space.MEDIUM);
    private final Consumer<@Nullable KeyboardShortcut> myListener;

    private boolean mySettingValue;

    @RequiredUIAccess
    KeyboardShortcutFields(Consumer<@Nullable KeyboardShortcut> listener) {
        myListener = listener;
        myFirstStroke = new KeyStrokeField();
        mySecondStroke = new KeyStrokeField();
        mySecondStrokeEnabled = CheckBox.create(KeyMapLocalize.filterSecondStrokeInput());
        mySecondStroke.setEnabled(false);

        myFirstStroke.getBox().addValueListener(event -> strokeChanged());
        mySecondStroke.getBox().addValueListener(event -> strokeChanged());
        mySecondStrokeEnabled.addValueListener(event -> {
            boolean enabled = mySecondStrokeEnabled.getValue();
            mySecondStroke.setEnabled(enabled);
            if (!mySettingValue) {
                (enabled && myFirstStroke.getBox().getValue() != null ? mySecondStroke : myFirstStroke).getBox().focus();
                strokeChanged();
            }
        });

        DockLayout secondRow = DockLayout.create();
        secondRow.left(mySecondStrokeEnabled);
        secondRow.center(mySecondStroke.getComponent());

        myLayout.add(myFirstStroke.getComponent());
        myLayout.add(secondRow);
    }

    @RequiredUIAccess
    private void strokeChanged() {
        if (mySettingValue) {
            return;
        }

        if (mySecondStrokeEnabled.getValue() && myFirstStroke.getBox().getValue() != null && mySecondStroke.getBox().getValue() == null) {
            mySecondStroke.getBox().focus();
        }
        myListener.accept(getShortcut());
    }

    @Nullable
    KeyboardShortcut getShortcut() {
        KeyStroke first = myFirstStroke.getBox().getValue();
        if (first == null) {
            return null;
        }
        return new KeyboardShortcut(first, mySecondStrokeEnabled.getValue() ? mySecondStroke.getBox().getValue() : null);
    }

    /**
     * Shows the shortcut without telling the listener.
     */
    @RequiredUIAccess
    void setShortcut(@Nullable KeyboardShortcut shortcut) {
        mySettingValue = true;
        try {
            KeyStroke second = shortcut == null ? null : shortcut.getSecondKeyStroke();
            myFirstStroke.getBox().setValue(shortcut == null ? null : shortcut.getFirstKeyStroke());
            mySecondStroke.getBox().setValue(second);
            mySecondStrokeEnabled.setValue(second != null);
            mySecondStroke.setEnabled(second != null);
        }
        finally {
            mySettingValue = false;
        }
    }

    Component getComponent() {
        return myLayout;
    }

    KeyStrokeBox getPreferredFocusedComponent() {
        return myFirstStroke.getBox();
    }
}
