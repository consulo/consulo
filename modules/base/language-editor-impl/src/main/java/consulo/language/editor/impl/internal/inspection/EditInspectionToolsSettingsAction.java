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
package consulo.language.editor.impl.internal.inspection;

import consulo.application.AllIcons;
import consulo.component.util.Iconable;
import consulo.configurable.internal.ShowConfigurableService;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.impl.internal.inspection.setting.ProjectInspectionToolsConfigurable;
import consulo.language.editor.inspection.LocalInspectionTool;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.intention.HighPriorityAction;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import java.util.concurrent.CompletableFuture;


/**
 * @author anna
 * @since 2005-02-07
 */
public class EditInspectionToolsSettingsAction implements LocalQuickFix, Iconable, HighPriorityAction {
  private final String myShortName;

  public EditInspectionToolsSettingsAction(LocalInspectionTool tool) {
    myShortName = tool.getShortName();
  }

  public EditInspectionToolsSettingsAction(HighlightDisplayKey key) {
    myShortName = key.toString();
  }

  @Override
  
  public LocalizeValue getName() {
    return InspectionLocalize.editOptionsOfReporterInspectionText();
  }

  @Override
  @RequiredUIAccess
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    InspectionProjectProfileManager projectProfileManager = InspectionProjectProfileManager.getInstance(file.getProject());
    InspectionProfile inspectionProfile = projectProfileManager.getInspectionProfile();
    editToolSettings(project,
                     inspectionProfile, true,
                     myShortName);
  }

  @RequiredUIAccess
  public CompletableFuture<?> editToolSettings(Project project,
                                            InspectionProfileImpl inspectionProfile,
                                            boolean canChooseDifferentProfiles) {
    return editToolSettings(project,
                            inspectionProfile,
                            canChooseDifferentProfiles,
                            myShortName);
  }

  @RequiredUIAccess
  public static CompletableFuture<?> editToolSettings(Project project,
                                                   InspectionProfile inspectionProfile,
                                                   boolean canChooseDifferentProfile,
                                                   String selectedToolShortName) {
    return project.getApplication().getInstance(ShowConfigurableService.class).showAndSelect(project, ProjectInspectionToolsConfigurable.class, errorsConfigurable -> {
      errorsConfigurable.selectProfile(inspectionProfile);

      errorsConfigurable.selectInspectionTool(selectedToolShortName);
    });
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }

  @Override
  public Image getIcon(int flags) {
    return AllIcons.General.Settings;
  }
}
