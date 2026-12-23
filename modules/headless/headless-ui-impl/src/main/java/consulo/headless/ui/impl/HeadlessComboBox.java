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
package consulo.headless.ui.impl;

import org.jspecify.annotations.Nullable;
import consulo.ui.Component;
import consulo.ui.ComboBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.model.FlatDataModel;

/**
 * Dummy-but-creatable headless {@link ComboBox}.
 *
 * @author VISTALL
 */
public class HeadlessComboBox<E> extends HeadlessComboBoxBase<E, E> implements ComboBox<E> {
    private @Nullable Component mySuffixComponent;

    public HeadlessComboBox(FlatDataModel<E> model) {
        super(model);
    }

    @Override
    @RequiredUIAccess
    public void setValueByIndex(int index) {
        FlatDataModel<E> model = getDataModel();
        if (index >= 0 && index < model.getSize()) {
            setValue(model.get(index));
        }
    }

    @Override
    public void setSuffixComponent(@Nullable Component suffixComponent) {
        mySuffixComponent = suffixComponent;
    }

    @Override
    public @Nullable Component getSuffixComponent() {
        return mySuffixComponent;
    }

    @Override
    public boolean hasFocus() {
        return false;
    }

    @Override
    public void focus() {
    }

    @Override
    public void setFocusable(boolean focusable) {
    }

    @Override
    public boolean isFocusable() {
        return false;
    }
}
