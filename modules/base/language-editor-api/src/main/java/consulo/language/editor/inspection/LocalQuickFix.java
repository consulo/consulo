/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
import consulo.component.util.Iconable;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiFile;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.project.Project;
import consulo.util.collection.ArrayFactory;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * QuickFix based on {@link ProblemDescriptor ProblemDescriptor}
 * <p/>
 * N.B. Please DO NOT store PSI elements inside the LocalQuickFix instance, to avoid holding too much PSI files during inspection.
 * Instead, use the {@link ProblemDescriptor#getPsiElement()}
 * in {@link QuickFix#applyFix(Project, CommonProblemDescriptor)}
 * to retrieve the PSI context the fix will work on.
 * See also {@link LocalQuickFixOnPsiElement} which uses {@link SmartPsiElementPointer} instead of storing PSI elements.
 * <p/>
 * Implement {@link Iconable Iconable} interface to
 * change icon in quick fix popup menu.
 * <p/>
 * Implement {@link consulo.ide.impl.idea.codeInsight.intention.HighPriorityAction HighPriorityAction} or
 * {@link consulo.ide.impl.idea.codeInsight.intention.LowPriorityAction LowPriorityAction} to change ordering.
 *
 * @author max
 * @see LocalQuickFixBase
 * @see ProblemDescriptor
 * @see Iconable
 */
public interface LocalQuickFix extends QuickFix<ProblemDescriptor>, FileModifier {
  LocalQuickFix[] EMPTY_ARRAY = new LocalQuickFix[0];
  
  ArrayFactory<LocalQuickFix> ARRAY_FACTORY = i -> i == 0 ? EMPTY_ARRAY : new LocalQuickFix[i];

  /**
   * Checks whether the fix can still be applied. A fix is shown until the next highlighting, the file may be already changed by then.
   */
  @RequiredReadAction
  default boolean isAvailable(ProblemDescriptor descriptor) {
    return true;
  }

  /**
   * Generate preview for this fix. This method is called outside write action,
   * even if {@link #startInWriteAction()} returns true. It's not allowed to modify
   * any physical PSI or spawn any actions in other threads within this method.
   * <p>
   * There are several possibilities to make the preview:
   * <ul>
   *   <li>Apply changes to file referred from {@code previewDescriptor}, then return {@link IntentionPreviewInfo#DIFF}. The
   *   file referred from {@code previewDescriptor} is a non-physical copy of the original file.</li>
   *   <li>Return {@link IntentionPreviewInfo.Html} object to display custom HTML</li>
   *   <li>Return {@link IntentionPreviewInfo#EMPTY} to generate no preview at all</li>
   * </ul>
   * <p>
   * Default implementation calls {@link #getFileModifierForPreview(PsiFile)} and {@link #applyFix(Project, CommonProblemDescriptor)}
   * on the result. This might fail if the original quick-fix is not prepared for preview. In this case,
   * overriding {@code getFileModifierForPreview} or {@code generatePreview} is desired.
   *
   * @param project           current project
   * @param previewDescriptor problem descriptor which refers to the non-physical file copy where the fix should be applied
   * @return an object that describes the action preview to display
   */
  @RequiredReadAction
  default IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    if (!startInWriteAction()) {
      return IntentionPreviewInfo.EMPTY;
    }
    PsiFile file = previewDescriptor.getFile();
    if (!IntentionPreviewUtils.isPreviewElement(file)) {
      // the fix must never be applied to the original file
      return IntentionPreviewInfo.EMPTY;
    }
    if (!(getFileModifierForPreview(file) instanceof LocalQuickFix fix)) {
      return IntentionPreviewInfo.FALLBACK_DIFF;
    }
    if (fix.getElementToMakeWritable(file) != file) {
      return IntentionPreviewInfo.EMPTY;
    }
    fix.applyFix(project, previewDescriptor);
    return IntentionPreviewInfo.DIFF;
  }

  /**
   * @return an array with a single element {@code fix} or an empty array if the argument is null
   */
  static LocalQuickFix[] notNullElements(@Nullable LocalQuickFix fix) {
    return fix == null ? EMPTY_ARRAY : new LocalQuickFix[]{fix};
  }

  /**
   * @return an array containing all not-null elements from {@code fixes}
   */
  static LocalQuickFix[] notNullElements(@Nullable LocalQuickFix... fixes) {
    List<LocalQuickFix> result = new ArrayList<>(fixes.length);
    for (LocalQuickFix fix : fixes) {
      if (fix != null) {
        result.add(fix);
      }
    }
    return result.isEmpty() ? EMPTY_ARRAY : result.toArray(EMPTY_ARRAY);
  }
}
