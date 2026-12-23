/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.introduceParameterObject;

import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.usage.UsageViewBundle;
import consulo.usage.UsageViewDescriptor;
import org.jspecify.annotations.Nullable;

public final class IntroduceParameterObjectUsageViewDescriptor implements UsageViewDescriptor {
    private final PsiElement myMethod;

    public IntroduceParameterObjectUsageViewDescriptor(PsiElement method) {
        myMethod = method;
    }

    @Override
    public PsiElement[] getElements() {
        return new PsiElement[]{myMethod};
    }

    @Override
    public String getProcessedElementsHeader() {
        return RefactoringLocalize.refactoringIntroduceParameterObjectMethodWhoseParametersAreToWrapped().get();
    }

    @Override
    public String getCodeReferencesText(int usagesCount, int filesCount) {
        return RefactoringLocalize.refactoringIntroduceParameterObjectReferencesToBeModified().get()
            + UsageViewBundle.getReferencesString(usagesCount, filesCount);
    }

    @Override
    public @Nullable String getCommentReferencesText(int usagesCount, int filesCount) {
        return null;
    }
}
