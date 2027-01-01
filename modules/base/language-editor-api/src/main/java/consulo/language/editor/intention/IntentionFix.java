/*
 * Copyright 2013-2027 consulo.io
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
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiFile;
import consulo.project.Project;

/**
 * A fix for a place in a file. It holds only its name and arguments, the place comes with the {@link IntentionDescriptor}.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public interface IntentionFix extends QuickFix<IntentionDescriptor>, FileModifier {
    /**
     * Generates the preview of this fix. Called outside a write action in a background thread, even if {@link #startInWriteAction()}
     * returns true. It must not modify any physical PSI or spawn any actions in other threads.
     * <ul>
     * <li>Apply the changes to the file of {@code previewDescriptor}, then return {@link IntentionPreviewInfo#DIFF}</li>
     * <li>Return {@link IntentionPreviewInfo.Html} to display custom HTML</li>
     * <li>Return {@link IntentionPreviewInfo#EMPTY} to generate no preview at all</li>
     * </ul>
     * The default implementation applies the result of {@link #getFileModifierForPreview(PsiFile)}.
     *
     * @param previewDescriptor descriptor which refers to the non-physical copy of the file
     */
    @RequiredReadAction
    default IntentionPreviewInfo generatePreview(Project project, IntentionDescriptor previewDescriptor) {
        PsiFile file = previewDescriptor.getFile();
        // the fix must never be applied to the original file
        if (!startInWriteAction() || !IntentionPreviewUtils.isPreviewElement(file)) {
            return IntentionPreviewInfo.EMPTY;
        }
        if (!(getFileModifierForPreview(file) instanceof IntentionFix fix)) {
            return IntentionPreviewInfo.FALLBACK_DIFF;
        }
        if (fix.getElementToMakeWritable(file) != file) {
            return IntentionPreviewInfo.EMPTY;
        }
        fix.applyFix(project, previewDescriptor);
        return IntentionPreviewInfo.DIFF;
    }
}
