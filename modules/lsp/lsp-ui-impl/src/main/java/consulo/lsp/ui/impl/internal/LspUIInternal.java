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
package consulo.lsp.ui.impl.internal;

import consulo.headless.ui.impl.HeadlessUIInternalBase;
import consulo.ui.Alert;
import consulo.ui.ColorPickerBuilder;
import consulo.ui.ComboBox;
import consulo.ui.HeavyPopup;
import consulo.ui.InputBoxBuilder;
import consulo.ui.IntBox;
import consulo.ui.LightPopup;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.PasswordBox;
import consulo.ui.PopupOptions;
import consulo.ui.TextBox;
import consulo.ui.UIAccess;
import consulo.ui.Window;
import consulo.ui.WindowOptions;
import consulo.ui.image.IconLibraryManager;
import consulo.ui.style.StyleManager;

import java.util.Collection;
import java.util.List;

/**
 * The UI of the language server frontend: components are models only, and whatever asks the user something goes
 * through the connected client.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspUIInternal extends HeadlessUIInternalBase {
    private final LspIconLibraryManager myIconLibraryManager = new LspIconLibraryManager();

    @Override
    public IconLibraryManager _IconLibraryManager_get() {
        return myIconLibraryManager;
    }

    @Override
    public StyleManager _StyleManager_get() {
        return LspStyleManager.INSTANCE;
    }

    @Override
    public UIAccess _UIAccess_get() {
        return LspUIAccess.INSTANCE;
    }

    @Override
    public boolean _UIAccess_isUIThread() {
        return LspUIAccess.INSTANCE.isUIThread();
    }

    @Override
    public List<UIAccess> _UIAccess_all() {
        return List.of(LspUIAccess.INSTANCE);
    }

    @Override
    public Window _Window_create(String title, WindowOptions options) {
        return new LspWindow(title);
    }

    @Override
    public ColorPickerBuilder _ColorPicker_create() {
        return new LspColorPickerBuilder();
    }

    @Override
    public <T> Alert<T> _Alerts_create() {
        return new LspAlert<>();
    }

    @Override
    public <T> MessageBoxBuilder<T> _MessageBox_create() {
        return new LspMessageBoxBuilder<>();
    }

    @Override
    public InputBoxBuilder<String, TextBox> _InputBox_text() {
        return new LspInputBoxBuilder<>();
    }

    @Override
    public InputBoxBuilder<Integer, IntBox> _InputBox_integer() {
        return new LspInputBoxBuilder<>();
    }

    @Override
    public <V> InputBoxBuilder<V, ComboBox<V>> _InputBox_items(Collection<? extends V> items) {
        return new LspItemsInputBoxBuilder<>(items);
    }

    @Override
    public InputBoxBuilder<String, PasswordBox> _InputBox_password() {
        return new LspInputBoxBuilder<>();
    }

    @Override
    public LightPopup _LightPopup_create(PopupOptions options) {
        return new LspLightPopup(options);
    }

    @Override
    public HeavyPopup _HeavyPopup_create(PopupOptions options) {
        return new LspHeavyPopup(options);
    }
}
