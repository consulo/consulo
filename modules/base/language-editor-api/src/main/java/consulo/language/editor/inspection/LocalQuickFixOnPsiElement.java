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
package consulo.language.editor.inspection;

import consulo.annotation.access.RequiredReadAction;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * While it implements Cloneable, this is just a technical thing to implement
 * {@link #getFileModifierForPreview(PsiFile)} default implementation.
 * Calling {@link #clone()} is useless and will result in {@link CloneNotSupportedException}.
 */
public abstract class LocalQuickFixOnPsiElement implements LocalQuickFix, Cloneable {
  protected static final Logger LOG = Logger.getInstance(LocalQuickFixOnPsiElement.class);
  // assigned in the constructor, and once more in the copy made by getFileModifierForPreview
  @SafeFieldForPreview // not actually safe but will be properly patched in getFileModifierForPreview
  protected SmartPsiElementPointer<PsiElement> myStartElement;
  @SafeFieldForPreview // not actually safe but will be properly patched in getFileModifierForPreview
  protected SmartPsiElementPointer<PsiElement> myEndElement;

  protected LocalQuickFixOnPsiElement(PsiElement element) {
    this(element, element);
  }

  public LocalQuickFixOnPsiElement(PsiElement startElement, PsiElement endElement) {
    if (startElement == null || endElement == null) {
      myStartElement = myEndElement = null;
      return;
    }
    LOG.assertTrue(startElement.isValid());
    PsiFile startContainingFile = startElement.getContainingFile();
    PsiFile endContainingFile = startElement == endElement ? startContainingFile : endElement.getContainingFile();
    if (startElement != endElement) {
      LOG.assertTrue(endElement.isValid());
      LOG.assertTrue(startContainingFile == endContainingFile, "Both elements must be from the same file");
    }
    Project project = startContainingFile == null ? startElement.getProject() : startContainingFile.getProject(); // containingFile can be null for a directory
    myStartElement = SmartPointerManager.getInstance(project).createSmartPsiElementPointer(startElement, startContainingFile);
    myEndElement = endElement == startElement ? null : SmartPointerManager.getInstance(project).createSmartPsiElementPointer(endElement, endContainingFile);
  }

  
  @Override
  public final LocalizeValue getName() {
    return getText();
  }

  public boolean isAvailable(Project project,
                             PsiFile file,
                             PsiElement startElement,
                             PsiElement endElement) {
    return true;
  }

  @Override
  @RequiredReadAction
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return isAvailable();
  }

  @RequiredReadAction
  public boolean isAvailable() {
    if (myStartElement == null) return false;
    PsiElement startElement = myStartElement.getElement();
    PsiElement endElement = myEndElement == null ? startElement : myEndElement.getElement();
    PsiFile file = myStartElement.getContainingFile();
    Project project = myStartElement.getProject();
    return startElement != null &&
           endElement != null &&
           startElement.isValid() &&
           (endElement == startElement || endElement.isValid()) &&
           file != null &&
           isAvailable(project, file, startElement, endElement);
  }

  public PsiElement getStartElement() {
    return myStartElement == null ? null : myStartElement.getElement();
  }

  public PsiElement getEndElement() {
    return myEndElement == null ? null : myEndElement.getElement();
  }

  
  public abstract LocalizeValue getText();

  @Override
  public final void applyFix(Project project, ProblemDescriptor descriptor) {
    applyFix();
  }

  public void applyFix() {
    if (myStartElement == null) return;
    PsiElement startElement = myStartElement.getElement();
    PsiElement endElement = myEndElement == null ? startElement : myEndElement.getElement();
    if (startElement == null || endElement == null) return;
    PsiFile file = startElement.getContainingFile();
    if (file == null) return;
    invoke(file.getProject(), file, startElement, endElement);
  }

  public abstract void invoke(Project project,
                              PsiFile file,
                              PsiElement startElement,
                              PsiElement endElement);

  /**
   * {@inheritDoc}
   * <p>
   * This implementation clones current intention replacing {@link #myStartElement} and
   * {@link #myEndElement} field values with the pointers to the corresponding elements
   * in the target file. It returns null if subclass has potentially unsafe fields not
   * marked with {@link SafeFieldForPreview @SafeFieldForPreview}.
   */
  @Override
  @RequiredReadAction
  public @Nullable FileModifier getFileModifierForPreview(PsiFile target) {
    // Check field safety in subclass
    if (LocalQuickFix.super.getFileModifierForPreview(target) != this) {
      return null;
    }
    PsiElement startElement = getStartElement();
    PsiElement endElement = getEndElement();
    if (startElement == null && myStartElement != null ||
        endElement == null && myEndElement != null) {
      return null;
    }
    if (startElement != null && startElement.getContainingFile() != target.getOriginalFile()) {
      return null;
    }
    startElement = PsiTreeUtil.findSameElementInCopy(startElement, target);
    endElement = PsiTreeUtil.findSameElementInCopy(endElement, target);
    LocalQuickFixOnPsiElement clone;
    try {
      clone = (LocalQuickFixOnPsiElement)super.clone();
    }
    catch (CloneNotSupportedException e) {
      throw new InternalError(e); // should not happen as we implement Cloneable
    }
    if (startElement != null) {
      clone.myStartElement = SmartPointerManager.createPointer(startElement);
    }
    if (endElement != null) {
      clone.myEndElement = SmartPointerManager.createPointer(endElement);
    }
    return clone;
  }

  @Override
  public @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
    if (!startInWriteAction()) {
      return null;
    }
    if (myStartElement != null) {
      return myStartElement.getContainingFile();
    }
    return currentFile;
  }

  /**
   * @throws CloneNotSupportedException always
   * @deprecated do not call this method, it's non-functional
   */
  @Deprecated
  @Override
  protected Object clone() throws CloneNotSupportedException {
    throw new CloneNotSupportedException();
  }
}
