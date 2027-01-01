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
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * The place an {@link IntentionFix} was registered for. The fix takes the element, the editor and the caret from here.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public interface IntentionDescriptor extends CommonProblemDescriptor {
    Project getProject();

    /**
     * @return the file of the fix. For a place inside an injection it is the injected file
     */
    PsiFile getFile();

    /**
     * @return the editor of {@link #getFile()}, null if the fix is applied without an editor
     */
    @Nullable Editor getEditor();

    /**
     * @return the offset in {@link #getFile()} the fix was asked for, the caret offset if there is an editor
     */
    int getOffset();

    /**
     * @return the element the fix was registered for, null if it does not exist anymore
     */
    @RequiredReadAction
    @Nullable PsiElement getPsiElement();

    /**
     * @return the range in {@link #getFile()} the fix was registered for, null if the element does not exist anymore
     */
    @RequiredReadAction
    @Nullable TextRange getTextRange();

    /**
     * Returns the equivalent descriptor for the non-physical copy of the file used to preview the modification.
     *
     * @param target        the copy of {@link #getFile()}
     * @param previewEditor the editor of the copy, its caret gives the offset
     */
    @RequiredReadAction
    IntentionDescriptor getDescriptorForPreview(PsiFile target, Editor previewEditor);
}
