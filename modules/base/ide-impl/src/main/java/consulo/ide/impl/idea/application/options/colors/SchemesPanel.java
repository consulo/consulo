/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
import consulo.configurable.internal.ConfigurableSearchWalker;
import consulo.ide.impl.idea.application.options.SaveSchemeBox;
import consulo.proxy.EventDispatcher;
import consulo.ui.Button;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;

import java.util.ArrayList;
import java.util.List;

public class SchemesPanel {
    private final ColorAndFontOptions myOptions;

    private final EventDispatcher<ColorAndFontSettingsListener> myDispatcher = EventDispatcher.create(ColorAndFontSettingsListener.class);

    private final DockLayout myLayout;
    private final MutableFlatDataModel<String> myModel;
    private final ComboBox<String> mySchemeComboBox;
    private final Button myDeleteButton;

    private boolean myListLoaded;
    private boolean myReadOnlyMessageShown;

    @RequiredUIAccess
    public SchemesPanel(ColorAndFontOptions options) {
        myOptions = options;

        myModel = FlatDataModel.of(new ArrayList<>());
        mySchemeComboBox = ComboBox.create(myModel);
        mySchemeComboBox.addValueListener(event -> onSchemeSelected());

        Button saveAsButton = Button.create(ApplicationLocalize.buttonSaveAs(), event -> showSaveAsDialog());
        myDeleteButton = Button.create(ApplicationLocalize.buttonDelete(), event -> deleteSelectedScheme());

        HorizontalLayout topLayout = HorizontalLayout.create();
        topLayout.add(Label.create(ApplicationLocalize.comboboxSchemeName()));
        topLayout.add(mySchemeComboBox);
        topLayout.add(saveAsButton);
        topLayout.add(myDeleteButton);

        myLayout = DockLayout.create();
        myLayout.paddingBuilder().horizontalSet(Space.MEDIUM).bottomSet(Space.MEDIUM).apply();
        myLayout.top(topLayout);
        // the same bar is on every page, a search for its texts would find all of them
        myLayout.putUserData(ConfigurableSearchWalker.SKIP_SEARCH, Boolean.TRUE);
    }

    @RequiredUIAccess
    private void onSchemeSelected() {
        String name = mySchemeComboBox.getValue();
        if (name == null || !myListLoaded) {
            return;
        }

        myOptions.selectScheme(name);
        updateDeleteButton();
        myDispatcher.getMulticaster().schemeChanged(this);
    }

    @RequiredUIAccess
    private void updateDeleteButton() {
        myDeleteButton.setEnabled(!ColorAndFontOptions.isReadOnly(myOptions.getSelectedScheme()));
    }

    public Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    private void showSaveAsDialog() {
        SaveSchemeBox.showAsync(
            myLayout,
            ApplicationLocalize.titleSaveColorSchemeAs(),
            List.of(myOptions.getSchemeNames()),
            myOptions.getSelectedScheme().getName()
        ).whenCompleteAsync((name, error) -> {
            if (error == null && name != null) {
                myOptions.saveSchemeAs(name);
            }
        }, UIAccess.current());
    }

    @RequiredUIAccess
    private void deleteSelectedScheme() {
        String name = myOptions.getSelectedScheme().getName();
        MessageBoxes.yesNo()
            .asWarning()
            .title(ApplicationLocalize.dialogTitleDeleteColorScheme())
            .text(ApplicationLocalize.dialogMessageDeleteColorScheme(name))
            .showAsync(myLayout)
            .whenCompleteAsync((confirmed, error) -> {
                if (Boolean.TRUE.equals(confirmed)) {
                    myOptions.removeScheme(name);
                }
            }, UIAccess.current());
    }

    /**
     * @return false if the selected scheme cannot be changed, the user is told about it then
     */
    @RequiredUIAccess
    public boolean checkCanModifyScheme() {
        if (!ColorAndFontOptions.isReadOnly(myOptions.getSelectedScheme())) {
            return true;
        }

        if (!myReadOnlyMessageShown) {
            myReadOnlyMessageShown = true;
            MessageBoxes.okInfo(ApplicationLocalize.errorReadonlySchemeCannotBeModified())
                .title(ApplicationLocalize.titleCannotModifyReadonlyScheme())
                .showAsync(myLayout)
                .whenCompleteAsync((ignored, error) -> myReadOnlyMessageShown = false, UIAccess.current());
        }
        return false;
    }

    @RequiredUIAccess
    public void resetSchemesCombo(Object source) {
        if (this == source) {
            return;
        }

        myListLoaded = false;
        myModel.replaceAll(List.of(myOptions.getSchemeNames()));
        mySchemeComboBox.setValue(myOptions.getSelectedScheme().getName(), false);
        myListLoaded = true;

        updateDeleteButton();
        myDispatcher.getMulticaster().schemeChanged(this);
    }

    public void addListener(ColorAndFontSettingsListener listener) {
        myDispatcher.addListener(listener);
    }
}
