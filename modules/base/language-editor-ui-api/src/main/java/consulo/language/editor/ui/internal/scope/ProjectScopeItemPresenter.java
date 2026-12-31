// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.ui.internal.scope;

import consulo.localize.LocalizeValue;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.scope.dialog.ModelScopeItemPresenter;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.psi.PsiElement;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.RadioButton;
import org.jspecify.annotations.Nullable;

@ExtensionImpl(id = "project_scope", order = "first")
public final class ProjectScopeItemPresenter implements ModelScopeItemPresenter {
  @Override
  public int getScopeId() {
    return AnalysisScope.PROJECT;
  }

  @Override
  
  public LocalizeValue getButtonText(ModelScopeItem m) {
    return AnalysisScopeLocalize.scopeOptionWholeProject();
  }

  @Override
  public boolean isApplicable(ModelScopeItem model) {
    return model instanceof ProjectScopeItem;
  }

  @Override
  public ModelScopeItem tryCreate(Project project,
                                           AnalysisScope scope,
                                           @Nullable Module module,
                                           @Nullable PsiElement context) {
    return new ProjectScopeItem(project);
  }
}