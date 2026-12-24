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
import consulo.codeEditor.Editor;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

public class LocalQuickFixAsIntentionAdapter implements SyntheticIntentionAction {
  private final LocalQuickFix myFix;
  
  private final ProblemDescriptor myProblemDescriptor;

  public LocalQuickFixAsIntentionAdapter(LocalQuickFix fix, ProblemDescriptor problemDescriptor) {
    myFix = fix;
    myProblemDescriptor = problemDescriptor;
  }

  
  @Override
  public LocalizeValue getText() {
    return myFix.getName();
  }

  @Override
  public boolean isAvailable(Project project, Editor editor, PsiFile file) {
    return myProblemDescriptor.getStartElement() != null;
  }

  @Override
  public void invoke(Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
    myFix.applyFix(project, myProblemDescriptor);
  }

  @Override
  public @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
    return myFix.getElementToMakeWritable(currentFile);
  }

  @Override
  public boolean startInWriteAction() {
    return myFix.startInWriteAction();
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
    PsiElement startElement = myProblemDescriptor.getStartElement();
    if (startElement == null || startElement.getContainingFile() != IntentionPreviewUtils.getOriginalFile(psiFile)) {
      // the problem is in another file than the one copied for the preview
      return IntentionPreviewInfo.EMPTY;
    }
    return myFix.generatePreview(project, myProblemDescriptor.getDescriptorForPreview(psiFile));
  }
}

