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
package consulo.ide.impl.idea.application.options.codeStyle;

import consulo.configurable.ConfigurationException;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.ui.setting.CodeStyleSchemesModelListener;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.PseudoComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A page of the code style: the choice of the scheme and below it a part of the settings of the scheme. The fields change a copy of the
 * settings, one for each scheme which was shown.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public abstract class SchemeCodeStylePanel implements PseudoComponent {
    /**
     * @param target the settings of the scheme
     * @param edited a copy the fields change, all the pages have the same one
     */
    protected record EditedScheme(CodeStyleSettings target, CodeStyleSettings edited) {
    }

    private final CodeStyleSchemesModelImpl myModel;
    private final CodeStyleSchemesPanel mySchemesPanel;
    private final DockLayout myLayout = DockLayout.create();

    private final Map<CodeStyleScheme, EditedScheme> myEditedSchemes = new HashMap<>();
    private @Nullable EditedScheme myShownScheme;

    @RequiredUIAccess
    protected SchemeCodeStylePanel(CodeStyleSchemesModelImpl model) {
        myModel = model;
        mySchemesPanel = new CodeStyleSchemesPanel(model);
    }

    /**
     * The last step of a constructor: the fields have to be there.
     */
    @RequiredUIAccess
    protected final void init(Component content) {
        myLayout.top(createTop(mySchemesPanel.getLayout())).center(content);

        myModel.addListener(new CodeStyleSchemesModelListener() {
            @Override
            @RequiredUIAccess
            public void currentSchemeChanged(@Nullable Object source) {
                mySchemesPanel.update();
                showSelectedScheme();
            }

            @Override
            @RequiredUIAccess
            public void schemeListChanged() {
                mySchemesPanel.update();
            }

            @Override
            @RequiredUIAccess
            public void currentSettingsChanged() {
                onSettingsChanged();
            }

            @Override
            @RequiredUIAccess
            public void usePerProjectSettingsOptionChanged() {
                mySchemesPanel.update();
            }

            @Override
            @RequiredUIAccess
            public void schemeChanged(CodeStyleScheme scheme) {
                forgetScheme(scheme);
                showSelectedScheme();
            }
        });

        showSelectedScheme();
    }

    @RequiredUIAccess
    protected Component createTop(Component schemes) {
        return schemes;
    }

    /**
     * Another page has changed the settings of the scheme, all pages have the same copy.
     */
    @RequiredUIAccess
    protected void onSettingsChanged() {
    }

    protected final @Nullable EditedScheme getShownScheme() {
        return myShownScheme;
    }

    /**
     * Shows the edited settings in the fields.
     */
    @RequiredUIAccess
    protected abstract void show(EditedScheme scheme);

    /**
     * Writes what the fields do not write by themselves, before the scheme is compared, applied or replaced by another one.
     */
    @RequiredUIAccess
    protected void saveShown(EditedScheme scheme) {
    }

    @RequiredUIAccess
    protected abstract boolean isModified(EditedScheme scheme);

    /**
     * Copies the part of the settings the page is for.
     */
    @RequiredUIAccess
    protected abstract void apply(EditedScheme scheme);

    @RequiredUIAccess
    protected void check(EditedScheme scheme) throws ConfigurationException {
    }

    /**
     * Does nothing if there is no such tab.
     */
    @RequiredUIAccess
    public void selectTab(LocalizeValue title) {
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    private void showSelectedScheme() {
        CodeStyleScheme scheme = myModel.getSelectedScheme();
        if (scheme == null) {
            return;
        }

        EditedScheme editedScheme = myEditedSchemes.computeIfAbsent(
            scheme,
            it -> new EditedScheme(it.getCodeStyleSettings(), myModel.getCloneSettings(it))
        );
        saveShown();
        myShownScheme = editedScheme;
        show(editedScheme);
    }

    /**
     * Writes what is shown into the copy.
     */
    @RequiredUIAccess
    public void saveShown() {
        if (myShownScheme != null) {
            saveShown(myShownScheme);
        }
    }

    protected final boolean isShown(EditedScheme scheme) {
        return scheme == myShownScheme;
    }

    @RequiredUIAccess
    public boolean isModified() {
        return !getModified().isEmpty();
    }

    @RequiredUIAccess
    private List<EditedScheme> getModified() {
        saveShown();
        List<EditedScheme> modified = new ArrayList<>();
        for (EditedScheme editedScheme : myEditedSchemes.values()) {
            if (isModified(editedScheme)) {
                modified.add(editedScheme);
            }
        }
        return modified;
    }

    /**
     * @throws ConfigurationException if a value can't be applied
     */
    @RequiredUIAccess
    public void check() throws ConfigurationException {
        for (EditedScheme editedScheme : getModified()) {
            check(editedScheme);
        }
    }

    @RequiredUIAccess
    public void apply() {
        for (EditedScheme editedScheme : getModified()) {
            apply(editedScheme);
        }
    }

    @RequiredUIAccess
    public void reset() {
        forgetSchemes();
        showSelectedScheme();
    }

    /**
     * What is shown is not written anywhere anymore.
     */
    public void forgetSchemes() {
        myEditedSchemes.clear();
        myShownScheme = null;
    }

    /**
     * The copy has other settings than the ones which are shown.
     */
    private void forgetScheme(CodeStyleScheme scheme) {
        EditedScheme editedScheme = myEditedSchemes.remove(scheme);
        if (editedScheme != null && editedScheme == myShownScheme) {
            myShownScheme = null;
        }
    }
}
