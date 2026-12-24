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
import consulo.codeEditor.CaretModel;
import consulo.codeEditor.Editor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.component.util.Iconable;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.util.IncorrectOperationException;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;

import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2007-12-24
 */
public abstract class SuppressIntentionAction implements Iconable, SyntheticIntentionAction {
  private LocalizeValue myText = LocalizeValue.empty();
  public static SuppressIntentionAction[] EMPTY_ARRAY = new SuppressIntentionAction[0];

  @Override
  public Image getIcon(int flags) {
    return null;
  }

  
  @Override
  public LocalizeValue getText() {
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
    return myText.get();
  }

  @Override
  @RequiredUIAccess
  public final void invoke(Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
    if (!file.getManager().isInProject(file)) return;
    PsiElement element = getElement(editor, file);
    if (element != null) {
      invoke(project, editor, element);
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
  public abstract void invoke(Project project, Editor editor, PsiElement element) throws IncorrectOperationException;

  @Override
  @RequiredReadAction
  public final boolean isAvailable(Project project, Editor editor, PsiFile file) {
    if (file == null) return false;
    PsiManager manager = file.getManager();
    if (!manager.isInProject(file)) return false;
    PsiElement element = getElement(editor, file);
    return element != null && isAvailable(project, editor, element);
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
  public abstract boolean isAvailable(Project project, Editor editor, PsiElement element);

  @RequiredReadAction
  private static @Nullable PsiElement getElement(Editor editor, PsiFile file) {
    CaretModel caretModel = editor.getCaretModel();
    int position = caretModel.getOffset();
    return file.findElementAt(position);
  }

  @Override
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
    // No preview is necessary for suppress action
    return IntentionPreviewInfo.EMPTY;
  }
}
