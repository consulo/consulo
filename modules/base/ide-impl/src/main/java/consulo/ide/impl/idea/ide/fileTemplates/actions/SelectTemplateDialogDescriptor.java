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
package consulo.ide.impl.idea.ide.fileTemplates.actions;

import consulo.annotation.access.RequiredReadAction;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.FileTemplateUtil;
import consulo.fileTemplate.impl.internal.FileTemplateImplUtil;
import consulo.fileTemplate.impl.internal.setting.AllFileTemplatesConfigurable;
import consulo.ide.localize.IdeLocalize;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.ide.util.BackgroundRead;
import consulo.language.psi.PsiDirectory;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.ButtonStyle;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

/**
 * The templates a file can be created from in a directory.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class SelectTemplateDialogDescriptor extends DialogDescriptor {
    private final Project myProject;
    private final PsiDirectory myDirectory;
    private final MutableFlatDataModel<FileTemplate> myTemplates;
    private final ComboBox<FileTemplate> myTemplateBox;

    private boolean myDisposed;

    @RequiredUIAccess
    private SelectTemplateDialogDescriptor(Project project, PsiDirectory directory, List<FileTemplate> templates) {
        super(IdeLocalize.titleSelectTemplate());
        myProject = project;
        myDirectory = directory;
        myTemplates = FlatDataModel.of(templates);
        myTemplateBox = ComboBox.create(myTemplates);
        myTemplateBox.setRenderer((presentation, item) -> {
            FileTemplate template = item.getValue();
            if (template != null) {
                presentation.withIcon(FileTemplateUtil.getIcon(template));
                presentation.append(template.getName());
            }
        });
        myTemplateBox.setValue(templates.isEmpty() ? null : templates.getFirst(), false);
        myTemplateBox.addValueListener(event -> updateOkButtonState());

        Button editButton = Button.create(LocalizeValue.empty(), event -> editTemplates());
        editButton.setIcon(PlatformIconGroup.actionsEdit());
        editButton.addStyle(ButtonStyle.INPLACE);
        editButton.setToolTipText(IdeLocalize.actionEditFileTemplates());
        myTemplateBox.setSuffixComponent(editButton);
    }

    /**
     * @return completed on the UI thread, exceptionally when the user has cancelled the dialog
     */
    @RequiredUIAccess
    static CompletableFuture<FileTemplate> selectAsync(Project project, PsiDirectory directory) {
        return BackgroundRead.compute(project, () -> findTemplates(project, directory))
            .thenCompose(templates -> show(project, new SelectTemplateDialogDescriptor(project, directory, templates)));
    }

    @RequiredUIAccess
    private static CompletableFuture<FileTemplate> show(Project project, SelectTemplateDialogDescriptor descriptor) {
        return project.getApplication().getInstance(DialogService.class).build(project, descriptor).showAsync()
            // every frontend rejects a cancelled dialog in its own way
            .exceptionallyCompose(error -> CompletableFuture.failedFuture(new CancellationException()))
            .thenApply(value -> descriptor.myTemplateBox.getValueOrError());
    }

    @RequiredReadAction
    private static List<FileTemplate> findTemplates(Project project, PsiDirectory directory) {
        PsiDirectory[] directories = {directory};
        List<FileTemplate> templates = new ArrayList<>();
        for (FileTemplate template : FileTemplateManager.getInstance(project).getAllTemplates()) {
            if (FileTemplateImplUtil.canCreateFromTemplate(directories, template)) {
                templates.add(template);
            }
        }
        return templates;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(35, 9);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        Disposer.register(uiDisposable, () -> myDisposed = true);
        return FormBuilder.create().addLabeled(IdeLocalize.labelName(), myTemplateBox).build();
    }

    @RequiredUIAccess
    @Override
    public Component getPreferredFocusedComponent() {
        return myTemplateBox;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myTemplateBox.getValue() != null;
    }

    @RequiredUIAccess
    private void editTemplates() {
        // the templates are read again also after a cancel, there is an apply button in the settings
        ShowSettingsUtil.getInstance()
            .showAndSelect(myProject, AllFileTemplatesConfigurable.class)
            .whenCompleteAsync((ignored, error) -> reload(), UIAccess.current());
    }

    @RequiredUIAccess
    private void reload() {
        if (myDisposed) {
            return;
        }

        BackgroundRead.compute(myProject, () -> findTemplates(myProject, myDirectory)).thenAccept(templates -> {
            if (myDisposed) {
                return;
            }

            FileTemplate selected = findSame(templates, myTemplateBox.getValue());
            myTemplates.replaceAll(templates);
            myTemplateBox.setValue(selected, false);
            updateOkButtonState();
        });
    }

    /**
     * An edited template is another object.
     */
    private static @Nullable FileTemplate findSame(List<FileTemplate> templates, @Nullable FileTemplate selected) {
        if (selected != null) {
            for (FileTemplate template : templates) {
                if (template.getName().equals(selected.getName()) && template.getExtension().equals(selected.getExtension())) {
                    return template;
                }
            }
        }
        return templates.isEmpty() ? null : templates.getFirst();
    }
}
