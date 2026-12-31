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
package consulo.ide.impl.idea.codeInspection.offlineViewer;

import consulo.ide.impl.idea.codeInspection.offline.OfflineProblemDescriptor;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.ide.impl.idea.codeInspection.ui.InspectionToolPresentation;
import consulo.ide.impl.idea.codeInspection.ui.RefElementNode;
import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2007-01-05
 */
public class OfflineRefElementNode extends RefElementNode {
  public OfflineRefElementNode(OfflineProblemDescriptor descriptor, InspectionToolPresentation presentation) {
    super(descriptor, presentation);
  }

  @Override
  public @Nullable RefEntity getElement() {
    Object userObject = getUserObject();
    if (userObject instanceof RefEntity) {
      return (RefEntity)userObject;
    }
    if (userObject == null) return null;
    RefEntity refElement = ((OfflineProblemDescriptor)userObject).getRefElement(myToolPresentation.getContext().getRefManager());
    setUserObject(refElement);
    return refElement;
  }

  public @Nullable OfflineProblemDescriptor getDescriptor() {
    Object userObject = getUserObject();
    if (userObject instanceof OfflineProblemDescriptor) {
      return (OfflineProblemDescriptor)userObject;
    }
    return null;
  }
}