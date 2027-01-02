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

import consulo.language.editor.impl.inspection.GlobalInspectionContextBase;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionManager;
import consulo.language.editor.inspection.scheme.InspectionProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.inspection.scheme.LocalInspectionToolWrapper;
import consulo.language.editor.intention.HighPriorityAction;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.WriteExternalException;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;

/**
 * @author anna
 * @since 2006-02-21
 */
public class RunInspectionIntention implements LocalQuickFix, HighPriorityAction {
  private final String myShortName;

  public RunInspectionIntention(InspectionToolWrapper toolWrapper) {
    myShortName = toolWrapper.getShortName();
  }

  public RunInspectionIntention(HighlightDisplayKey key) {
    myShortName = key.toString();
  }

  
  @Override
  public LocalizeValue getName() {
    return InspectionLocalize.runInspectionOnFileIntentionText();
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    Project project = descriptor.getProject();
    PsiFile file = descriptor.getFile();
    return LocalInspectionToolWrapper.findTool2RunInBatch(project, file, myShortName) != null;
  }

  @Override
  @RequiredUIAccess
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    chooseScopeAndRun(project, descriptor.getFile());
  }

  @RequiredUIAccess
  public void chooseScopeAndRun(Project project, PsiFile file) {
    InspectionScopeChooser.chooseScope(project, file, scope -> rerunInspection(
      LocalInspectionToolWrapper.findTool2RunInBatch(project, file, myShortName),
      project,
      scope,
      file
    ));
  }

  public static void rerunInspection(
    InspectionToolWrapper toolWrapper,
    Project project,
    AnalysisScope scope,
    @Nullable PsiElement psiElement
  ) {
    GlobalInspectionContextBase inspectionContext = createContext(toolWrapper, project, psiElement);
    inspectionContext.doInspections(scope);
  }

  public static GlobalInspectionContextBase createContext(
    InspectionToolWrapper toolWrapper,
    Project project,
    @Nullable PsiElement psiElement
  ) {
    InspectionProfileImpl rootProfile =
      (InspectionProfileImpl)InspectionProfileManager.getInstance().getRootProfile();
    LinkedHashSet<InspectionToolWrapper> allWrappers = new LinkedHashSet<>();
    allWrappers.add(toolWrapper);
    rootProfile.collectDependentInspections(toolWrapper, allWrappers, project);
    InspectionToolWrapper[] toolWrappers = allWrappers.toArray(new InspectionToolWrapper[allWrappers.size()]);
    InspectionProfileImpl model =
      InspectionProfileImpl.createSimple(toolWrapper.getDisplayName().get(), project, toolWrappers);
    try {
      Element element = new Element("toCopy");
      for (InspectionToolWrapper wrapper : toolWrappers) {
        wrapper.writeExternal(element);
        InspectionToolWrapper tw = psiElement == null
          ? model.getInspectionTool(wrapper.getShortName(), project)
          : model.getInspectionTool(wrapper.getShortName(), psiElement);
        tw.readExternal(element);
      }
    }
    catch (WriteExternalException | InvalidDataException ignored) {
    }
    model.setEditable(toolWrapper.getDisplayName().get());
    GlobalInspectionContextBase inspectionContext = (GlobalInspectionContextBase)InspectionManager.getInstance(project).createNewGlobalContext();
    inspectionContext.setExternalProfile(model);
    return inspectionContext;
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }
}
