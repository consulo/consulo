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

package consulo.language.editor.structureView;

import consulo.fileEditor.FileEditor;
import consulo.fileEditor.structureView.StructureViewFactory;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.StructureViewWrapper;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * @author Eugene Belyaev
 */
public abstract class StructureViewFactoryEx extends StructureViewFactory {

  public abstract @Nullable StructureViewWrapper getStructureViewWrapper();

  public abstract Collection<StructureViewExtension> getAllExtensions(Class<? extends PsiElement> type);

  public abstract void setActiveAction(String name, boolean state);

  public abstract boolean isActionActive(String name);

  /**
   * @return changes whenever an action is turned on or off, so that what was built with the actions before is built again
   */
  public long getActiveActionsModificationCount() {
    return 0;
  }

  public static StructureViewFactoryEx getInstanceEx(Project project) {
    return (StructureViewFactoryEx)getInstance(project);
  }

  public abstract void runWhenInitialized(Runnable runnable);

  /**
   * Shows the structure of the file of the editor in a popup. Nothing is shown when the file has none.
   */
  @RequiredUIAccess
  public void showPopup(FileEditor fileEditor, String title) {
  }

  /**
   * Shows the structure in a popup.
   *
   * @param treeModel disposed with the popup
   */
  @RequiredUIAccess
  public void showPopup(FileEditor fileEditor, StructureViewModel treeModel, String title) {
  }
}