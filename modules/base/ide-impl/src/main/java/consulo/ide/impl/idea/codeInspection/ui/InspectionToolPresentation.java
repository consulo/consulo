/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInspection.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.ide.impl.idea.codeInspection.ex.InspectionRVContentProvider;
import consulo.ide.impl.idea.codeInspection.ex.QuickFixAction;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.inspection.GlobalInspectionContextBase;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.HTMLComposerBase;
import consulo.language.editor.inspection.InspectionProblemSink;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.reference.RefModule;
import consulo.language.editor.intention.IntentionAction;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.status.FileStatus;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

public interface InspectionToolPresentation extends InspectionProblemSink {
  
  InspectionNode createToolNode(GlobalInspectionContextImpl globalInspectionContext,
                                InspectionNode node,
                                InspectionRVContentProvider provider,
                                InspectionTreeNode parentNode,
                                boolean showStructure);

  /**
   * The page of an element which this tool found, instead of its code.
   */
  @RequiredUIAccess
  default @Nullable Component getCustomPreviewPanel(RefElementNode node, InspectionResultsView view) {
    return null;
  }

  @RequiredReadAction
  @Nullable HighlightSeverity getSeverity(RefElement element);

  void updateContent();

  boolean hasReportedProblems();

  Map<String, Set<RefEntity>> getContent();

  Map<String, Set<RefEntity>> getOldContent();

  void ignoreCurrentElement(RefEntity refEntity);

  void amnesty(RefEntity refEntity);

  void cleanup();

  void finalCleanup();

  boolean isGraphNeeded();

  boolean isElementIgnored(RefEntity element);

  
  FileStatus getElementStatus(RefEntity element);

  
  Collection<RefEntity> getIgnoredRefElements();

  @Nullable IntentionAction findQuickFixes(CommonProblemDescriptor descriptor, String hint);

  
  HTMLComposerBase getComposer();

  void exportResults(Element parentNode, RefEntity refEntity);

  Set<RefModule> getModuleProblems();

  @Nullable QuickFixAction[] getQuickFixes(RefEntity[] refElements);

  
  Map<RefEntity, CommonProblemDescriptor[]> getProblemElements();

  
  Collection<CommonProblemDescriptor> getProblemDescriptors();

  
  FileStatus getProblemStatus(CommonProblemDescriptor descriptor);

  boolean isOldProblemsIncluded();

  @Nullable Map<RefEntity, CommonProblemDescriptor[]> getOldProblemElements();

  boolean isProblemResolved(RefEntity refEntity, CommonProblemDescriptor descriptor);

  void ignoreCurrentElementProblem(RefEntity refEntity, CommonProblemDescriptor descriptor);



  void ignoreProblem(CommonProblemDescriptor descriptor, QuickFix fix);

  
  GlobalInspectionContextBase getContext();

  void ignoreProblem(RefEntity refEntity, CommonProblemDescriptor problem, int idx);

  @Nullable QuickFixAction[] extractActiveFixes(RefEntity[] refElements, Map<RefEntity, Set<QuickFix>> actions);

  void exportResults(Element parentNode);
}
