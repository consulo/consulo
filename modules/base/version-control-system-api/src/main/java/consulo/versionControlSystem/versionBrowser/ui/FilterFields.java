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
package consulo.versionControlSystem.versionBrowser.ui;

import consulo.ui.CheckBox;
import consulo.ui.HasFocus;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.ArrayList;
import java.util.List;

/**
 * The criteria of a filter: each is a check box with the field it switches on.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class FilterFields {
    private record Field(CheckBox checkBox, ValueComponent<?> component) {
    }

    private final List<Field> myFields = new ArrayList<>();
    private final List<Runnable> myChangeListeners = new ArrayList<>();

    @RequiredUIAccess
    <V> void add(CheckBox checkBox, ValueComponent<V> component) {
        myFields.add(new Field(checkBox, component));

        component.setEnabled(checkBox.getValueOrError());
        checkBox.addValueListener(event -> {
            boolean selected = Boolean.TRUE.equals(event.getValue());
            component.setEnabled(selected);
            if (selected && component instanceof HasFocus focusTarget) {
                focusTarget.focus();
            }
            fireChanged();
        });
        component.addValueListener(event -> fireChanged());
    }

    @RequiredUIAccess
    void updateEnabled() {
        for (Field field : myFields) {
            field.component().setEnabled(field.checkBox().getValueOrError());
        }
    }

    void addChangeListener(@RequiredUIAccess Runnable listener) {
        myChangeListeners.add(listener);
    }

    @RequiredUIAccess
    private void fireChanged() {
        for (Runnable listener : myChangeListeners) {
            listener.run();
        }
    }
}
