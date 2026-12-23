// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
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
package consulo.language.editor.refactoring.introduce.inplace;

import consulo.application.ui.UISettings;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.ComboBox;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.model.FlatDataModel;
import consulo.util.lang.ref.SimpleReference;

public final class KeyboardComboSwitcher {

    public static <T> void setupActions(ComboBox<T> comboBox, Project project) {
        SimpleReference<Boolean> moveFocusBack = SimpleReference.create(true);
        SimpleReference<Boolean> focusGained = SimpleReference.create(false);
        comboBox.addFocusListener(event -> {
            if (!moveFocusBack.get()) {
                moveFocusBack.set(true);
                return;
            }

            focusGained.set(true);
            whenMousePressReported(() -> {
                if (!focusGained.get()) {
                    return;
                }
                focusGained.set(false);
                selectNext(comboBox, project);
            });
        });
        comboBox.addMousePressedListener(event -> {
            focusGained.set(false);
            moveFocusBack.set(false);
        });
        comboBox.addKeyPressedListener(event -> moveFocusBack.set(true));
        comboBox.addValueListener(event -> {
            focusGained.set(false);
            moveFocusBack.set(true);
            if (!project.isDisposed()) {
                ToolWindowManager.getInstance(project).activateEditorComponent();
            }
        });
    }

    /**
     * Runs the code once a mouse press that brought the focus is known: a frontend may report that press only after the focus
     * event, one turn of the UI queue later, so the code waits two turns and a press reported meanwhile cancels it. The press
     * stands for the pointer entering the component, which is not reported.
     */
    @RequiredUIAccess
    private static void whenMousePressReported(@RequiredUIAccess Runnable runnable) {
        UIAccess uiAccess = UIAccess.current();
        uiAccess.give(() -> uiAccess.give(runnable));
    }

    @RequiredUIAccess
    private static <T> void selectNext(ComboBox<T> comboBox, Project project) {
        if (project.isDisposed()) {
            return;
        }

        FlatDataModel<T> model = comboBox.getDataModel();
        int size = model.getSize();
        T value = comboBox.getValue();
        int next = (value == null ? -1 : model.indexOf(value)) + 1;
        if (size > 0) {
            if (next < 0 || next >= size) {
                if (!UISettings.getInstance().getCycleScrolling()) {
                    return;
                }
                next = (next + size) % size;
            }
            comboBox.setValueByIndex(next);
        }
        ToolWindowManager.getInstance(project).activateEditorComponent();
    }
}
