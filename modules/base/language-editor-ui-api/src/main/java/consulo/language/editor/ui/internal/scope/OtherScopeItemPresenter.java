// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.ui.internal.scope;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.scope.dialog.ModelScopeItemPresenter;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

@ExtensionImpl(id = "other_scope", order = "after vcs_scope")
public final class OtherScopeItemPresenter implements ModelScopeItemPresenter {

  @Override
  public int getScopeId() {
    return AnalysisScope.FILE;
  }

  
  @Override
  public LocalizeValue getButtonText(ModelScopeItem m) {
    OtherScopeItem model = (OtherScopeItem)m;
    return model.getShortenName();
  }

  @Override
  public boolean isApplicable(ModelScopeItem model) {
    return model instanceof OtherScopeItem;
  }

  @RequiredReadAction
  @Override
  public @Nullable ModelScopeItem tryCreate(Project project,
                                  AnalysisScope scope,
                                  @Nullable Module module,
                                  @Nullable PsiElement context) {
    return OtherScopeItem.tryCreate(scope);
  }
}