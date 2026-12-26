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
package consulo.ui.ex;

import consulo.localize.LocalizeValue;
import consulo.ui.ValueComponent;
import consulo.ui.ex.action.MouseShortcut;
import consulo.ui.ex.internal.UIInternalEx;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.ex.keymap.util.KeymapUtil;
import org.jspecify.annotations.Nullable;

/**
 * An area which takes the click made in it, or the turn of the wheel over it, as its value. No mouse shortcut of the
 * keymap runs for it, so a click which already belongs to an action can be entered.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public interface MouseShortcutBox extends ValueComponent<MouseShortcut> {
    /**
     * @param allowDoubleClick whether a double click is taken, otherwise its second click is ignored
     */
    static MouseShortcutBox create(boolean allowDoubleClick) {
        return UIInternalEx.get()._Components_mouseShortcutBox(allowDoubleClick);
    }

    static LocalizeValue getPresentableText(@Nullable MouseShortcut shortcut) {
        return shortcut == null ? KeyMapLocalize.mouseShortcutLabel() : KeymapUtil.getMouseShortcutText(shortcut);
    }
}
