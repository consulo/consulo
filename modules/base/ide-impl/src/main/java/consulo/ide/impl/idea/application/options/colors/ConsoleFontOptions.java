/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options.colors;

import consulo.application.localize.ApplicationLocalize;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.internal.ModifiableFontPreferences;
import consulo.ui.Button;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;

/**
 * @author anna
 */
public class ConsoleFontOptions extends FontOptions {
    private final Button myCopyButton;

    @RequiredUIAccess
    public ConsoleFontOptions(ColorAndFontOptions options) {
        super(options);

        myCopyButton = Button.create(ApplicationLocalize.actionApplyEditorFontSettings(), event -> copyEditorFont());
        HorizontalLayout buttonLayout = HorizontalLayout.create();
        buttonLayout.add(myCopyButton);
        addComponent(buttonLayout);
    }

    @RequiredUIAccess
    private void copyEditorFont() {
        EditorColorsScheme scheme = getCurrentScheme();
        scheme.setConsoleFontName(scheme.getEditorFontName());
        scheme.setConsoleFontPreferences(scheme.getFontPreferences());
        scheme.setConsoleFontSize(scheme.getEditorFontSize());
        scheme.setConsoleLineSpacing(scheme.getLineSpacing());
        updateOptionsList();
        fireFontChanged();
    }

    @Override
    @RequiredUIAccess
    public void updateOptionsList() {
        super.updateOptionsList();
        myCopyButton.setEnabled(!ColorAndFontOptions.isReadOnly(getCurrentScheme()));
    }

    @Override
    protected ModifiableFontPreferences getFontPreferences() {
        return (ModifiableFontPreferences) getCurrentScheme().getConsoleFontPreferences();
    }

    @Override
    protected float getLineSpacing() {
        return getCurrentScheme().getConsoleLineSpacing();
    }

    @Override
    protected void setCurrentLineSpacing(float lineSpacing) {
        getCurrentScheme().setConsoleLineSpacing(lineSpacing);
    }
}
