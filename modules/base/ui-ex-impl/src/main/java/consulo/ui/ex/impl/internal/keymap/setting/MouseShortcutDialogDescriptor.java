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
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.MouseShortcutBox;
import consulo.ui.ex.action.MouseShortcut;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.impl.internal.keymap.KeymapGroupImpl;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
final class MouseShortcutDialogDescriptor extends ShortcutDialogDescriptor {
    private final MouseShortcutBox myBox;

    @RequiredUIAccess
    MouseShortcutDialogDescriptor(
        Keymap keymap,
        String actionId,
        KeymapGroupImpl mainGroup,
        @Nullable MouseShortcut initialShortcut,
        boolean allowDoubleClick
    ) {
        super(KeyMapLocalize.mouseShortcutDialogTitle(), keymap, actionId, mainGroup);
        myBox = MouseShortcutBox.create(allowDoubleClick);
        myBox.setValue(initialShortcut, false);
        myBox.addValueListener(event -> shortcutChanged());
    }

    @Override
    @Nullable
    Shortcut getShortcut() {
        return myBox.getValue();
    }

    @RequiredUIAccess
    @Override
    Component createShortcutComponent() {
        return myBox;
    }

    @Override
    public String getHelpId() {
        return "preferences.mouse.shortcut";
    }
}
