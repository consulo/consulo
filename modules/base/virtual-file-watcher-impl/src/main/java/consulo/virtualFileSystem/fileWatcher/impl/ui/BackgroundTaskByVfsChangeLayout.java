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
package consulo.virtualFileSystem.fileWatcher.impl.ui;

import consulo.disposer.Disposable;
import consulo.execution.ui.CommonProgramParametersLayout;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.util.FormBuilder;
import consulo.util.io.FileUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileWatcher.BackgroundTaskByVfsParameters;
import consulo.virtualFileSystem.fileWatcher.impl.localize.FileWatcherLocalize;

/**
 * @author VISTALL
 * @since 31-Jul-22
 */
public class BackgroundTaskByVfsChangeLayout extends CommonProgramParametersLayout<BackgroundTaskByVfsParameters> {
    private final Project myProject;
    private final Disposable myUIDisposable;

    private CheckBox myShowConsoleCheckBox;
    private FileChooserTextBoxBuilder.Controller myExePathController;
    private FileChooserTextBoxBuilder.Controller myOutputPathController;

    public BackgroundTaskByVfsChangeLayout(Project project, DialogService dialogService, Disposable uiDisposable) {
        super(dialogService);
        myProject = project;
        myUIDisposable = uiDisposable;
    }

    @Override
    protected Project getProject() {
        return myProject;
    }

    @RequiredUIAccess
    private FileChooserTextBoxBuilder.Controller createPathBox(FileChooserDescriptor descriptor, LocalizeValue title) {
        return FileChooserTextBoxBuilder.create(myProject)
            .fileChooserDescriptor(descriptor)
            .dialogTitle(title)
            .uiDisposable(myUIDisposable)
            .build();
    }

    @RequiredUIAccess
    @Override
    protected void addBefore(FormBuilder builder) {
        myExePathController = createPathBox(
            FileChooserDescriptorFactory.createSingleFileOrExecutableAppDescriptor(),
            FileWatcherLocalize.backgroundTasksExecutableTitle()
        );
        builder.addLabeled(FileWatcherLocalize.backgroundTasksExecutableLabel(), myExePathController.getComponent());

        super.addBefore(builder);
    }

    @RequiredUIAccess
    @Override
    protected void addAfter(FormBuilder builder) {
        myOutputPathController = createPathBox(
            FileChooserDescriptorFactory.createSingleFolderDescriptor(),
            FileWatcherLocalize.backgroundTasksOutputTitle()
        );
        builder.addLabeled(FileWatcherLocalize.backgroundTasksOutputLabel(), myOutputPathController.getComponent());

        myShowConsoleCheckBox = CheckBox.create(FileWatcherLocalize.backgroundTasksShowConsole());
        builder.addBottom(myShowConsoleCheckBox);
    }

    @RequiredUIAccess
    @Override
    public void apply(BackgroundTaskByVfsParameters configuration) {
        super.apply(configuration);
        configuration.setShowConsole(myShowConsoleCheckBox.getValueOrError());
        configuration.setExePath(FileUtil.toSystemIndependentName(myExePathController.getValue()));
        configuration.setOutPath(FileUtil.toSystemIndependentName(myOutputPathController.getValue()));
    }

    @RequiredUIAccess
    @Override
    public void reset(BackgroundTaskByVfsParameters configuration) {
        super.reset(configuration);
        myShowConsoleCheckBox.setValue(configuration.isShowConsole());
        myExePathController.setValue(FileUtil.toSystemDependentName(configuration.getExePath()));
        myOutputPathController.setValue(FileUtil.toSystemDependentName(StringUtil.notNullize(configuration.getOutPath())));
    }
}
