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
package consulo.language.editor.refactoring.move;

import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.usage.UsageViewBundle;
import consulo.usage.UsageViewDescriptor;
import consulo.usage.UsageViewUtil;
import consulo.util.lang.StringUtil;

/**
 * @author Jeka
 * @since 2001-09-17
 */
public final class MoveMultipleElementsViewDescriptor implements UsageViewDescriptor {
    private final PsiElement[] myPsiElements;
    private LocalizeValue myProcessedElementsHeader = LocalizeValue.empty();
    private final LocalizeValue myCodeReferencesText;

    public MoveMultipleElementsViewDescriptor(PsiElement[] psiElements, String targetName) {
        myPsiElements = psiElements;
        if (psiElements.length == 1) {
            myProcessedElementsHeader =
                RefactoringLocalize.moveSingleElementElementsHeader(UsageViewUtil.getType(psiElements[0]), targetName).capitalize();
            myCodeReferencesText = RefactoringLocalize.referencesInCodeTo01(
                UsageViewUtil.getType(psiElements[0]),
                UsageViewUtil.getLongName(psiElements[0])
            );
        }
        else {
            if (psiElements.length > 0) {
                myProcessedElementsHeader = RefactoringLocalize.moveSingleElementElementsHeader(
                    StringUtil.pluralize(UsageViewUtil.getType(psiElements[0])),
                    targetName
                ).capitalize();
            }
            myCodeReferencesText = RefactoringLocalize.referencesFoundInCode();
        }
    }

    @Override
    public PsiElement[] getElements() {
        return myPsiElements;
    }

    @Override
    public String getProcessedElementsHeader() {
        return myProcessedElementsHeader.get();
    }

    @Override
    public String getCodeReferencesText(int usagesCount, int filesCount) {
        return myCodeReferencesText.get() + UsageViewBundle.getReferencesString(usagesCount, filesCount);
    }

    @Override
    public String getCommentReferencesText(int usagesCount, int filesCount) {
        return RefactoringLocalize.commentsElementsHeader(UsageViewBundle.getOccurencesString(usagesCount, filesCount)).get();
    }
}
