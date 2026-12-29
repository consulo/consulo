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
package consulo.ide.impl.idea.codeEditor.printing;

import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.configurable.ConfigurationException;
import consulo.configurable.UnnamedConfigurable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.language.editor.action.PrintOption;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.io.FileUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What to export, where to, and the options of the generated pages. They are written to {@link ExportToHTMLSettings} on OK.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class ExportToHTMLDialogDescriptor extends DialogDescriptor {
    private static final String DEFAULT_DIRECTORY_NAME = "exportToHTML";

    private final Project myProject;
    private final ExportToHTMLSettings mySettings;
    private final @Nullable String myFileName;
    private final @Nullable String myDirectoryName;
    private final boolean myTextSelected;

    private final RadioGroup<Integer> myScopeGroup = RadioGroup.create();
    private final CheckBox mySubdirectoriesBox;
    private final CheckBox myLineNumbersBox;
    private final CheckBox myOpenInBrowserBox;
    private final List<UnnamedConfigurable> myOptions = new ArrayList<>();

    private FileChooserTextBoxBuilder.@Nullable Controller myOutputDirectoryBox;

    /**
     * @param fileName      null when there is no file to export
     * @param directoryName null when there is no directory to export
     */
    @RequiredUIAccess
    ExportToHTMLDialogDescriptor(Project project, @Nullable String fileName, @Nullable String directoryName, boolean textSelected) {
        super(CodeEditorLocalize.exportToHtmlTitle());
        myProject = project;
        mySettings = ExportToHTMLSettings.getInstance(project);
        myFileName = fileName;
        myDirectoryName = directoryName;
        myTextSelected = textSelected;

        mySubdirectoriesBox =
            CheckBox.create(CodeEditorLocalize.exportToHtmlIncludeSubdirectoriesCheckbox(), mySettings.isIncludeSubdirectories());
        myLineNumbersBox =
            CheckBox.create(CodeEditorLocalize.exportToHtmlOptionsShowLineNumbersCheckbox(), mySettings.PRINT_LINE_NUMBERS);
        myOpenInBrowserBox =
            CheckBox.create(CodeEditorLocalize.exportToHtmlOpenGeneratedHtmlCheckbox(), mySettings.OPEN_IN_BROWSER);
    }

    @Override
    public String getHelpId() {
        return HelpID.EXPORT_TO_HTML;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(45, 28);
    }

    @Override
    protected DialogOkAction createOkAction() {
        return new DialogOkAction(CodeEditorLocalize.exportToHtmlSaveButton());
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        RadioButton fileButton = myScopeGroup.newButton(
            CodeEditorLocalize.exportToHtmlFileNameRadio(StringUtil.notNullize(myFileName)),
            PrintSettings.PRINT_FILE
        );
        fileButton.setEnabled(myFileName != null);
        RadioButton selectedTextButton =
            myScopeGroup.newButton(CodeEditorLocalize.exportToHtmlSelectedTextRadio(), PrintSettings.PRINT_SELECTED_TEXT);
        selectedTextButton.setEnabled(myTextSelected);
        RadioButton directoryButton = myScopeGroup.newButton(
            CodeEditorLocalize.exportToHtmlAllFilesInDirectoryRadio(StringUtil.notNullize(myDirectoryName)),
            PrintSettings.PRINT_DIRECTORY
        );
        directoryButton.setEnabled(myDirectoryName != null);

        myScopeGroup.setValue(getInitialScope());
        myScopeGroup.addValueListener(scope -> updateSubdirectoriesEnabled());
        updateSubdirectoriesEnabled();
        mySubdirectoriesBox.paddingBuilder().leftSet(Space.X_LARGE).apply();

        FileChooserTextBoxBuilder.Controller outputDirectoryBox = FileChooserTextBoxBuilder.create(myProject)
            .fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFolderDescriptor())
            .dialogTitle(CodeEditorLocalize.exportToHtmlSelectOutputDirectoryTitle())
            .dialogDescription(CodeEditorLocalize.exportToHtmlSelectOutputDirectoryDescription())
            .uiDisposable(uiDisposable)
            .build();
        outputDirectoryBox.setValue(getInitialOutputDirectory());
        outputDirectoryBox.getComponent().addValueListener(event -> updateOkButtonState());
        myOutputDirectoryBox = outputDirectoryBox;

        VerticalLayout options = VerticalLayout.create();
        options.add(myLineNumbersBox);
        myProject.getApplication().getExtensionPoint(PrintOption.class).forEach(option -> addOption(option, options, uiDisposable));
        options.add(myOpenInBrowserBox);

        VerticalLayout layout = VerticalLayout.create();
        layout.add(fileButton);
        layout.add(selectedTextButton);
        layout.add(directoryButton);
        layout.add(mySubdirectoriesBox);
        layout.add(
            FormBuilder.create()
                .addLabeled(CodeEditorLocalize.exportToHtmlOutputDirectoryLabel(), outputDirectoryBox.getComponent())
                .build()
        );
        layout.add(LabeledLayout.create(CodeEditorLocalize.exportToHtmlOptionsGroup(), options));
        return layout;
    }

    @RequiredUIAccess
    private void addOption(PrintOption option, VerticalLayout layout, Disposable uiDisposable) {
        UnnamedConfigurable configurable = option.createConfigurable();
        Component component = configurable.createUIComponent(uiDisposable);
        if (component != null) {
            layout.add(component);
        }
        configurable.reset();
        myOptions.add(configurable);
        Disposer.register(uiDisposable, configurable::disposeUIResources);
    }

    private @Nullable Integer getInitialScope() {
        if (myTextSelected) {
            return PrintSettings.PRINT_SELECTED_TEXT;
        }
        if (myFileName != null) {
            return PrintSettings.PRINT_FILE;
        }
        return myDirectoryName != null ? PrintSettings.PRINT_DIRECTORY : null;
    }

    private String getInitialOutputDirectory() {
        String outputDirectory = mySettings.OUTPUT_DIRECTORY;
        if (outputDirectory != null) {
            return outputDirectory;
        }
        String basePath = myProject.getBasePath();
        return basePath == null ? "" : FileUtil.toSystemDependentName(basePath) + File.separator + DEFAULT_DIRECTORY_NAME;
    }

    @RequiredUIAccess
    private void updateSubdirectoriesEnabled() {
        mySubdirectoriesBox.setEnabled(Objects.equals(myScopeGroup.getValue(), PrintSettings.PRINT_DIRECTORY));
    }

    @Override
    public boolean doUpdateOkButtonState() {
        FileChooserTextBoxBuilder.Controller outputDirectoryBox = myOutputDirectoryBox;
        return myScopeGroup.getValue() != null && outputDirectoryBox != null && !outputDirectoryBox.getValue().isBlank();
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        FileChooserTextBoxBuilder.Controller outputDirectoryBox = myOutputDirectoryBox;
        if (value != getOkValue() || outputDirectoryBox == null) {
            return true;
        }

        try {
            for (UnnamedConfigurable option : myOptions) {
                option.apply();
            }
        }
        catch (ConfigurationException e) {
            MessageBoxes.okError(LocalizeValue.ofNullable(e.getMessage())).title(getTitle()).showAsync(window);
            return false;
        }

        mySettings.setPrintScope(myScopeGroup.getValueOrError());
        mySettings.setIncludeSubpackages(mySubdirectoriesBox.getValueOrError());
        mySettings.PRINT_LINE_NUMBERS = myLineNumbersBox.getValueOrError();
        mySettings.OPEN_IN_BROWSER = myOpenInBrowserBox.getValueOrError();
        mySettings.OUTPUT_DIRECTORY = outputDirectoryBox.getValue().trim();
        return true;
    }
}
