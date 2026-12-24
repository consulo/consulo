/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.editor.inspection.FileModifier;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.path.FileReference;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * @author peter
 */
public class RenameFileReferenceIntentionAction implements IntentionAction, LocalQuickFix {
    private final String myExistingElementName;
    private final FileReference myFileReference;

    public RenameFileReferenceIntentionAction(String existingElementName, FileReference fileReference) {
        myExistingElementName = existingElementName;
        myFileReference = fileReference;
    }

    @Override
    
    public LocalizeValue getText() {
        return CodeInsightLocalize.renameFileReferenceText(myExistingElementName);
    }

    @Override
    
    public LocalizeValue getName() {
        return getText();
    }

    @Override
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        if (isAvailable(project, null, null)) {
            invoke(project, null, descriptor.getPsiElement().getContainingFile());
        }
    }

    @Override
    @RequiredReadAction
    public @Nullable FileModifier getFileModifierForPreview(PsiFile target) {
        PsiElement element = myFileReference.getElement();
        if (element.getContainingFile() != IntentionPreviewUtils.getOriginalFile(target)) {
            // the reference is in another file than the one copied for the preview
            return null;
        }
        PsiElement copy = PsiTreeUtil.findSameElementInCopy(element, target);
        List<FileReference> references = Arrays.stream(copy.getReferences())
            .filter(FileReference.class::isInstance)
            .map(FileReference.class::cast)
            .toList();
        return references.size() == 1 ? new RenameFileReferenceIntentionAction(myExistingElementName, references.getFirst()) : null;
    }

    @Override
    public boolean isAvailable(Project project, Editor editor, PsiFile file) {
        return true;
    }

    @Override
    public void invoke(Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
        myFileReference.handleElementRename(myExistingElementName);
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}
