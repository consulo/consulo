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
package consulo.language.editor.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.PossiblyDumbAware;
import consulo.codeEditor.Editor;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.DumbService;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * A fix in the list of intentions, whatever it came from: an intention, a highlighting or an inspection. It knows how to make the
 * descriptor which the fix takes.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public interface IntentionItem extends PossiblyDumbAware {
    QuickFix<? super ProblemDescriptor> getFix();

    /**
     * @return the item under the wrapper of the popup
     */
    default IntentionItem getOriginal() {
        return this;
    }

    default LocalizeValue getText() {
        return getFix().getName();
    }

    @RequiredReadAction
    boolean isAvailable(Project project, @Nullable Editor editor, PsiFile file);

    /**
     * Called inside a command, and inside a write action if {@link #startInWriteAction()}.
     */
    void invoke(Project project, @Nullable Editor editor, PsiFile file);

    /**
     * @param editor the editor of the copy
     * @param file   the non-physical copy of the file, see {@link consulo.language.editor.intention.preview.IntentionPreviewUtils}
     */
    @RequiredReadAction
    IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile file);

    default boolean startInWriteAction() {
        return getFix().startInWriteAction();
    }

    default @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
        if (getFix() instanceof FileModifier fileModifier) {
            return fileModifier.getElementToMakeWritable(currentFile);
        }
        return startInWriteAction() ? currentFile : null;
    }

    @Override
    default boolean isDumbAware() {
        return DumbService.isDumbAware(getFix());
    }
}
