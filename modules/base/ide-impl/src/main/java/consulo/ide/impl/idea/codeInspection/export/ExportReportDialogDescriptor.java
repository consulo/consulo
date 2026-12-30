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
package consulo.ide.impl.idea.codeInspection.export;

import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.ide.impl.idea.codeEditor.printing.ExportToHTMLSettings;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

/**
 * Where to write a report. The answer is stored in {@link ExportToHTMLSettings} on OK.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public class ExportReportDialogDescriptor extends DialogDescriptor {
    private final Project myProject;
    private final ExportToHTMLSettings mySettings;
    private final boolean myCanBeOpenInBrowser;
    private final CheckBox myOpenInBrowserBox;
    private FileChooserTextBoxBuilder.@Nullable Controller myOutputDirectoryBox;

    @RequiredUIAccess
    public ExportReportDialogDescriptor(Project project, LocalizeValue title, boolean canBeOpenInBrowser) {
        super(title);
        myProject = project;
        mySettings = ExportToHTMLSettings.getInstance(project);
        myCanBeOpenInBrowser = canBeOpenInBrowser;
        myOpenInBrowserBox = CheckBox.create(InspectionLocalize.inspectionExportOpenOption(), mySettings.OPEN_IN_BROWSER);
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(40, 10);
    }

    @Override
    protected DialogOkAction createOkAction() {
        return new DialogOkAction(InspectionLocalize.inspectionExportSaveButton());
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        FileChooserTextBoxBuilder.Controller outputDirectoryBox = FileChooserTextBoxBuilder.create(myProject)
            .fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFolderDescriptor())
            .dialogTitle(CodeEditorLocalize.exportToHtmlSelectOutputDirectoryTitle())
            .dialogDescription(CodeEditorLocalize.exportToHtmlSelectOutputDirectoryDescription())
            .uiDisposable(uiDisposable)
            .build();
        outputDirectoryBox.setValue(StringUtil.notNullize(mySettings.OUTPUT_DIRECTORY));
        outputDirectoryBox.getComponent().addValueListener(event -> updateOkButtonState());
        myOutputDirectoryBox = outputDirectoryBox;

        VerticalLayout layout = VerticalLayout.create();
        layout.add(
            FormBuilder.create()
                .addLabeled(CodeEditorLocalize.exportToHtmlOutputDirectoryLabel(), outputDirectoryBox.getComponent())
                .build()
        );
        if (myCanBeOpenInBrowser) {
            layout.add(myOpenInBrowserBox);
        }
        return layout;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        FileChooserTextBoxBuilder.Controller outputDirectoryBox = myOutputDirectoryBox;
        return outputDirectoryBox != null && !outputDirectoryBox.getValue().isBlank();
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        FileChooserTextBoxBuilder.Controller outputDirectoryBox = myOutputDirectoryBox;
        if (value == getOkValue() && outputDirectoryBox != null) {
            mySettings.OUTPUT_DIRECTORY = outputDirectoryBox.getValue().trim();
            if (myCanBeOpenInBrowser) {
                mySettings.OPEN_IN_BROWSER = myOpenInBrowserBox.getValueOrError();
            }
        }
        return true;
    }
}
