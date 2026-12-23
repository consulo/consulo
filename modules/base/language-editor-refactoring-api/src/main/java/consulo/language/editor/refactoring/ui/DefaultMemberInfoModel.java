/*
 * Copyright 2000-2016 JetBrains s.r.o.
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

package consulo.language.editor.refactoring.ui;

import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.classMember.MemberInfoChange;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.psi.PsiElement;

/**
 * Every member enabled, nothing abstract by force - the model of a member table which is given none.
 */
class DefaultMemberInfoModel<T extends PsiElement, M extends MemberInfoBase<T>> implements MemberInfoModel<T, M> {
    @Override
    public boolean isMemberEnabled(M member) {
        return true;
    }

    @Override
    public boolean isCheckedWhenDisabled(M member) {
        return false;
    }

    @Override
    public boolean isAbstractEnabled(M member) {
        return true;
    }

    @Override
    public boolean isAbstractWhenDisabled(M member) {
        return false;
    }

    @Override
    public int checkForProblems(M member) {
        return OK;
    }

    @Override
    public void memberInfoChanged(MemberInfoChange<T, M> event) {
    }

    @Override
    public Boolean isFixedAbstract(M member) {
        return null;
    }

    @Override
    public String getTooltipText(M member) {
        return null;
    }
}
