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
import consulo.component.ProcessCanceledException;
import consulo.document.util.TextRange;
import consulo.colorScheme.TextAttributesKey;
import consulo.language.editor.annotation.ProblemGroup;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import org.jspecify.annotations.Nullable;

/**
 * The place a fix is called for. Inspections, intentions and highlightings give the same descriptor, so the same {@link LocalQuickFix} can be
 * registered by any of them.
 * <p>
 * See {@link InspectionManager#createProblemDescriptor(PsiElement, String, LocalQuickFix, ProblemHighlightType, boolean) } for method descriptions.
 */
public interface ProblemDescriptor extends CommonProblemDescriptor {
  ProblemDescriptor[] EMPTY_ARRAY = new ProblemDescriptor[0];

  Project getProject();

  /**
   * @return the file of the problem. For a place inside an injection it is the injected file
   */
  PsiFile getFile();

  /**
   * @return the offset in {@link #getFile()} the fix is called for: the caret offset if there is an editor, the start of the problem if not
   */
  @RequiredReadAction
  int getOffset();

  /**
   * @return the range of the problem in {@link #getFile()}, null if the element does not exist anymore
   */
  @RequiredReadAction
  @Nullable TextRange getTextRange();

  @RequiredReadAction
  @Nullable PsiElement getPsiElement();

  @RequiredReadAction
  @Nullable PsiElement getStartElement();

  @RequiredReadAction
  @Nullable PsiElement getEndElement();

  @Nullable TextRange getTextRangeInElement();

  int getLineNumber();

  /**
   * @return the editor the fix is called in, for a place inside an injection it is the injected one. Null if the fix is called without an
   * editor, in batch mode for example
   */
  default @Nullable Editor getEditor() {
    return null;
  }

  
  ProblemHighlightType getHighlightType();

  boolean isAfterEndOfLine();

  /**
   * Sets custom attributes for highlighting the inspection result. Can be used only when the severity of the problem is INFORMATION.
   *
   * @param key the text attributes key for highlighting the result.
   * @since 9.0
   */
  void setTextAttributes(TextAttributesKey key);

  /**
   * Gets the unique object, which is the same for all of the problems of this group
   *
   * @return the problem group
   */
  @Nullable ProblemGroup getProblemGroup();

  /**
   * Sets the unique object, which is the same for all of the problems of this group
   *
   * @param problemGroup the problemGroup
   */
  void setProblemGroup(@Nullable ProblemGroup problemGroup);

  boolean showTooltip();

  /**
   * Returns the equivalent ProblemDescriptor that could be applied to the
   * non-physical copy of the file used to preview the modification.
   *
   * @param target target non-physical file
   * @return the problem descriptor that could be applied to the non-physical copy of the file.
   */
  @RequiredReadAction
  default ProblemDescriptor getDescriptorForPreview(PsiFile target) {
    PsiElement start;
    PsiElement end;
    PsiElement psi;
    try {
      start = PsiTreeUtil.findSameElementInCopy(getStartElement(), target);
      end = PsiTreeUtil.findSameElementInCopy(getEndElement(), target);
      psi = PsiTreeUtil.findSameElementInCopy(getPsiElement(), target);
    }
    catch (ProcessCanceledException e) {
      throw e;
    }
    catch (RuntimeException e) {
      PsiFile previewOriginal = IntentionPreviewUtils.getOriginalFile(target);
      PsiElement startElement = getStartElement();
      PsiFile descriptorFile = startElement == null ? null : startElement.getContainingFile();
      throw new RuntimeException("Failed to obtain element copy for preview; descriptor: " + getDescriptionTemplate() +
                                 "; descriptor file: " + classOf(descriptorFile) +
                                 "; preview original: " + classOf(previewOriginal) +
                                 "; target is the preview copy of the descriptor file: " +
                                 (descriptorFile != null && descriptorFile == previewOriginal), e);
    }
    ProblemDescriptor pd = this;
    return new ProblemDescriptor() {
      //@formatter:off
      @Override public Project getProject() { return target.getProject();}
      @Override public PsiFile getFile() { return target;}
      @Override public int getOffset() { return pd.getOffset();}
      @Override public @Nullable TextRange getTextRange() { return pd.getTextRange();}
      @Override public @Nullable PsiElement getPsiElement() { return psi;}
      @Override public @Nullable PsiElement getStartElement() { return start;}
      @Override public @Nullable PsiElement getEndElement() { return end;}
      @Override public @Nullable TextRange getTextRangeInElement() { return pd.getTextRangeInElement();}
      @Override public int getLineNumber() { return pd.getLineNumber();}
      @Override public ProblemHighlightType getHighlightType() { return pd.getHighlightType();}
      @Override public boolean isAfterEndOfLine() { return pd.isAfterEndOfLine();}
      @Override public void setTextAttributes(TextAttributesKey key) {}
      @Override public @Nullable ProblemGroup getProblemGroup() { return pd.getProblemGroup(); }
      @Override public void setProblemGroup(@Nullable ProblemGroup problemGroup) {}
      @Override public boolean showTooltip() { return pd.showTooltip();}
      @Override public LocalizeValue getDescriptionTemplate() { return pd.getDescriptionTemplate();}
      @Override public QuickFix[] getFixes() { return QuickFix.EMPTY_ARRAY;}
      //@formatter:on
    };
  }

  private static @Nullable Class<?> classOf(@Nullable PsiFile file) {
    return file == null ? null : file.getClass();
  }
}
