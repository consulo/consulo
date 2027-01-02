// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.codeInsight.intention.impl;

import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.editor.impl.internal.intention.AbstractEditIntentionSettingsAction;
import consulo.language.editor.impl.internal.intention.setting.IntentionSettingsConfigurable;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.HighPriorityAction;
import consulo.language.editor.intention.IntentionTool;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

public class EditIntentionSettingsAction extends AbstractEditIntentionSettingsAction implements HighPriorityAction {
  public EditIntentionSettingsAction(IntentionTool tool) {
    super(tool);
  }

  
  @Override
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Edit intention settings");
  }

  @Override
  @RequiredUIAccess
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    ShowSettingsUtil.getInstance().showAndSelect(project, IntentionSettingsConfigurable.class, configurable -> {
      configurable.selectIntention(myTool);
    });
  }
}
