/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.compiler.impl.internal.action;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.compiler.CompilerManager;
import consulo.compiler.CompilerRunner;
import consulo.compiler.action.CompileActionBase;
import consulo.compiler.localize.CompilerLocalize;
import consulo.component.extension.ExtensionPoint;
import consulo.dataContext.DataContext;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

// build button on the default touch bar, before the run configuration - as JavaActions.xml does it
@ActionImpl(
    id = "CompileDirty",
    parents = @ActionParentRef(
        value = @ActionRef(id = "TouchBarDefaultExecution"),
        anchor = ActionRefAnchor.BEFORE,
        relatedToAction = @ActionRef(id = "RunConfiguration")
    )
)
public class BuildProjectAction extends CompileActionBase {
    public BuildProjectAction() {
        super(CompilerLocalize.actionCompileDirtyText(), CompilerLocalize.actionCompileDirtyDescription(), PlatformIconGroup.actionsCompile());
    }

    @Override
    @RequiredUIAccess
    protected void doAction(DataContext dataContext, Project project) {
        CompilerManager.getInstance(project).make(null);
    }

    @RequiredReadAction
    @Override
    protected void updateInReadAction(AnActionEvent e) {
        super.updateInReadAction(e);

        Presentation presentation = e.getPresentation();
        if (!presentation.isEnabled()) {
            return;
        }

        Project project = e.getData(Project.KEY);
        presentation.setEnabled(project != null);

        if (project != null) {
            ExtensionPoint<CompilerRunner> point = project.getExtensionPoint(CompilerRunner.class);

            CompilerRunner.Result result = point.computeSafeIfAny(r ->
                r.checkAvailable(e.getDataContext()) instanceof CompilerRunner.YesResult yes ? yes : null
            );

            if (result instanceof CompilerRunner.YesResult yesResult) {
                presentation.setIcon(yesResult.buildIcon());
            }
            else {
                presentation.setIcon(PlatformIconGroup.actionsCompile());
            }
        }
        else {
            presentation.setIcon(PlatformIconGroup.actionsCompile());
        }
    }
}