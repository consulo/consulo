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
package consulo.ide.impl.idea.codeInspection.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefDirectory;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.ui.image.Image;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * @author max
 */
public class RefElementNode extends InspectionTreeNode {
  private boolean myHasDescriptorsUnder = false;
  private CommonProblemDescriptor mySingleDescriptor = null;
  protected final InspectionToolPresentation myToolPresentation;
  private final Image myIcon;

  public RefElementNode(Object userObject, InspectionToolPresentation presentation) {
    super(userObject);
    myToolPresentation = presentation;
    myIcon = userObject instanceof RefEntity ? ((RefEntity)userObject).getIcon(false) : null;
  }

  public RefElementNode(RefElement element, InspectionToolPresentation presentation) {
    this((Object)element, presentation);
  }

  public boolean hasDescriptorsUnder() {
    return myHasDescriptorsUnder;
  }

  public @Nullable RefEntity getElement() {
    return (RefEntity)getUserObject();
  }

  @Override
  public @Nullable Image getIcon() {
    return myIcon;
  }

  @Override
  public int getProblemCount() {
    return Math.max(1, super.getProblemCount());
  }

  @Override
  public String toString() {
    RefEntity element = getElement();
    if (element == null || !element.isValid()) {
      return InspectionLocalize.inspectionReferenceInvalid().get();
    }
    return element.getRefManager().getRefinedElement(element).getQualifiedName();
  }

  @Override
  public boolean isValid() {
    RefEntity refEntity = getElement();
    return refEntity != null && refEntity.isValid();
  }

  @Override
  public boolean isResolved() {
    return myToolPresentation.isElementIgnored(getElement());
  }

  @Override
  public void ignoreElement() {
    myToolPresentation.ignoreCurrentElement(getElement());
    super.ignoreElement();
  }

  @Override
  public void amnesty() {
    myToolPresentation.amnesty(getElement());
    super.amnesty();
  }

  @Override
  public FileStatus getNodeStatus() {
    return  myToolPresentation.getElementStatus(getElement());
  }

  @Override
  public void add(InspectionTreeNode newChild) {
    super.add(newChild);
    if (newChild instanceof ProblemDescriptionNode) {
      myHasDescriptorsUnder = true;
    }
  }

  public void setProblem(CommonProblemDescriptor descriptor) {
    mySingleDescriptor = descriptor;
  }

  public CommonProblemDescriptor getProblem() {
    return mySingleDescriptor;
  }

  @RequiredReadAction
  @Override
  protected void collectProblemLevels(Map<HighlightDisplayLevel, Integer> levels) {
    if (!isLeaf()) {
      super.collectProblemLevels(levels);
    }
    else if (!isResolved() && getElement() instanceof RefElement element && element.isValid()) {
      HighlightSeverity severity = myToolPresentation.getSeverity(element);
      levels.merge(severity == null ? HighlightDisplayLevel.WARNING : HighlightDisplayLevel.find(severity), 1, Integer::sum);
    }
  }

  @RequiredReadAction
  @Override
  public @Nullable RefEntity getContainingFileLocalEntity() {
    RefEntity element = getElement();
    return element instanceof RefElement && !(element instanceof RefDirectory) ? element : super.getContainingFileLocalEntity();
  }
}
