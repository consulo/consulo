// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.ide.impl.idea.refactoring.suggested;

import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.ui.Button;
import consulo.ui.ButtonStyle;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LayoutStyle;
import consulo.ui.layout.VerticalLayout;

class RenamePopup implements PseudoComponent {
    private final Button myButton;

    private final VerticalLayout myComponent;

    private Runnable myOnRefactor = () -> {
    };

    @RequiredUIAccess
    RenamePopup(String oldName, String newName) {
        myButton = Button.create(RefactoringLocalize.suggestedRefactoringRenameButtonText());
        myButton.addStyle(ButtonStyle.PRIMARY);

        DockLayout buttonPanel = DockLayout.create(Space.NONE);
        buttonPanel.addStyle(LayoutStyle.TRANSPARENT_BACKGROUND);
        buttonPanel.right(myButton);

        Label label = Label.create(RefactoringLocalize.suggestedRefactoringRenamePopupText(oldName, newName));
        label.paddingBuilder().rightSet(Space.XX_LARGE).apply();

        myComponent = VerticalLayout.create(Space.X_LARGE);
        myComponent.addStyle(LayoutStyle.TRANSPARENT_BACKGROUND);
        myComponent.add(label);
        myComponent.add(buttonPanel);

        myComponent.paddingBuilder().verticalSet(Space.SMALL).horizontalSet(Space.X_SMALL).apply();

        myButton.addClickListener(event -> onRefactor());
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myComponent;
    }

    void setOnRefactor(Runnable onRefactor) {
        myOnRefactor = onRefactor;
    }

    @RequiredUIAccess
    void onRefactor() {
        myOnRefactor.run();
    }
}
