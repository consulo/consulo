// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal.language;

import consulo.localize.LocalizeValue;
import consulo.annotation.component.ExtensionImpl;
import consulo.disposer.Disposable;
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
import consulo.ui.model.FlatDataModel;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.change.LocalChangeList;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

@ExtensionImpl(id = "vcs_scope", order = "after module_scope")
public class VcsScopeItemPresenter implements ModelScopeItemPresenter {
  /**
   * @param changeList {@code null} for the changes of every change list
   */
  private record ChangeListChoice(@Nullable LocalChangeList changeList) {
  }

  @Override
  public int getScopeId() {
    return AnalysisScope.UNCOMMITTED_FILES;
  }

  
  @Override
  public LocalizeValue getButtonText(ModelScopeItem m) {
    return AnalysisScopeLocalize.scopeOptionUncommittedFiles();
  }

  @RequiredUIAccess
  @Override
  public @Nullable Component getAdditionalComponents(RadioButton button, ModelScopeItem m, Disposable dialogDisposable) {
    VcsScopeItem model = (VcsScopeItem)m;
    List<LocalChangeList> changeLists = model.getChangeLists();
    if (changeLists == null) {
      return null;
    }

    List<ChangeListChoice> choices = new ArrayList<>();
    choices.add(new ChangeListChoice(null));
    for (LocalChangeList changeList : changeLists) {
      choices.add(new ChangeListChoice(changeList));
    }

    ComboBox<ChangeListChoice> comboBox = ComboBox.create(FlatDataModel.of(choices));
    comboBox.setRenderer((presentation, item) -> {
      ChangeListChoice choice = item.getValue();
      if (choice != null) {
        LocalChangeList changeList = choice.changeList();
        if (changeList == null) {
          presentation.append(AnalysisScopeLocalize.scopeOptionUncommittedFilesAllChangelistsChoice());
        }
        else {
          presentation.append(StringUtil.trimLog(changeList.getName(), 50));
        }
      }
    });
    comboBox.addValueListener(e -> {
      ChangeListChoice choice = comboBox.getValue();
      model.setSelectedChangeList(choice == null ? null : choice.changeList());
    });
    comboBox.selectFirst();
    comboBox.setEnabled(button.getValueOrError());
    button.addValueListener(e -> comboBox.setEnabled(button.getValueOrError()));

    return comboBox;
  }

  @Override
  public boolean isApplicable(ModelScopeItem model) {
    return model instanceof VcsScopeItem;
  }

  @Override
  public @Nullable ModelScopeItem tryCreate(Project project,
                                            AnalysisScope scope,
                                            @Nullable Module module,
                                            @Nullable PsiElement context) {
    return VcsScopeItem.createIfHasVCS(project);
  }
}