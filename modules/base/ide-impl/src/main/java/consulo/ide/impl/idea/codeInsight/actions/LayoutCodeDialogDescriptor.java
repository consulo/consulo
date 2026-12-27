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
package consulo.ide.impl.idea.codeInsight.actions;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationPropertiesComponent;
import consulo.disposer.Disposable;
import consulo.language.codeStyle.arrangement.Rearranger;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.refactoring.ImportOptimizer;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.versionControlSystem.FormatChangedTextUtil;
import consulo.versionControlSystem.util.VcsUtil;
import org.jspecify.annotations.Nullable;

/**
 * Asks what of a file is reformatted, and what is done with it besides. The answers are the defaults of the next time.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
class LayoutCodeDialogDescriptor extends DialogDescriptor {
    private static final String HELP_ID = "editing.codeReformatting";

    private final PsiFile myFile;
    private final boolean myTextSelected;
    private final boolean myHasChanges;
    private final boolean myCanOptimizeImports;
    private final boolean myCanRearrangeCode;
    private final LocalizeValue myNoChangesReason;
    private final LastRunReformatCodeOptionsProvider myLastRunOptions;

    private @Nullable RadioGroup<TextRangeType> myScope;
    private @Nullable CheckBox myOptimizeImports;
    private @Nullable CheckBox myRearrangeCode;

    @RequiredReadAction
    LayoutCodeDialogDescriptor(PsiFile file, boolean textSelected) {
        super(CodeInsightLocalize.reformatFileDialogTitle(file.getName()));
        myFile = file;
        myTextSelected = textSelected;
        myHasChanges = FormatChangedTextUtil.hasChanges(file);
        myCanOptimizeImports = !ImportOptimizer.forFile(file).isEmpty();
        myCanRearrangeCode = Rearranger.forLanguage(file.getLanguage()) != null;
        myNoChangesReason = VcsUtil.isFileUnderVcs(file.getProject(), VcsUtil.getFilePath(file.getVirtualFile()))
            ? CodeInsightLocalize.reformatOptionNoChanges()
            : CodeInsightLocalize.reformatOptionNoVcs();
        myLastRunOptions = new LastRunReformatCodeOptionsProvider(ApplicationPropertiesComponent.getInstance());
    }

    @Override
    public String getHelpId() {
        return HELP_ID;
    }

    @Override
    protected DialogOkAction createOkAction() {
        return new DialogOkAction(CodeInsightLocalize.reformatCodeAcceptButtonText());
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        HorizontalLayout root = HorizontalLayout.create(Space.LARGE);
        root.add(LabeledLayout.create(CodeInsightLocalize.reformatFileDialogScope(), createScope()));

        VerticalLayout optional = VerticalLayout.create();
        if (myCanOptimizeImports) {
            myOptimizeImports = CheckBox.create(CodeInsightLocalize.reformatOptionOptimizeImports(), myLastRunOptions.getLastOptimizeImports());
            optional.add(myOptimizeImports);
        }
        if (myCanRearrangeCode) {
            myRearrangeCode =
                CheckBox.create(CodeInsightLocalize.reformatOptionRearrangeCode(), myLastRunOptions.isRearrangeCode(myFile.getLanguage()));
            optional.add(myRearrangeCode);
        }
        if (myCanOptimizeImports || myCanRearrangeCode) {
            root.add(LabeledLayout.create(CodeInsightLocalize.reformatFileDialogOptional(), optional));
        }
        return root;
    }

    @RequiredUIAccess
    private Component createScope() {
        VerticalLayout layout = VerticalLayout.create();
        RadioGroup<TextRangeType> scope = RadioGroup.create();
        myScope = scope;

        if (!(myFile.getVirtualFile() instanceof LightVirtualFile)) {
            RadioButton changedText = scope.newButton(CodeInsightLocalize.reformatOptionVcsChangedRegion(), TextRangeType.VCS_CHANGED_TEXT);
            changedText.setEnabled(myHasChanges);
            if (!myHasChanges) {
                changedText.setToolTipText(myNoChangesReason);
            }
            layout.add(changedText);
        }

        RadioButton selectedText = scope.newButton(CodeInsightLocalize.reformatOptionSelectedText(), TextRangeType.SELECTED_TEXT);
        selectedText.setEnabled(myTextSelected);
        if (!myTextSelected) {
            selectedText.setToolTipText(CodeInsightLocalize.reformatOptionNoSelection());
        }
        layout.add(selectedText);

        layout.add(scope.newButton(CodeInsightLocalize.reformatOptionWholeFile(), TextRangeType.WHOLE_FILE));

        if (myTextSelected) {
            scope.setValue(TextRangeType.SELECTED_TEXT);
        }
        else if (myHasChanges && myLastRunOptions.getLastTextRangeType() == TextRangeType.VCS_CHANGED_TEXT) {
            scope.setValue(TextRangeType.VCS_CHANGED_TEXT);
        }
        else {
            scope.setValue(TextRangeType.WHOLE_FILE);
        }
        return layout;
    }

    /**
     * @return what was chosen, it is remembered too
     */
    LayoutCodeOptions saveOptions() {
        TextRangeType scope = myScope == null ? TextRangeType.WHOLE_FILE : myScope.getValueOrError();
        ReformatCodeRunOptions options = new ReformatCodeRunOptions(scope);
        if (myOptimizeImports != null) {
            options.setOptimizeImports(myOptimizeImports.getValueOrError());
            myLastRunOptions.saveOptimizeImportsState(options.isOptimizeImports());
        }
        if (myRearrangeCode != null) {
            options.setRearrangeCode(myRearrangeCode.getValueOrError());
            myLastRunOptions.saveRearrangeState(myFile.getLanguage(), options.isRearrangeCode());
        }
        if (scope != TextRangeType.SELECTED_TEXT && myHasChanges) {
            myLastRunOptions.saveProcessVcsChangedTextState(scope == TextRangeType.VCS_CHANGED_TEXT);
        }
        return options;
    }
}
