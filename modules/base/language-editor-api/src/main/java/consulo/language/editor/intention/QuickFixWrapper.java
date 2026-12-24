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
import consulo.component.ProcessCanceledException;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.PriorityAction;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.util.LanguageUndoUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * @author max
 */
public class QuickFixWrapper implements IntentionAction, SyntheticIntentionAction, PriorityAction {
  private static final Logger LOG = Logger.getInstance(QuickFixWrapper.class);

  private final ProblemDescriptor myDescriptor;
  private final int myFixNumber;

  
  public static IntentionAction wrap(ProblemDescriptor descriptor, int fixNumber) {
    LOG.assertTrue(fixNumber >= 0, fixNumber);
    QuickFix[] fixes = descriptor.getFixes();
    LOG.assertTrue(fixes != null && fixes.length > fixNumber);

    QuickFix fix = fixes[fixNumber];
    return fix instanceof IntentionAction ? (IntentionAction)fix : new QuickFixWrapper(descriptor, fixNumber);
  }

  private QuickFixWrapper(ProblemDescriptor descriptor, int fixNumber) {
    myDescriptor = descriptor;
    myFixNumber = fixNumber;
  }

  @Override
  
  public LocalizeValue getText() {
    return myDescriptor.getFixes()[myFixNumber].getName();
  }

  @Override
  public boolean isAvailable(Project project, Editor editor, PsiFile file) {
    PsiElement psiElement = myDescriptor.getPsiElement();
    if (psiElement == null || !psiElement.isValid()) return false;
    PsiFile containingFile = psiElement.getContainingFile();
    return containingFile == file || containingFile == null ||
           containingFile.getViewProvider().getVirtualFile().equals(file.getViewProvider().getVirtualFile());
  }

  @Override
  public void invoke(Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
    //if (!CodeInsightUtil.prepareFileForWrite(file)) return;
    // consider all local quick fixes do it themselves

    PsiElement element = myDescriptor.getPsiElement();
    PsiFile fileForUndo = element == null ? null : element.getContainingFile();
    LocalQuickFix fix = getFix();
    fix.applyFix(project, myDescriptor);
    DaemonCodeAnalyzer.getInstance(project).restart();
    if (fileForUndo != null && !fileForUndo.equals(file)) {
      LanguageUndoUtil.markPsiFileForUndo(fileForUndo);
    }
  }

  @Override
  public boolean startInWriteAction() {
    return getFix().startInWriteAction();
  }

  @Override
  public @Nullable PsiElement getElementToMakeWritable(PsiFile file) {
    return getFix().getElementToMakeWritable(file);
  }

  public LocalQuickFix getFix() {
    return (LocalQuickFix)myDescriptor.getFixes()[myFixNumber];
  }

  @RequiredReadAction
  public @Nullable PsiFile getFile() {
    PsiElement element = myDescriptor.getPsiElement();
    return element != null ? element.getContainingFile() : null;
  }

  @Override
  public String toString() {
    return getText().get();
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile file) {
    LocalQuickFix fix = getFix();
    PsiFile psiFile = getFile();
    PsiFile originalFile = IntentionPreviewUtils.getOriginalFile(file);
    PsiFile target = file;
    if (originalFile != psiFile) {
      target = findPreviewRoot(file, originalFile, psiFile);
      if (target == null) {
        // the descriptor belongs to a file which has no copy: such a descriptor is good only for a fix which describes its change
        // without applying it, the default implementation answers with no preview
        return fix.generatePreview(project, myDescriptor);
      }
    }
    ProblemDescriptor descriptorForPreview;
    try {
      descriptorForPreview = myDescriptor.getDescriptorForPreview(target);
    }
    catch (ProcessCanceledException pce) {
      throw pce;
    }
    catch (Exception e) {
      throw new RuntimeException("Cannot create preview descriptor for quickfix " + fix.getName().get() + " (" + fix.getClass() + ")",
                                 e);
    }
    return fix.generatePreview(project, descriptorForPreview);
  }

  /**
   * @return the root of the preview copy which corresponds to the file of the descriptor, when that file is another root
   * of the file the copy was made of (a file with several languages); null if the copy has no such root
   */
  @RequiredReadAction
  private static @Nullable PsiFile findPreviewRoot(PsiFile previewFile, @Nullable PsiFile originalFile, @Nullable PsiFile descriptorFile) {
    if (originalFile == null || descriptorFile == null || originalFile.getViewProvider() != descriptorFile.getViewProvider()) {
      return null;
    }
    PsiFile root = previewFile.getViewProvider().getPsi(descriptorFile.getLanguage());
    if (root != null) {
      IntentionPreviewUtils.markAsPreviewCopy(root, descriptorFile);
    }
    return root;
  }

  @Override
  public Priority getPriority() {
    QuickFix fix = myDescriptor.getFixes()[myFixNumber];
    return fix instanceof PriorityAction priorityAction ? priorityAction.getPriority() : Priority.NORMAL;
  }
}
