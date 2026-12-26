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

import consulo.ui.HasFocus;
import consulo.ui.HasPlaceholder;
import consulo.ui.ValueComponent;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.ex.internal.UIInternalEx;

/**
 * A field which takes the key pressed in it as its value instead of typing it. While it holds the focus no shortcut of
 * the keymap runs, so a stroke which already belongs to an action can be entered.
 * <p>
 * Enter, escape, tab and shift tab with nothing else held down are left to the window around the field, otherwise there
 * would be no way out of it with the keyboard. Such a stroke is given with {@link #setValue}.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public interface KeyStrokeBox extends ValueComponent<KeyStroke>, HasFocus, HasPlaceholder {
    static KeyStrokeBox create() {
        return UIInternalEx.get()._Components_keyStrokeBox();
    }
}
