// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.ui.internal.scope;

import consulo.localize.LocalizeValue;
import consulo.annotation.component.ExtensionImpl;
import consulo.content.scope.ScopeDescriptor;
import consulo.disposer.Disposable;
import consulo.find.ui.ScopeChooserBox;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.scope.dialog.ModelScopeItemPresenter;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.psi.PsiElement;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.RadioButton;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

@ExtensionImpl(id = "custom_scope", order = "after other_scope")
public final class CustomScopeItemPresenter implements ModelScopeItemPresenter {

  @Override
  public int getScopeId() {
    return AnalysisScope.CUSTOM;
  }

  
  @Override
  public LocalizeValue getButtonText(ModelScopeItem model) {
    return AnalysisScopeLocalize.scopeOptionCustom();
  }

  @RequiredUIAccess
  @Override
  public Component getAdditionalComponents(RadioButton button, ModelScopeItem m, Disposable dialogDisposable) {
    CustomScopeItem model = (CustomScopeItem)m;
    int options = ScopeChooserBox.OPT_SEARCH_RESULTS | ScopeChooserBox.OPT_USAGE_VIEW;
    if (model.getSearchInLibFlag()) {
      options |= ScopeChooserBox.OPT_LIBRARIES;
    }
    ScopeChooserBox scopeBox = new ScopeChooserBox(model.getProject(), options, model.getPreselectedCustomScope(), dialogDisposable);
    ComboBox<ScopeDescriptor> component = scopeBox.getComponent();
    component.setEnabled(button.getValueOrError());
    model.setSearchScopeSupplier(scopeBox::getSelectedScope);
    button.addValueListener(e -> component.setEnabled(button.getValueOrError()));

    return component;
  }

  @Override
  public boolean isApplicable(ModelScopeItem model) {
    return model instanceof CustomScopeItem;
  }

  @Override
  public @Nullable ModelScopeItem tryCreate(Project project,
                                  AnalysisScope scope,
                                  @Nullable Module module,
                                  @Nullable PsiElement context) {
    return new CustomScopeItem(project, context);
  }
}