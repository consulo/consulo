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

import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.ui.image.Image;


/**
 * @author max
 */
public class InspectionNode extends InspectionTreeNode {
  public InspectionNode(InspectionToolWrapper toolWrapper) {
    super(toolWrapper);
  }

  @Override
  public String toString() {
    return getToolWrapper().getDisplayName().get();
  }

  
  public InspectionToolWrapper getToolWrapper() {
    return (InspectionToolWrapper)getUserObject();
  }

  @Override
  public Image getIcon() {
    return null;
  }

  @Override
  public int getProblemCount() {
    int sum = 0;
    for (InspectionTreeNode child : getChildren()) {
      if (child instanceof InspectionNode) continue;
      sum += child.getProblemCount();
    }
    return sum;
  }
}
