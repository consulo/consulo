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
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.internal.intention.IntentionProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.language.scratch.ScratchFileService;
import consulo.project.Project;
import consulo.virtualFileSystem.NonPhysicalFileSystem;
import org.jspecify.annotations.Nullable;

/**
 * The place an {@link IntentionTool} is asked for.
 * 
 * @param editor the editor of {@code file}, null if there is no editor
 * @param file   the file, the injected one for a place inside an injection
 * @param offset the caret offset in {@code file}
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public record IntentionContext(Project project, @Nullable Editor editor, PsiFile file, int offset) {
    /**
     * @return the place at the caret
     */
    public static IntentionContext of(Project project, @Nullable Editor editor, PsiFile file) {
        return new IntentionContext(project, editor, file, editor == null ? 0 : editor.getCaretModel().getOffset());
    }

    /**
     * @return the descriptor to call the fix for this place from the code, not from the list of intentions
     */
    public ProblemDescriptor createDescriptor(QuickFix<? super ProblemDescriptor> fix) {
        return new IntentionProblemDescriptor(fix, file, editor);
    }

    /**
     * @return the leaf at the offset
     */
    @RequiredReadAction
    public @Nullable PsiElement findLeaf() {
        return file.findElementAt(offset);
    }

    /**
     * @return true if the element belongs to the content of the project, is in a scratch file or in a file which is not on a disk: the
     * sources of libraries are not changed
     */
    @RequiredReadAction
    public static boolean canModify(PsiElement element) {
        PsiFile containingFile = element.getContainingFile();
        return element.getManager().isInProject(element)
            || ScratchFileService.isInScratchRoot(PsiUtilCore.getVirtualFile(element))
            || containingFile != null
            && containingFile.getViewProvider().getVirtualFile().getFileSystem() instanceof NonPhysicalFileSystem;
    }
}
