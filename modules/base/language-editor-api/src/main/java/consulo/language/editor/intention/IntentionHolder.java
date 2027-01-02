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

import consulo.document.util.TextRange;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.psi.PsiElement;

/**
 * Takes the fixes of an {@link IntentionTool}.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public interface IntentionHolder {
    /**
     * Registers a fix for the element. It can be any fix of inspections, {@code RenameElementFix} for example.
     */
    void registerFix(PsiElement element, QuickFix<? super ProblemDescriptor> fix);

    /**
     * Same as {@link #registerFix(PsiElement, QuickFix)}, for a part of the element.
     */
    void registerFix(PsiElement element, TextRange rangeInElement, QuickFix<? super ProblemDescriptor> fix);
}
