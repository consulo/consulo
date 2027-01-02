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
package consulo.language.editor.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.component.util.Iconable;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;

import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2007-12-24
 */
public abstract class SuppressIntentionAction implements LocalQuickFix, Iconable {
  private LocalizeValue myText = LocalizeValue.empty();
  public static SuppressIntentionAction[] EMPTY_ARRAY = new SuppressIntentionAction[0];

  @Override
  public Image getIcon(int flags) {
    return null;
  }

  
  @Override
  public LocalizeValue getName() {
    return myText;
  }

  protected void setText(LocalizeValue text) {
    myText = text;
  }

  @Override
  public boolean startInWriteAction() {
    return true;
  }

  @Override
  public String toString() {
    return getName().get();
  }

  @Override
  @RequiredUIAccess
  public final void applyFix(Project project, ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    if (!file.getManager().isInProject(file)) {
      return;
    }
    PsiElement element = descriptor.getPsiElement();
    if (element != null) {
      invoke(project, descriptor.getEditor(), element);
    }
  }

  /**
   * Invokes intention action for the element under caret.
   *
   * @param project the project in which the file is opened.
   * @param editor  the editor for the file.
   * @param element the element under cursor.
   * @throws IncorrectOperationException
   *
   */
  public abstract void invoke(Project project, @Nullable Editor editor, PsiElement element) throws IncorrectOperationException;

  @Override
  @RequiredReadAction
  public final boolean isAvailable(ProblemDescriptor descriptor) {
    PsiFile file = descriptor.getFile();
    if (!file.getManager().isInProject(file)) {
      return false;
    }
    PsiElement element = descriptor.getPsiElement();
    return element != null && isAvailable(descriptor.getProject(), descriptor.getEditor(), element);
  }

  /**
   * Checks whether this intention is available at a caret offset in file.
   * If this method returns true, a light bulb for this intention is shown.
   *
   * @param project the project in which the availability is checked.
   * @param editor  the editor in which the intention will be invoked.
   * @param element the element under caret.
   * @return true if the intention is available, false otherwise.
   */
  public abstract boolean isAvailable(Project project, @Nullable Editor editor, PsiElement element);

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    // No preview is necessary for suppress action
    return IntentionPreviewInfo.EMPTY;
  }
}
