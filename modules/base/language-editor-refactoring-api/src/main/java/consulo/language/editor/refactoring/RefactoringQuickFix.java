/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.editor.refactoring;

import consulo.annotation.access.RequiredReadAction;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.action.PreviewableRefactoringActionHandler;
import consulo.language.editor.refactoring.action.RefactoringActionHandler;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.project.Project;

import java.util.function.Consumer;

/**
 * @author Bas Leijdekkers
 */
public interface RefactoringQuickFix extends LocalQuickFix {

  @Override
  default boolean startInWriteAction() {
    return false;
  }

  @Override
  @RequiredReadAction
  default IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    RefactoringActionHandler handler = getHandler();
    if (handler instanceof PreviewableRefactoringActionHandler previewableHandler) {
      PsiElement element = getElementToRefactor(previewDescriptor.getPsiElement());
      return previewableHandler.generatePreview(project, element);
    }
    return IntentionPreviewInfo.EMPTY;
  }

  /**
   * Usually a call to consulo.ide.impl.idea.refactoring.RefactoringActionHandlerFactory or a language specific factory like
   * consulo.ide.impl.idea.refactoring.JavaRefactoringActionHandlerFactory.
   */
  RefactoringActionHandler getHandler();

  default PsiElement getElementToRefactor(PsiElement element) {
    PsiElement parent = element.getParent();
    return (parent instanceof PsiNamedElement) ? parent : element;
  }

  default void doFix(PsiElement element) {
    PsiElement elementToRefactor = getElementToRefactor(element);
    if (elementToRefactor == null) {
      return;
    }
    Consumer<DataContext> consumer = dataContext -> {
      dataContext = enhanceDataContext(dataContext);
      RefactoringActionHandler handler = getHandler();
      handler.invoke(element.getProject(), new PsiElement[]{elementToRefactor}, dataContext);
    };
    DataManager.getInstance().getDataContextFromFocus().doWhenDone(consumer);
  }

  @Override
  default void applyFix(Project project, ProblemDescriptor descriptor) {
    doFix(descriptor.getPsiElement());
  }

  /**
   * @see consulo.ide.impl.idea.openapi.actionSystem.impl.SimpleDataContext
   */
  default DataContext enhanceDataContext(DataContext context) {
    return context;
  }
}
