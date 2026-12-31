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
package consulo.execution.coverage.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

/**
 * @author VISTALL
 * @since 2026-12-31
 */
@ActionImpl(id = "ImportCoverage")
public class ExternalReportImportAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public ExternalReportImportAction() {
        super(
            ExecutionCoverageLocalize.actionImportcoverageText(),
            ExecutionCoverageLocalize.actionImportcoverageDescription(),
            PlatformIconGroup.actionsImport()
        );
    }

    @RequiredUIAccess
    @Override
    public void actionPerformed(AnActionEvent e) {
        ExternalReportImportManager.getInstance(e.getRequiredData(Project.KEY)).chooseAndOpenReports();
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(e.hasData(Project.KEY));
    }
}
