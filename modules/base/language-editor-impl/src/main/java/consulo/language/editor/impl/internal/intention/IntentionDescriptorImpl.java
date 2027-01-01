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
package consulo.language.editor.impl.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.language.editor.inspection.CommonProblemDescriptorBase;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.IntentionDescriptor;
import consulo.language.editor.intention.IntentionFix;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2027-01-02
 */
public class IntentionDescriptorImpl extends CommonProblemDescriptorBase implements IntentionDescriptor {
    private final IntentionFix myFix;
    private final PsiFile myFile;
    private final @Nullable Editor myEditor;
    private final int myOffset;
    private final @Nullable SmartPsiElementPointer<PsiElement> myElementPointer;
    private final @Nullable TextRange myRangeInElement;

    /**
     * @param element        element of {@code file}, null if it does not exist anymore
     * @param rangeInElement null for the whole element
     */
    @RequiredReadAction
    public IntentionDescriptorImpl(
        IntentionFix fix,
        PsiFile file,
        @Nullable Editor editor,
        int offset,
        @Nullable PsiElement element,
        @Nullable TextRange rangeInElement
    ) {
        super(new QuickFix[]{fix}, fix.getName());
        myFix = fix;
        myFile = file;
        myEditor = editor;
        myOffset = offset;
        myElementPointer = element == null
            ? null
            : SmartPointerManager.getInstance(file.getProject()).createSmartPsiElementPointer(element, file);
        myRangeInElement = rangeInElement;
    }

    @Override
    public Project getProject() {
        return myFile.getProject();
    }

    @Override
    public PsiFile getFile() {
        return myFile;
    }

    @Override
    public @Nullable Editor getEditor() {
        return myEditor;
    }

    @Override
    public int getOffset() {
        return myOffset;
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement getPsiElement() {
        return myElementPointer == null ? null : myElementPointer.getElement();
    }

    @Override
    @RequiredReadAction
    public @Nullable TextRange getTextRange() {
        PsiElement element = getPsiElement();
        if (element == null) {
            return null;
        }
        TextRange elementRange = element.getTextRange();
        return myRangeInElement == null ? elementRange : myRangeInElement.shiftRight(elementRange.getStartOffset());
    }

    @Override
    @RequiredReadAction
    public IntentionDescriptor getDescriptorForPreview(PsiFile target, Editor previewEditor) {
        PsiElement elementInCopy = PsiTreeUtil.findSameElementInCopy(getPsiElement(), target);
        int offset = previewEditor.getCaretModel().getOffset();
        return new IntentionDescriptorImpl(myFix, target, previewEditor, offset, elementInCopy, myRangeInElement);
    }
}
