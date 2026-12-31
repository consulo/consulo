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
package consulo.ide.impl.idea.packageDependencies.actions;

import consulo.annotation.component.ActionImpl;
import consulo.content.scope.SearchScope;
import consulo.disposer.Disposable;
import consulo.find.ui.ScopeChooserBox;
import consulo.language.editor.impl.action.BaseAnalysisAction;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2005-01-16
 */
@ActionImpl(id = "ShowBackwardPackageDeps")
public class BackwardDependenciesAction extends BaseAnalysisAction {
    private @Nullable ScopeChooserBox myScopeBox;

    public BackwardDependenciesAction() {
        super(
            ActionLocalize.actionShowbackwardpackagedepsText(),
            ActionLocalize.actionShowbackwardpackagedepsDescription(),
            AnalysisScopeLocalize.actionBackwardDependencyAnalysis(),
            AnalysisScopeLocalize.actionAnalysisNoun()
        );
    }

    @Override
    @RequiredUIAccess
    protected void analyze(Project project, AnalysisScope scope) {
        scope.setSearchInLibraries(true); //find library usages in project
        SearchScope selectedScope = myScopeBox == null ? null : myScopeBox.getSelectedScope();
        myScopeBox = null;
        new BackwardDependenciesHandler(
            project,
            scope,
            selectedScope != null ? new AnalysisScope(selectedScope, project) : new AnalysisScope(project)
        ).analyze();
    }

    @Override
    protected boolean acceptNonProjectDirectories() {
        return true;
    }

    @Override
    @RequiredUIAccess
    protected void canceled() {
        super.canceled();
        myScopeBox = null;
    }

    @RequiredUIAccess
    @Override
    protected void extendMainLayout(BaseAnalysisActionDialog dialog, VerticalLayout layout, Project project, Disposable uiDisposable) {
        DockLayout dockLayout = DockLayout.create();
        dockLayout.left(Label.create(LocalizeValue.localizeTODO("Scope to Analyze Usages in ")));

        int options = ScopeChooserBox.OPT_SEARCH_RESULTS | ScopeChooserBox.OPT_FROM_SELECTION | ScopeChooserBox.OPT_USAGE_VIEW;
        myScopeBox = new ScopeChooserBox(project, options, null, uiDisposable);

        dockLayout.center(myScopeBox.getComponent());
        layout.add(dockLayout);
    }
}
