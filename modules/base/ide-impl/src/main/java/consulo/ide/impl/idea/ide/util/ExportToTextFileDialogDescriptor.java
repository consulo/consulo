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
package consulo.ide.impl.idea.ide.util;

import consulo.disposer.Disposable;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.CopyPasteManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.ExporterToTextFile;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.collection.ArrayUtil;
import consulo.util.io.FileUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;

/**
 * The text of an exporter, and the file it is to be written to.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
final class ExportToTextFileDialogDescriptor extends DialogDescriptor {
    private final Project myProject;
    private final ExporterToTextFile myExporter;

    private String myText = "";
    private FileChooserTextBoxBuilder.@Nullable Controller myFileBox;

    ExportToTextFileDialogDescriptor(Project project, ExporterToTextFile exporter) {
        super(IdeLocalize.titleExportPreview());
        myProject = project;
        myExporter = exporter;
    }

    @Override
    public String getDimensionServiceKey() {
        return "#consulo.ide.impl.idea.ide.util.ExportDialog";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(60, 36);
    }

    @Override
    protected DialogOkAction createOkAction() {
        return new DialogOkAction(IdeLocalize.buttonSave());
    }

    @Override
    public AnAction[] createActions(boolean inverseOrder) {
        AnAction[] actions = super.createActions(inverseOrder);
        AnAction copyAction = DumbAwareAction.create(IdeLocalize.buttonCopy(), e -> CopyPasteManager.getInstance().setText(myText));
        return inverseOrder ? ArrayUtil.prepend(copyAction, actions) : ArrayUtil.append(actions, copyAction);
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        FileChooserTextBoxBuilder.Controller fileBox = FileChooserTextBoxBuilder.create(myProject)
            .fileChooserDescriptor(FileChooserDescriptorFactory.createSingleLocalFileDescriptor())
            .dialogTitle(IdeLocalize.titleExportFileLocation())
            .uiDisposable(uiDisposable)
            .build();
        fileBox.setValue(getInitialFilePath());
        fileBox.getComponent().addValueListener(event -> updateOkButtonState());
        myFileBox = fileBox;

        EditorBox textBox = myProject.getApplication().getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .multiline()
            .viewer()
            .editorFont()
            .build();

        VerticalLayout top = VerticalLayout.create();
        top.add(FormBuilder.create().addLabeled(IdeLocalize.editboxExportToFile(), fileBox.getComponent()).build());
        Component settingsEditor = myExporter.createSettingsEditor(() -> updateText(textBox), uiDisposable);
        if (settingsEditor != null) {
            top.add(settingsEditor);
        }
        updateText(textBox);

        DockLayout layout = DockLayout.create();
        layout.top(top);
        layout.center(textBox);
        return layout;
    }

    @RequiredUIAccess
    private void updateText(EditorBox textBox) {
        myText = myExporter.getReportText();
        textBox.setValue(myText);
    }

    private String getInitialFilePath() {
        String filePath = FileUtil.toSystemDependentName(myExporter.getDefaultFilePath());
        String basePath = myProject.getBasePath();
        return filePath.isEmpty() || basePath == null || new File(filePath).isAbsolute()
            ? filePath
            : FileUtil.toSystemDependentName(basePath) + File.separator + filePath;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return !getFilePath().isEmpty();
    }

    String getFilePath() {
        FileChooserTextBoxBuilder.Controller fileBox = myFileBox;
        return fileBox == null ? "" : fileBox.getValue().trim();
    }

    String getText() {
        return myText;
    }
}
