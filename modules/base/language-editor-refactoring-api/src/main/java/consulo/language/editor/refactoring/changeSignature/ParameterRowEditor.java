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
package consulo.language.editor.refactoring.changeSignature;

import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * Editor of one parameter in the Change Signature dialog. It is shown under the row of the selected parameter and
 * stays there while the parameter is selected. Fields over a code fragment of the item edit the fragment document
 * directly; {@link #commit()} copies everything else into the item.
 *
 * @author VISTALL
 * @since 2026-12-22
 */
public interface ParameterRowEditor {
    Component getComponent();

    @Nullable
    HasFocus getPreferredFocusedComponent();

    /**
     * Copies the values of the fields into the edited item. Called whenever a field changes, before the signature
     * preview is updated, and once more when the editor is closed.
     */
    @RequiredUIAccess
    void commit();

    /**
     * @param listener to be called each time a field of the editor changes
     */
    void addChangeListener(Runnable listener);
}
