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
package consulo.versionControlSystem.impl.internal.configurable;

import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.configurable.ConfigurationException;
import consulo.configurable.UnnamedConfigurable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.MessageBoxes;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.UIAction;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.layout.DockLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.io.FileUtil;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.VcsDescriptor;
import consulo.versionControlSystem.VcsDirectoryMapping;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.internal.DefaultVcsRootPolicy;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A directory, or the project as a whole, with the version control system it is under.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class VcsMappingDialogDescriptor extends DialogDescriptor {
    private final Project myProject;
    private final ProjectLevelVcsManager myVcsManager;
    private final VcsDirectoryMapping myMapping;
    private final boolean myWholeProject;
    private final List<VcsDescriptor> myDescriptors = new ArrayList<>();

    private final RadioGroup<Boolean> myWholeProjectGroup = RadioGroup.create();
    private final ComboBox<VcsDescriptor> myVcsBox;
    private final DockLayout myVcsSettings = DockLayout.create(Space.NONE);

    private FileChooserTextBoxBuilder.@Nullable Controller myDirectoryBox;
    private @Nullable Disposable myUIDisposable;
    private @Nullable UnnamedConfigurable myVcsConfigurable;
    private @Nullable Disposable myVcsDisposable;

    /**
     * @param mapping null for a new one
     */
    @RequiredUIAccess
    VcsMappingDialogDescriptor(Project project, LocalizeValue title, @Nullable VcsDirectoryMapping mapping) {
        super(title);
        myProject = project;
        myVcsManager = ProjectLevelVcsManager.getInstance(project);
        myMapping = mapping == null
            ? new VcsDirectoryMapping("", "")
            : new VcsDirectoryMapping(mapping.getDirectory(), mapping.getVcs(), mapping.getRootSettings());

        VcsDescriptor none = VcsDescriptor.createFictive();
        myDescriptors.add(none);
        myDescriptors.addAll(List.of(myVcsManager.getAllVcss()));
        myVcsBox = ComboBox.create(myDescriptors);
        myVcsBox.setTextRenderer(descriptor -> descriptor == null ? LocalizeValue.empty() : descriptor.getDisplayName());
        myVcsBox.setValue(
            myDescriptors.stream()
                .filter(descriptor -> !descriptor.isNone() && descriptor.getId().equals(myMapping.getVcs()))
                .findFirst()
                .orElse(none),
            false
        );
        myWholeProject = mapping != null && mapping.isDefaultMapping();
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(45, 20);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        myUIDisposable = uiDisposable;

        FileChooserTextBoxBuilder.Controller directoryBox = FileChooserTextBoxBuilder.create(myProject)
            .fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFolderDescriptor())
            .dialogTitle(VcsLocalize.directoryMappingChooseTitle())
            .dialogDescription(VcsLocalize.directoryMappingChooseDescription())
            .uiDisposable(uiDisposable)
            .build();
        directoryBox.setValue(myMapping.isDefaultMapping() ? "" : FileUtil.toSystemDependentName(myMapping.getDirectory()));
        if (directoryBox.getValue().isEmpty()) {
            // an existing mapping can be set to no system on purpose
            directoryBox.addPathChosenListener(this::guessVcs);
        }
        myDirectoryBox = directoryBox;

        Component projectButton = myWholeProjectGroup.newButton(VcsLocalize.directoryMappingProject(), true);
        Component directoryButton = myWholeProjectGroup.newButton(VcsLocalize.directoryMappingDirectory(), false);
        myWholeProjectGroup.setValue(myWholeProject);
        myWholeProjectGroup.addValueListener(value -> updateDirectoryEnabled());
        updateDirectoryEnabled();

        HtmlLabel projectMessage =
            HtmlLabel.create(LocalizeValue.of(DefaultVcsRootPolicy.getInstance(myProject).getProjectConfigurationMessage(myProject)));
        projectMessage.setForegroundColor(ComponentColors.DISABLED_TEXT);

        myVcsBox.addValueListener(event -> updateVcsSettings());
        updateVcsSettings();

        DockLayout layout = DockLayout.create(Space.LARGE);
        layout.top(
            FormBuilder.create()
                .addLabeled(directoryButton, directoryBox.getComponent())
                .addLabeled(projectButton, projectMessage)
                .addLabeled(VcsLocalize.directoryMappingVcs(), myVcsBox)
                .build()
        );
        layout.center(myVcsSettings);
        return layout;
    }

    @RequiredUIAccess
    private void updateDirectoryEnabled() {
        if (myDirectoryBox != null) {
            myDirectoryBox.getComponent().setEnabled(!Boolean.TRUE.equals(myWholeProjectGroup.getValue()));
        }
    }

    private String getVcsId() {
        VcsDescriptor descriptor = myVcsBox.getValue();
        return descriptor == null || descriptor.isNone() ? "" : descriptor.getId();
    }

    @RequiredUIAccess
    private void updateVcsSettings() {
        myVcsSettings.removeAll();
        disposeVcsSettings();

        String vcsId = getVcsId();
        AbstractVcs vcs = vcsId.isEmpty() ? null : myVcsManager.findVcsByName(vcsId);
        UnnamedConfigurable configurable = vcs == null ? null : vcs.getRootConfigurable(myMapping);
        if (configurable == null) {
            return;
        }

        Disposable disposable = Disposable.newDisposable("VcsMappingDialogDescriptor");
        Disposer.register(myUIDisposable, disposable);
        myVcsDisposable = disposable;
        myVcsConfigurable = configurable;
        Component component = configurable.createUIComponent(disposable);
        if (component != null) {
            myVcsSettings.center(component);
        }
        configurable.reset();
    }

    @RequiredUIAccess
    private void disposeVcsSettings() {
        UnnamedConfigurable configurable = myVcsConfigurable;
        if (configurable != null) {
            myVcsConfigurable = null;
            configurable.disposeUIResources();
        }
        Disposable disposable = myVcsDisposable;
        if (disposable != null) {
            myVcsDisposable = null;
            Disposer.dispose(disposable);
        }
    }

    /**
     * Chooses the only system the directory looks like it is under, unless one is chosen already.
     */
    @RequiredUIAccess
    private void guessVcs(Path path) {
        if (!getVcsId().isEmpty()) {
            return;
        }

        CoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            () -> Coroutine
                .first(CodeExecution.<Object, @Nullable VcsDescriptor>apply(ignored -> findVcs(path)))
                .then(UIAction.<@Nullable VcsDescriptor, Object>apply(descriptor -> {
                    if (descriptor != null && getVcsId().isEmpty()) {
                        myVcsBox.setValue(descriptor);
                    }
                    return null;
                }))
        );
    }

    private @Nullable VcsDescriptor findVcs(Path path) {
        VirtualFile directory = VirtualFileManager.getInstance().refreshAndFindFileByNioPath(path);
        if (directory == null) {
            return null;
        }
        List<VcsDescriptor> found =
            myDescriptors.stream().filter(descriptor -> !descriptor.isNone() && descriptor.probablyUnderVcs(directory)).toList();
        return found.size() == 1 ? found.getFirst() : null;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        UnnamedConfigurable configurable = myVcsConfigurable;
        if (value != getOkValue() || configurable == null) {
            return true;
        }

        try {
            configurable.apply();
            return true;
        }
        catch (ConfigurationException e) {
            MessageBoxes.okError(VcsLocalize.directoryMappingInvalidOptions(e.getMessage())).showAsync(window);
            return false;
        }
    }

    VcsDirectoryMapping getMapping() {
        boolean wholeProject = Boolean.TRUE.equals(myWholeProjectGroup.getValue());
        String directory =
            wholeProject || myDirectoryBox == null ? "" : FileUtil.toSystemIndependentName(myDirectoryBox.getValue());
        return new VcsDirectoryMapping(directory, getVcsId(), myMapping.getRootSettings());
    }
}
