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
package consulo.fileEditor.structureView;

import consulo.disposer.Disposable;
import consulo.fileEditor.FileEditor;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Defines the implementation of a custom structure view or file structure popup component.
 * The structure view is linked to a file editor and displays the structure of the file
 * contained in that editor.
 *
 * @see StructureViewBuilder#createStructureView(StructureViewFactory, FileEditor, Project)
 * @see TreeBasedStructureViewBuilder
 */
public interface StructureView extends Disposable {
  Key<StructureView> KEY = Key.create(StructureView.class);

  /**
   * Returns the editor whose structure is displayed in the structure view.
   *
   * @return the editor linked to the structure view.
   */
  FileEditor getFileEditor();

  /**
   * Selects the element which corresponds to the current cursor position in the editor
   * linked to the structure view.
   *
   * @param requestFocus if true, the structure view component also grabs the focus.
   */
  // TODO: drop return value?
  boolean navigateToSelectedElement(boolean requestFocus);

  /**
   * @return the component representing the structure view, or null when there is nothing to show
   */
  @Nullable Component getUIComponent();

  // TODO: remove from OpenAPI?
  void centerSelectedRow();

  /**
   * Restores the state of the structure view (the expanded and selected elements)
   * from the user data of the file editor to which it is linked.
   *
   * @see FileEditor#getUserData(Key)
   */
  void restoreState();

  /**
   * Stores the state of the structure view (the expanded and selected elements)
   * in the user data of the file editor to which it is linked.
   *
   * @see FileEditor#putUserData(Key, Object)
   */
  void storeState();

  default void disableStoreState() {
  }

  
  StructureViewModel getTreeModel();

  /**
   * Turns on or off a sorter, a grouper, a filter or a node provider of the model, and builds the structure again.
   *
   * @param name the name of the action
   */
  @RequiredUIAccess
  default void setActionActive(String name, boolean state) {
  }

  /**
   * @return the value of the selected element of the structure, null when none or several are
   * @see StructureViewTreeElement#getValue()
   */
  @RequiredUIAccess
  default @Nullable Object getSelectedValue() {
    return null;
  }

  /**
   * Selects the element with the value, once the structure is built as far as it.
   *
   * @return whether there is such an element
   */
  @RequiredUIAccess
  default CompletableFuture<Boolean> select(Object value, boolean requestFocus) {
    return CompletableFuture.completedFuture(false);
  }

  /**
   * The listener is called on the ui thread, and is removed with the view.
   */
  @RequiredUIAccess
  default void addSelectionListener(Runnable listener) {
  }
}
