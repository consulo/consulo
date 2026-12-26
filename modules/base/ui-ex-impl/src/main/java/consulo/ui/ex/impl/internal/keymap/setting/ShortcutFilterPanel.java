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

import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.MouseShortcutBox;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Asks for the shortcut to find actions by, a keyboard or a mouse one.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class ShortcutFilterPanel {
    private final KeyboardShortcutFields myKeyboardFields;
    private final MouseShortcutBox myMouseBox;
    private final VerticalLayout myLayout = VerticalLayout.create(Space.LARGE);

    @RequiredUIAccess
    ShortcutFilterPanel(Consumer<@Nullable Shortcut> listener) {
        myMouseBox = MouseShortcutBox.create(true);
        myKeyboardFields = new KeyboardShortcutFields(shortcut -> {
            myMouseBox.setValue(null, false);
            listener.accept(shortcut);
        });
        myMouseBox.addValueListener(event -> {
            myKeyboardFields.setShortcut(null);
            listener.accept(event.getValue());
        });

        myLayout.add(myKeyboardFields.getComponent());
        myLayout.add(myMouseBox);
        myLayout.paddingBuilder().allSet(Space.LARGE).apply();
    }

    Component getComponent() {
        return myLayout;
    }

    Component getPreferredFocusedComponent() {
        return myKeyboardFields.getPreferredFocusedComponent();
    }
}
