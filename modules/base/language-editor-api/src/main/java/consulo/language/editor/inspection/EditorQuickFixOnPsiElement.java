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
package consulo.language.editor.inspection;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * {@link LocalQuickFixOnPsiElement} which needs the editor it is called in.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public abstract class EditorQuickFixOnPsiElement extends LocalQuickFixOnPsiElement {
    protected EditorQuickFixOnPsiElement(@Nullable PsiElement element) {
        super(element);
    }

    protected EditorQuickFixOnPsiElement(@Nullable PsiElement startElement, @Nullable PsiElement endElement) {
        super(startElement, endElement);
    }

    @Override
    @RequiredReadAction
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        PsiElement startElement = getStartElement();
        if (startElement == null) {
            return;
        }
        PsiElement endElement = myEndElement == null ? startElement : myEndElement.getElement();
        PsiFile file = startElement.getContainingFile();
        if (endElement != null && file != null) {
            invoke(project, file, descriptor.getEditor(), startElement, endElement);
        }
    }

    @Override
    public final void invoke(Project project, PsiFile file, PsiElement startElement, PsiElement endElement) {
        invoke(project, file, null, startElement, endElement);
    }

    /**
     * @param editor null if the fix is called without an editor, in batch mode for example
     */
    public abstract void invoke(
        Project project,
        PsiFile file,
        @Nullable Editor editor,
        PsiElement startElement,
        PsiElement endElement
    );
}
