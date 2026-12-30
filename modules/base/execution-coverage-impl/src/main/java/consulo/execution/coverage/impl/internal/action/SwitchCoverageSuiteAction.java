package consulo.execution.coverage.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.impl.internal.CoverageDataManagerImpl;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyAnAction;
import consulo.ui.ex.dialog.DialogService;

/**
 * @author ven
 */
@ActionImpl(id = "SwitchCoverage")
public class SwitchCoverageSuiteAction extends LegacyAnAction {
    public SwitchCoverageSuiteAction() {
        super(ExecutionCoverageLocalize.actionSwitchCoverageText(), ExecutionCoverageLocalize.actionSwitchCoverageDescription());
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        CoverageDataManagerImpl coverageManager = (CoverageDataManagerImpl) CoverageDataManager.getInstance(project);
        project.getApplication().getInstance(DialogService.class)
            .build(project, new CoverageSuiteChooserDialogDescriptor(project, coverageManager))
            .showAsync();
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(e.hasData(Project.KEY));
    }
}
