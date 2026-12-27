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

import consulo.application.Application;
import consulo.application.localize.ApplicationLocalize;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.arrangement.Rearranger;
import consulo.language.codeStyle.arrangement.std.ArrangementStandardSettingsAware;
import consulo.language.codeStyle.ui.setting.CodeStyleSchemesModelListener;
import consulo.language.codeStyle.impl.internal.ui.CodeStylePagesPanel;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.ui.setting.CodeStyleSchemesModel;
import consulo.language.codeStyle.ui.setting.arrangement.ArrangementSettingsPanel;
import consulo.ui.Component;
import consulo.ui.PseudoComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.layout.DockLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import consulo.virtualFileSystem.fileType.FileType;
import java.util.Objects;

/**
 * The code style of a described language: the choice of the scheme and the pages of the language below it.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class LanguageCodeStylePanel implements PseudoComponent {
    /**
     * @param target the settings of the scheme. They may move to another scheme when a scheme which cannot be modified is applied
     * @param edited a copy the fields change
     */
    private record EditedScheme(CodeStyleValues target, CodeStyleValues edited) {
        private boolean isModified() {
            return !edited.isSame(target);
        }
    }

    private final CodeStyleSchemesModel myModel;
    private final CodeStyleDescription myDescription;
    private final CodeStyleSchemesPanel mySchemesPanel;
    private final CodeStylePagesPanel myPagesPanel;
    private final DockLayout myLayout;

    private final Map<CodeStyleScheme, EditedScheme> myEditedSchemes = new HashMap<>();
    // the panel edits the settings of one scheme at a time
    private final @Nullable ArrangementSettingsPanel myArrangementPanel;
    private @Nullable EditedScheme myShownScheme;

    @RequiredUIAccess
    public LanguageCodeStylePanel(CodeStyleSchemesModel model, CodeStyleDescription description, Disposable uiDisposable) {
        myModel = model;
        myDescription = description;
        mySchemesPanel = new CodeStyleSchemesPanel(model);
        myPagesPanel = new CodeStylePagesPanel(model.getProject(), description, uiDisposable);
        myArrangementPanel = createArrangementPanel(model, description);
        if (myArrangementPanel != null) {
            Disposer.register(uiDisposable, myArrangementPanel);
            myPagesPanel.addTab(
                ApplicationLocalize.arrangementTitleSettingsTab(),
                TargetAWT.wrap(Objects.requireNonNull(myArrangementPanel.getPanel()))
            );
        }
        myLayout = DockLayout.create().top(mySchemesPanel.getLayout()).center(myPagesPanel);

        model.addListener(new CodeStyleSchemesModelListener() {
            @Override
            @RequiredUIAccess
            public void currentSchemeChanged(@Nullable Object source) {
                if (source != mySchemesPanel) {
                    mySchemesPanel.onSelectedSchemeChanged();
                }
                showSelectedScheme();
            }

            @Override
            @RequiredUIAccess
            public void schemeListChanged() {
                mySchemesPanel.resetSchemesCombo();
            }

            @Override
            public void currentSettingsChanged() {
            }

            @Override
            @RequiredUIAccess
            public void usePerProjectSettingsOptionChanged() {
                mySchemesPanel.usePerProjectSettingsOptionChanged();
            }

            @Override
            @RequiredUIAccess
            public void schemeChanged(CodeStyleScheme scheme) {
                forgetScheme(scheme);
                showSelectedScheme();
            }
        });

        mySchemesPanel.resetSchemesCombo();
        showSelectedScheme();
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

        EditedScheme editedScheme = myEditedSchemes.computeIfAbsent(scheme, it -> {
            CodeStyleSettings settings = it.getCodeStyleSettings();
            return new EditedScheme(
                settings.getValues(myDescription.getLanguage()),
                settings.clone().getValues(myDescription.getLanguage())
            );
        });
        saveArrangement();
        myShownScheme = editedScheme;
        myPagesPanel.show(editedScheme.edited());
        if (myArrangementPanel != null) {
            myArrangementPanel.reset(editedScheme.edited().getSettings());
        }
    }

    /**
     * The rules of the arrangement can only be edited on Swing yet.
     */
    @RequiredUIAccess
    private static @Nullable ArrangementSettingsPanel createArrangementPanel(CodeStyleSchemesModel model, CodeStyleDescription description) {
        Language language = description.getLanguage();
        FileType fileType = language.getAssociatedFileType();
        if (fileType == null
            || !Application.get().isSwingApplication()
            || !(Rearranger.forLanguage(language) instanceof ArrangementStandardSettingsAware)) {
            return null;
        }

        return new ArrangementSettingsPanel(model.getSelectedScheme().getCodeStyleSettings(), language) {
            @Override
            protected int getRightMargin() {
                return 80;
            }

            @Override
            protected FileType getFileType() {
                return fileType;
            }

            @Override
            protected @Nullable String getPreviewText() {
                return null;
            }
        };
    }

    private void saveArrangement() {
        if (myArrangementPanel != null && myShownScheme != null) {
            CodeStyleSettings settings = myShownScheme.edited().getSettings();
            // the rules which are there by default are not written
            if (myArrangementPanel.isModified(settings)) {
                myArrangementPanel.apply(settings);
            }
        }
    }

    public boolean isModified() {
        saveArrangement();
        for (EditedScheme editedScheme : myEditedSchemes.values()) {
            if (editedScheme.isModified()) {
                return true;
            }
        }
        return false;
    }

    public boolean isModified(CodeStyleScheme scheme) {
        saveArrangement();
        EditedScheme editedScheme = myEditedSchemes.get(scheme);
        return editedScheme != null && editedScheme.isModified();
    }

    @RequiredUIAccess
    public void apply() {
        saveArrangement();
        // the settings of a scheme which cannot be modified already belong to its copy, which may be shown with the values from before
        List<EditedScheme> modified = new ArrayList<>();
        for (EditedScheme editedScheme : myEditedSchemes.values()) {
            if (editedScheme.isModified()) {
                modified.add(editedScheme);
            }
        }
        for (EditedScheme editedScheme : modified) {
            editedScheme.target().copyFrom(editedScheme.edited());
        }
        reset();
    }

    @RequiredUIAccess
    public void reset() {
        myEditedSchemes.clear();
        myShownScheme = null;
        showSelectedScheme();
    }

    /**
     * The next time the scheme is shown its current settings are taken.
     */
    public void forgetScheme(CodeStyleScheme scheme) {
        myEditedSchemes.remove(scheme);
    }
}
