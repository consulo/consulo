/*
/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

import consulo.component.persist.scheme.SchemeImporter;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.CodeStyleSettingsModifier;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.impl.internal.scheme.SchemeBar;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.style.ComponentColors;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class CodeStyleSchemesPanel {
    private final CodeStyleSchemesModelImpl myModel;
    private final SchemeBar<CodeStyleScheme> myBar;
    private final HorizontalLayout myOverrideNote;

    @RequiredUIAccess
    public CodeStyleSchemesPanel(CodeStyleSchemesModelImpl model) {
        myModel = model;

        myBar = SchemeBar.<CodeStyleScheme>builder(
                model::getAllSortedSchemes,
                model::getSelectedScheme,
                scheme -> LocalizeValue.of(scheme.getName()),
                this::select
            )
            .builtIn(scheme -> !canBeRemoved(scheme))
            .project(model::isProjectScheme, LocalizeValue.empty())
            .replaceInProject(this::copyToProject)
            .copyToIde((scheme, name) -> select(model.exportProjectScheme(name)))
            .duplicate(scheme -> !model.isProjectScheme(scheme), (scheme, name) -> select(createScheme(name, scheme)))
            .rename(this::canBeRemoved, model::renameScheme)
            .reset(CodeStyleScheme::isDefault, model::differsFromDefaults, model::restoreDefaults)
            .delete(this::canBeRemoved, model::removeScheme)
            .otherActions(scheme -> createImportActions())
            .build();

        HorizontalLayout layout = myBar.getComponent();
        layout.paddingBuilder().verticalSet(Space.MEDIUM).horizontalSet(Space.LARGE).apply();

        myOverrideNote = HorizontalLayout.create();
        myOverrideNote.setVisible(false);
        layout.add(myOverrideNote);
        updateOverrideNote();
    }

    private boolean canBeRemoved(CodeStyleScheme scheme) {
        return !scheme.isDefault() && !myModel.isProjectScheme(scheme);
    }

    @RequiredUIAccess
    private void copyToProject(CodeStyleScheme scheme) {
        myModel.copyToProject(scheme);
        myModel.setUsePerProjectSettings(true);
    }

    @RequiredUIAccess
    private CodeStyleScheme createScheme(String name, CodeStyleScheme parent) {
        CodeStyleScheme scheme = myModel.createNewScheme(name, parent);
        myModel.addScheme(scheme, false);
        return scheme;
    }

    private List<AnAction> createImportActions() {
        List<AnAction> actions = new ArrayList<>();
        for (SchemeImporter<CodeStyleScheme> importer : SchemeImporter.getExtensions(CodeStyleScheme.class)) {
            actions.add(DumbAwareAction.create(
                CodeStyleLocalize.actionImportCodeStyleScheme(importer.getName()),
                event -> new CodeStyleSchemeImport(myModel, myBar, importer).chooseFile()
            ));
        }
        return actions;
    }

    /**
     * Tells that something else has a say about single files, whatever is set here.
     */
    @RequiredUIAccess
    private void updateOverrideNote() {
        Project project = myModel.getProject();
        UIAccess uiAccess = UIAccess.current();
        // a modifier may have to look for files
        project.getApplication().executeOnPooledThread(() -> {
            CodeStyleSettingsModifier modifier = project.isDisposed() ? null : project.getApplication()
                .getExtensionPoint(CodeStyleSettingsModifier.class)
                .findFirstSafe(it -> it.mayOverrideSettingsOf(project));
            uiAccess.give(() -> showOverrideNote(modifier));
        });
    }

    @RequiredUIAccess
    private void showOverrideNote(@Nullable CodeStyleSettingsModifier modifier) {
        myOverrideNote.removeAll();
        myOverrideNote.setVisible(modifier != null);
        if (modifier == null) {
            return;
        }

        Label label = Label.create(CodeStyleLocalize.codeStyleMayBeOverridden(modifier.getName()));
        label.setForegroundColor(ComponentColors.DISABLED_TEXT);
        myOverrideNote.add(label);

        Consumer<CodeStyleSettings> disablingFunction = modifier.getDisablingFunction();
        if (disablingFunction != null) {
            myOverrideNote.add(Hyperlink.create(CodeStyleLocalize.codeStyleOverrideDisable(), event -> disable(disablingFunction)));
        }
    }

    @RequiredUIAccess
    private void disable(Consumer<CodeStyleSettings> disablingFunction) {
        CodeStyleScheme scheme = myModel.getSelectedScheme();
        disablingFunction.accept(scheme.getCodeStyleSettings());
        // the pages edit a copy and would bring the old state back
        disablingFunction.accept(myModel.getCloneSettings(scheme));
        CodeStyleSettingsManager.getInstance(myModel.getProject()).notifyCodeStyleSettingsChanged();
        updateOverrideNote();
    }

    @RequiredUIAccess
    private void select(CodeStyleScheme scheme) {
        if (myModel.isProjectScheme(scheme)) {
            myModel.setUsePerProjectSettings(true);
        }
        else {
            myModel.selectScheme(scheme, this);
            myModel.setUsePerProjectSettings(false);
        }
    }

    /**
     * Shows the schemes of the model again.
     */
    @RequiredUIAccess
    public void update() {
        myBar.update();
    }

    @RequiredUIAccess
    public Component getLayout() {
        return myBar.getComponent();
    }
}
