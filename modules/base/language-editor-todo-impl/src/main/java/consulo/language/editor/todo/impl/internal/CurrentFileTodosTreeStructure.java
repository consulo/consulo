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

package consulo.language.editor.todo.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.todo.impl.internal.node.SingleFileToDoNode;
import consulo.language.editor.todo.impl.internal.node.ToDoRootNode;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.tree.NodeDescriptor;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

public final class CurrentFileTodosTreeStructure extends TodoTreeStructure {
  /**
   * Current file for which the structure is built. If {@code myFile} is {@code null}
   * then the structure is empty (contains only root node).
   */
  private volatile @Nullable VirtualFile myFile;

  public CurrentFileTodosTreeStructure(Project project) {
    super(project);
  }

  /**
   * The root node depends on whether the file has any items now.
   */
  @RequiredReadAction
  @Override
  protected void validateCache() {
    myRootElement = createRootElement();
  }

  @Nullable VirtualFile getFile() {
    return myFile;
  }

  /**
   * Sets {@code file} for which the structure is built. Alter this method is invoked caches should
   * be validated.
   */
  void setFile(@Nullable VirtualFile file) {
    myFile = file;
  }

  @Override
  public boolean accept(PsiFile psiFile) {
    if (!psiFile.isValid() || !psiFile.getVirtualFile().equals(myFile)) {
      return false;
    }
    return (myTodoFilter != null && myTodoFilter.accept(mySearchHelper, psiFile)) || (myTodoFilter == null && mySearchHelper.getTodoItemsCount(psiFile) > 0);
  }

  @Override
  boolean isAutoExpandNode(NodeDescriptor descriptor) {
    Object element = descriptor.getElement();
    if (element instanceof AbstractTreeNode) {
      element = ((AbstractTreeNode)element).getValue();
    }
    if (element instanceof PsiFile psiFile && psiFile.getVirtualFile().equals(myFile)) {
      return true;
    }
    else {
      return element == getRootElement() || element == mySummaryElement;
    }
  }

  @Override
  public boolean getIsPackagesShown() {
    return myArePackagesShown;
  }

  @RequiredReadAction
  @Override
  protected AbstractTreeNode createRootElement() {
    VirtualFile file = myFile;
    PsiFile psiFile = file == null || !file.isValid() ? null : PsiManager.getInstance(myProject).findFile(file);
    if (psiFile == null || !accept(psiFile)) {
      return new ToDoRootNode(myProject, new Object(), myBuilder, mySummaryElement);
    }
    else {
      return new SingleFileToDoNode(myProject, psiFile, myBuilder);
    }
  }
}
