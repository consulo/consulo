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
package consulo.it.internal;

import consulo.headless.ui.impl.HeadlessUIInternalBase;
import consulo.it.internal.ui.HeadlessAlert;
import consulo.it.internal.ui.HeadlessColorPickerBuilder;
import consulo.it.internal.ui.HeadlessInputBoxBuilder;
import consulo.it.internal.ui.HeadlessMessageBoxBuilder;
import consulo.it.internal.ui.HeadlessWindow;
import consulo.ui.Alert;
import consulo.ui.ColorPickerBuilder;
import consulo.ui.ComboBox;
import consulo.ui.InputBoxBuilder;
import consulo.ui.IntBox;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.PasswordBox;
import consulo.ui.TextBox;
import consulo.ui.UIAccess;
import consulo.ui.Window;
import consulo.ui.WindowOptions;

import java.util.Collection;
import java.util.List;

/**
 * The {@link consulo.ui.internal.UIInternal} of integration tests: the shared headless components, the single
 * headless UI thread, and windows and boxes that are answered by {@link consulo.it.HeadlessAnswers}.
 *
 * @author VISTALL
 */
public class HeadlessUIInternal extends HeadlessUIInternalBase {
    @Override
    public UIAccess _UIAccess_get() {
        return HeadlessUIAccess.INSTANCE;
    }

    @Override
    public boolean _UIAccess_isUIThread() {
        return HeadlessUIAccess.INSTANCE.isUIThread();
    }

    @Override
    public List<UIAccess> _UIAccess_all() {
        // one ui, as a frontend with a single window: the questions it shows are answered by HeadlessAnswers
        return List.of(HeadlessUIAccess.INSTANCE);
    }

    @Override
    public Window _Window_create(String title, WindowOptions options) {
        return new HeadlessWindow(title);
    }

    @Override
    public ColorPickerBuilder _ColorPicker_create() {
        return new HeadlessColorPickerBuilder();
    }

    @Override
    public <T> Alert<T> _Alerts_create() {
        return new HeadlessAlert<>();
    }

    @Override
    public <T> MessageBoxBuilder<T> _MessageBox_create() {
        return new HeadlessMessageBoxBuilder<>();
    }

    @Override
    public InputBoxBuilder<String, TextBox> _InputBox_text() {
        return new HeadlessInputBoxBuilder<>();
    }

    @Override
    public InputBoxBuilder<Integer, IntBox> _InputBox_integer() {
        return new HeadlessInputBoxBuilder<>();
    }

    @Override
    public <V> InputBoxBuilder<V, ComboBox<V>> _InputBox_items(Collection<? extends V> items) {
        return new HeadlessInputBoxBuilder<>();
    }

    @Override
    public InputBoxBuilder<String, PasswordBox> _InputBox_password() {
        return new HeadlessInputBoxBuilder<>();
    }
}
