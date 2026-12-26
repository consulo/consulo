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

package consulo.externalTool.impl.internal;

import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.execution.localize.ExecutionLocalize;
import consulo.externalTool.impl.internal.localize.ExternalToolLocalize;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.localize.LocalizeValue;
import consulo.pathMacro.MacroSelector;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.Button;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.TextBoxWithHistory;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

/**
 * Edits a tool, which is changed only when the dialog is confirmed.
 */
class ToolEditorDialogDescriptor extends DialogDescriptor {
    private class UI {
        private final TextBox myNameBox;
        private final TextBoxWithHistory myGroupBox;
        private final TextBox myDescriptionBox;

        private final CheckBox mySynchronizeBox;
        private final CheckBox myUseConsoleBox;
        private final CheckBox myShowConsoleOnStdOutBox;
        private final CheckBox myShowConsoleOnStdErrBox;

        private final CheckBox myShowInMainMenuBox;
        private final CheckBox myShowInEditorBox;
        private final CheckBox myShowInProjectViewsBox;
        private final CheckBox myShowInSearchResultsBox;

        private final TextBox myProgramBox;
        private final TextBox myParametersBox;
        private final TextBox myWorkingDirectoryBox;

        private FilterInfo[] myOutputFilters;

        private final VerticalLayout myRootLayout;

        @RequiredUIAccess
        private UI(Disposable uiDisposable) {
            myNameBox = TextBox.create(myTool.getName());
            myNameBox.addValueListener(event -> updateOkButtonState());
            myGroupBox = TextBoxWithHistory.create(myTool.getGroup());
            myGroupBox.setHistory(myGroups);
            myDescriptionBox = TextBox.create(myTool.getDescription());

            mySynchronizeBox = CheckBox.create(ExternalToolLocalize.toolsSynchronizeFilesCheckbox(), myTool.synchronizeAfterExecution());
            myUseConsoleBox = CheckBox.create(ExternalToolLocalize.toolsOpenConsoleCheckbox(), myTool.isUseConsole());
            myShowConsoleOnStdOutBox = CheckBox.create(ExecutionLocalize.logsShowConsoleOnStdout(), myTool.isShowConsoleOnStdOut());
            myShowConsoleOnStdErrBox = CheckBox.create(ExecutionLocalize.logsShowConsoleOnStderr(), myTool.isShowConsoleOnStdErr());
            myUseConsoleBox.addValueListener(event -> updateConsoleBoxes());
            updateConsoleBoxes();

            myOutputFilters = myTool.getOutputFilters();
            Button outputFiltersButton = Button.create(ExternalToolLocalize.toolsFiltersButton());
            outputFiltersButton.addClickListener(event -> editOutputFilters(outputFiltersButton));

            myShowInMainMenuBox = CheckBox.create(ExternalToolLocalize.toolsMenuMainCheckbox(), myTool.isShownInMainMenu());
            myShowInEditorBox = CheckBox.create(ExternalToolLocalize.toolsMenuEditorCheckbox(), myTool.isShownInEditor());
            myShowInProjectViewsBox = CheckBox.create(ExternalToolLocalize.toolsMenuProjectCheckbox(), myTool.isShownInProjectViews());
            myShowInSearchResultsBox = CheckBox.create(ExternalToolLocalize.toolsMenuSearchCheckbox(), myTool.isShownInSearchResultsPopup());

            FileChooserTextBoxBuilder.Controller program =
                createPathBox(FileChooserDescriptorFactory.createSingleFileOrExecutableAppDescriptor(), uiDisposable);
            program.setValue(StringUtil.notNullize(myTool.getProgram()));
            myProgramBox = program.getComponent();

            myParametersBox = TextBox.create(myTool.getParameters());

            FileChooserTextBoxBuilder.Controller workingDirectory =
                createPathBox(FileChooserDescriptorFactory.createSingleFolderDescriptor(), uiDisposable);
            workingDirectory.setValue(StringUtil.notNullize(myTool.getWorkingDirectory()).replace('/', File.separatorChar));
            myWorkingDirectoryBox = workingDirectory.getComponent();

            program.addPathChosenListener(path -> {
                Path parent = path.getParent();
                if (parent != null && StringUtil.isEmpty(myWorkingDirectoryBox.getValue())) {
                    myWorkingDirectoryBox.setValue(parent.toString());
                }
            });

            HorizontalLayout runOptions = HorizontalLayout.create(Space.LARGE);
            runOptions.add(mySynchronizeBox);
            runOptions.add(myUseConsoleBox);
            DockLayout runOptionsRow = DockLayout.create(Space.LARGE);
            runOptionsRow.left(runOptions);
            runOptionsRow.right(outputFiltersButton);
            HorizontalLayout consoleOptions = HorizontalLayout.create(Space.LARGE);
            consoleOptions.add(myShowConsoleOnStdOutBox);
            consoleOptions.add(myShowConsoleOnStdErrBox);
            VerticalLayout options = VerticalLayout.create();
            options.add(runOptionsRow);
            options.add(consoleOptions);

            HorizontalLayout places = HorizontalLayout.create(Space.LARGE);
            places.add(myShowInMainMenuBox);
            places.add(myShowInEditorBox);
            places.add(myShowInProjectViewsBox);
            places.add(myShowInSearchResultsBox);

            Component command = FormBuilder.create()
                .addLabeled(ExternalToolLocalize.toolsProgramLabel(), withInsertMacro(myProgramBox))
                .addLabeled(ExternalToolLocalize.toolsParametersLabel(), withInsertMacro(myParametersBox))
                .addLabeled(ExternalToolLocalize.toolsWorkingDirectoryLabel(), withInsertMacro(myWorkingDirectoryBox))
                .build();

            myRootLayout = VerticalLayout.create(Space.LARGE);
            myRootLayout.add(
                FormBuilder.create()
                    .addLabeled(ExternalToolLocalize.toolsNameLabel(), myNameBox)
                    .addLabeled(ExternalToolLocalize.toolsGroupLabel(), myGroupBox)
                    .addLabeled(ExternalToolLocalize.toolsDescriptionLabel(), myDescriptionBox)
                    .build()
            );
            myRootLayout.add(LabeledLayout.create(ExternalToolLocalize.toolsOptionsGroup(), options));
            myRootLayout.add(LabeledLayout.create(ExternalToolLocalize.toolsMenuGroup(), places));
            myRootLayout.add(LabeledLayout.create(ExternalToolLocalize.toolsToolGroup(), command));
        }

