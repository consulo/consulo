/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.inspection;

import consulo.application.Application;
import consulo.configurable.internal.ShowConfigurableService;
import consulo.language.editor.impl.internal.inspection.setting.ProjectInspectionToolsConfigurable;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.scheme.InspectionProfileManager;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

/**
 * @author anna
 * @since 2014-05-13
 */
public class EditCleanupProfileIntentionAction implements LocalQuickFix {
  public static final LocalizeValue CODE_CLEANUP_INSPECTIONS_DISPLAY_NAME = LocalizeValue.localizeTODO("Code Cleanup Inspections");

  public static final EditCleanupProfileIntentionAction INSTANCE = new EditCleanupProfileIntentionAction();

  private EditCleanupProfileIntentionAction() {
  }

  @Override
  
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Edit cleanup profile settings");
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    final InspectionProjectProfileManager profileManager = InspectionProjectProfileManager.getInstance(project);
    ProjectInspectionToolsConfigurable configurable = new ProjectInspectionToolsConfigurable(Application.get(), InspectionProfileManager.getInstance(), profileManager) {
      @Override
      protected boolean acceptTool(InspectionToolWrapper entry) {
        return super.acceptTool(entry) && entry.isCleanupTool();
      }

      @Override
      public LocalizeValue getDisplayName() {
        return CODE_CLEANUP_INSPECTIONS_DISPLAY_NAME;
      }
    };
    project.getApplication().getInstance(ShowConfigurableService.class).editConfigurable(project, configurable);
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }
}
