// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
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
package consulo.language.editor.refactoring.rename.inplace;

import consulo.codeEditor.ContentInlayRenderer;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * An inlay button which can be selected - the options gear after a name being typed is while its options are shown. It is
 * given by its content alone, so every frontend draws and clicks it.
 */
public interface SelectableInlayPresentation extends ContentInlayRenderer {
    boolean isSelected();

    @RequiredUIAccess
    void setSelected(boolean selected);

    void addSelectionListener(SelectionListener listener);

    @FunctionalInterface
    interface SelectionListener {
        @RequiredUIAccess
        void selectionChanged(boolean isSelected);
    }
}