        @RequiredUIAccess
        private FileChooserTextBoxBuilder.Controller createPathBox(FileChooserDescriptor descriptor, Disposable uiDisposable) {
            return FileChooserTextBoxBuilder.create(myProject)
                .fileChooserDescriptor(descriptor)
                .uiDisposable(uiDisposable)
                .build();
        }

        @RequiredUIAccess
        private Component withInsertMacro(TextBox textBox) {
            Button insertButton = Button.create(ExternalToolLocalize.toolsInsertMacroButton());
            insertButton.addClickListener(event -> MacroSelector.getInstance().select(myProject, macro -> {
                textBox.replaceSelection(macro.getDecoratedName());
                textBox.focus();
            }));

            DockLayout layout = DockLayout.create(Space.MEDIUM);
            layout.center(textBox);
            layout.right(insertButton);
            return layout;
        }

        @RequiredUIAccess
        private void updateConsoleBoxes() {
            boolean useConsole = myUseConsoleBox.getValueOrError();
            myShowConsoleOnStdOutBox.setVisible(useConsole);
            myShowConsoleOnStdErrBox.setVisible(useConsole);
        }

        @RequiredUIAccess
        private void editOutputFilters(Button button) {
            OutputFiltersDialogDescriptor descriptor = new OutputFiltersDialogDescriptor(myOutputFilters);
            Application.get().getInstance(DialogService.class).build(button, descriptor).showAsync().whenComplete((value, error) -> {
                if (error == null) {
                    myOutputFilters = descriptor.getFilters();
                }
            });
        }

        @RequiredUIAccess
        private void apply() {
            myTool.setName(getText(myNameBox));
            myTool.setGroup(getText(myGroupBox));
            myTool.setDescription(getText(myDescriptionBox));
            myTool.setFilesSynchronizedAfterRun(mySynchronizeBox.getValueOrError());
            myTool.setUseConsole(myUseConsoleBox.getValueOrError());
            myTool.setShowConsoleOnStdOut(myShowConsoleOnStdOutBox.getValueOrError());
            myTool.setShowConsoleOnStdErr(myShowConsoleOnStdErrBox.getValueOrError());
            myTool.setShownInMainMenu(myShowInMainMenuBox.getValueOrError());
            myTool.setShownInEditor(myShowInEditorBox.getValueOrError());
            myTool.setShownInProjectViews(myShowInProjectViewsBox.getValueOrError());
            myTool.setShownInSearchResultsPopup(myShowInSearchResultsBox.getValueOrError());
            myTool.setProgram(getText(myProgramBox));
            myTool.setParameters(getText(myParametersBox));
            String workingDirectory = getText(myWorkingDirectoryBox);
            myTool.setWorkingDirectory(workingDirectory == null ? null : workingDirectory.trim().replace(File.separatorChar, '/'));
            myTool.setOutputFilters(myOutputFilters);
        }

        private static @Nullable String getText(TextBox textBox) {
            return BaseToolManager.convertString(textBox.getValue());
        }
    }

    private final @Nullable Project myProject;
    private final Tool myTool;
    private final List<String> myGroups;

    private @Nullable UI myUI;

    /**
     * @param tool   the tool to change when the dialog is confirmed
     * @param groups the names of the groups there are
     */
    ToolEditorDialogDescriptor(LocalizeValue title, @Nullable Project project, Tool tool, List<String> groups) {
        super(title);
        myProject = project;
        myTool = tool;
        myGroups = groups;
    }

    @Override
    public String getHelpId() {
        return "preferences.externalToolsEdit";
    }

    @Override
    public String getDimensionServiceKey() {
        return "#consulo.externalTool.impl.internal.ToolEditorDialog";
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        UI ui = new UI(uiDisposable);
        myUI = ui;
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        UI ui = myUI;
        return ui == null ? null : ui.myNameBox;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        UI ui = myUI;
        return ui != null && !StringUtil.isEmptyOrSpaces(ui.myNameBox.getValue());
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        UI ui = myUI;
        if (action instanceof DialogOkAction && ui != null) {
            ui.apply();
        }
        return true;
    }
}
