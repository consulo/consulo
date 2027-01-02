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
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * The problem together with the editor its fix is called in. The problem itself lives longer than the editor.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
final class EditorProblemDescriptor implements ProblemDescriptor {
    private final ProblemDescriptor myDelegate;
    private final Project myProject;
    private final PsiFile myFile;
    private final @Nullable Editor myEditor;

    EditorProblemDescriptor(ProblemDescriptor delegate, Project project, PsiFile file, @Nullable Editor editor) {
        myDelegate = delegate;
        myProject = project;
        myFile = file;
        myEditor = editor;
    }

    @Override
    public Project getProject() {
        return myProject;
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
    @RequiredReadAction
    public int getOffset() {
        if (myEditor != null) {
            return myEditor.getCaretModel().getOffset();
        }
        TextRange range = getTextRange();
        return range == null ? 0 : range.getStartOffset();
    }

    @Override
    @RequiredReadAction
    public @Nullable TextRange getTextRange() {
        PsiElement start = getStartElement();
        PsiElement end = getEndElement();
        if (start == null || end == null) {
            return null;
        }
        TextRange startRange = start.getTextRange();
        TextRange rangeInElement = getTextRangeInElement();
        return start == end && rangeInElement != null
            ? rangeInElement.shiftRight(startRange.getStartOffset())
            : new TextRange(startRange.getStartOffset(), end.getTextRange().getEndOffset());
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement getPsiElement() {
        return myDelegate.getPsiElement();
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement getStartElement() {
        return myDelegate.getStartElement();
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement getEndElement() {
        return myDelegate.getEndElement();
    }

    @Override
    public @Nullable TextRange getTextRangeInElement() {
        return myDelegate.getTextRangeInElement();
    }

    @Override
    public int getLineNumber() {
        return myDelegate.getLineNumber();
    }

    @Override
    public ProblemHighlightType getHighlightType() {
        return myDelegate.getHighlightType();
    }

    @Override
    public boolean isAfterEndOfLine() {
        return myDelegate.isAfterEndOfLine();
    }

    @Override
    public void setTextAttributes(TextAttributesKey key) {
        myDelegate.setTextAttributes(key);
    }

    @Override
    public @Nullable ProblemGroup getProblemGroup() {
        return myDelegate.getProblemGroup();
    }

    @Override
    public void setProblemGroup(@Nullable ProblemGroup problemGroup) {
        myDelegate.setProblemGroup(problemGroup);
    }

    @Override
    public boolean showTooltip() {
        return myDelegate.showTooltip();
    }

    @Override
    public LocalizeValue getDescriptionTemplate() {
        return myDelegate.getDescriptionTemplate();
    }

    @Override
    public @Nullable QuickFix[] getFixes() {
        return myDelegate.getFixes();
    }

    @Override
    @RequiredReadAction
    public ProblemDescriptor getDescriptorForPreview(PsiFile target) {
        return myDelegate.getDescriptorForPreview(target);
    }
}
