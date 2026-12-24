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
package consulo.language.editor.refactoring.changeSignature;

import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.usage.UsageViewBundle;
import consulo.usage.UsageViewDescriptor;
import consulo.usage.UsageViewUtil;
import consulo.usage.localize.UsageLocalize;
import org.jspecify.annotations.Nullable;

/**
 * The usage preview texts of a change signature refactoring: the method whose signature changes and its references.
 *
 * @author Jeka
 * @since 2001-09-17
 */
public class ChangeSignatureViewDescriptor implements UsageViewDescriptor {
    private final PsiElement myMethod;
    private final LocalizeValue myProcessedElementsHeader;

    public ChangeSignatureViewDescriptor(PsiElement method) {
        myMethod = method;
        myProcessedElementsHeader = RefactoringLocalize.zeroToChangeSignature(UsageViewUtil.getType(method)).capitalize();
    }

    @Override
    public PsiElement[] getElements() {
        return new PsiElement[]{myMethod};
    }

    @Override
    public String getProcessedElementsHeader() {
        return myProcessedElementsHeader.get();
    }

    @Override
    public String getCodeReferencesText(int usagesCount, int filesCount) {
        return UsageLocalize.referencesToBeChanged(UsageViewBundle.getReferencesString(usagesCount, filesCount)).get();
    }

    @Override
    public @Nullable String getCommentReferencesText(int usagesCount, int filesCount) {
        return null;
    }
}
