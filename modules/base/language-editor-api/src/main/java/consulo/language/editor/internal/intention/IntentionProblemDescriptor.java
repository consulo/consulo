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
import consulo.codeEditor.Editor;
import consulo.colorScheme.TextAttributesKey;
import consulo.document.util.TextRange;
import consulo.language.editor.annotation.ProblemGroup;
import consulo.language.editor.inspection.CommonProblemDescriptorBase;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * Made for one list of intentions or one call of a fix, so it can hold the editor and the element.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public class IntentionProblemDescriptor extends CommonProblemDescriptorBase implements ProblemDescriptor {
    private final PsiFile myFile;
    private final @Nullable Editor myEditor;
    private final int myOffset;
    private final @Nullable TextRange myRangeInElement;
    private @Nullable PsiElement myElement;
    private boolean myElementFound;
    private @Nullable ProblemGroup myProblemGroup;

    public IntentionProblemDescriptor(
        QuickFix<? super ProblemDescriptor> fix,
        PsiFile file,
        @Nullable Editor editor,
        int offset,
        PsiElement element,
        @Nullable TextRange rangeInElement
    ) {
        super(new QuickFix[]{fix}, fix.getName());
        myFile = file;
        myEditor = editor;
        myOffset = offset;
        myElement = element;
        myElementFound = true;
        myRangeInElement = rangeInElement;
    }

    /**
     * The element is the one at the caret, it is looked for when it is asked.
     */
    public IntentionProblemDescriptor(QuickFix<? super ProblemDescriptor> fix, PsiFile file, @Nullable Editor editor) {
        super(new QuickFix[]{fix}, fix.getName());
        myFile = file;
        myEditor = editor;
        myOffset = editor == null ? 0 : editor.getCaretModel().getOffset();
        myRangeInElement = null;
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
        if (!myElementFound) {
            myElementFound = true;
            myElement = myFile.findElementAt(myOffset);
        }
        PsiElement element = myElement;
        return element != null && element.isValid() ? element : null;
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
    public @Nullable PsiElement getStartElement() {
        return getPsiElement();
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement getEndElement() {
        return getPsiElement();
    }

    @Override
    public @Nullable TextRange getTextRangeInElement() {
        return myRangeInElement;
    }

    /**
     * @return 1-based line in the file, -1 if the element does not exist anymore, as for a problem of inspections
     */
    @Override
    @RequiredReadAction
    public int getLineNumber() {
        TextRange range = getTextRange();
        return range == null ? -1 : myFile.getFileDocument().getLineNumber(range.getStartOffset()) + 1;
    }

    @Override
    public ProblemHighlightType getHighlightType() {
        return ProblemHighlightType.INFORMATION;
    }

    @Override
    public boolean isAfterEndOfLine() {
        return false;
    }

    @Override
    public void setTextAttributes(TextAttributesKey key) {
    }

    @Override
    public @Nullable ProblemGroup getProblemGroup() {
        return myProblemGroup;
    }

    @Override
    public void setProblemGroup(@Nullable ProblemGroup problemGroup) {
        myProblemGroup = problemGroup;
    }

    @Override
    public boolean showTooltip() {
        return false;
    }
}
