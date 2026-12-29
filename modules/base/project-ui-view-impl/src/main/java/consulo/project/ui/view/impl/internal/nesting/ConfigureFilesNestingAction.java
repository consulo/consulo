// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.project.ui.view.impl.internal.nesting;

import consulo.annotation.component.ActionImpl;
import consulo.project.Project;
import consulo.project.ui.view.ProjectView;
import consulo.project.ui.view.ProjectViewPane;
import consulo.project.ui.view.internal.ProjectViewSharedSettings;
import consulo.project.ui.view.localize.ProjectUIViewLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.ui.ex.dialog.DialogService;
import jakarta.inject.Inject;
import jakarta.inject.Provider;

@ActionImpl(id = "ProjectView.FileNesting")
public class ConfigureFilesNestingAction extends LegacyDumbAwareAction {
    private final Provider<ProjectViewSharedSettings> myProjectViewSharedSettings;

    @Inject
    public ConfigureFilesNestingAction(Provider<ProjectViewSharedSettings> projectViewSharedSettings) {
        super(ProjectUIViewLocalize.actionProjectviewFilenestingText(), ProjectUIViewLocalize.actionProjectviewFilenestingDescription());
        myProjectViewSharedSettings = projectViewSharedSettings;
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent event) {
        Project project = event.getData(Project.KEY);
        if (project == null) {
            return;
        }

        FileNestingDialogDescriptor descriptor = new FileNestingDialogDescriptor(
            Boolean.TRUE.equals(myProjectViewSharedSettings.get().getViewOption(ShowNestedProjectViewPaneOptionProvider.SHOW_NESTED_FILES_KEY)),
            ProjectViewFileNestingService.getInstance().getRules()
        );
        project.getApplication()
            .getInstance(DialogService.class)
            .build(project, descriptor)
            .showAsync()
            .whenComplete((value, error) -> {
                if (error == null) {
                    apply(project, descriptor);
                }
            });
    }

    @RequiredUIAccess
    private void apply(Project project, FileNestingDialogDescriptor descriptor) {
        boolean useRules = descriptor.isUseRules();
        if (useRules) {
            ProjectViewFileNestingService.getInstance().setRules(descriptor.getRules());
        }
        myProjectViewSharedSettings.get().setViewOption(ShowNestedProjectViewPaneOptionProvider.SHOW_NESTED_FILES_KEY, useRules);

        ProjectViewPane pane = ProjectView.getInstance(project).getCurrentProjectViewPane();
        if (pane != null) {
            pane.putUserData(ShowNestedProjectViewPaneOptionProvider.SHOW_NESTED_FILES_KEY, useRules);

            pane.updateFromRoot(true);
        }
    }
}
