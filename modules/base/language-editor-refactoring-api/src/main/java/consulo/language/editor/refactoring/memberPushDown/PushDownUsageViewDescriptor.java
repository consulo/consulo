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
package consulo.language.editor.refactoring.memberPushDown;

import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.usage.UsageViewBundle;
import consulo.usage.UsageViewDescriptor;
import org.jspecify.annotations.Nullable;

import java.util.List;

public final class PushDownUsageViewDescriptor<MemberInfo extends MemberInfoBase<Member>, Member extends PsiElement, Klass extends PsiElement>
    implements UsageViewDescriptor {
    private final PsiElement[] myMembers;

    public PushDownUsageViewDescriptor(Klass aClass) {
        this(aClass, null);
    }

    public PushDownUsageViewDescriptor(Klass aClass, @Nullable List<? extends MemberInfo> memberInfos) {
        myMembers = memberInfos != null
            ? memberInfos.stream().map(MemberInfoBase::getMember).toArray(PsiElement[]::new)
            : new PsiElement[]{aClass};
    }

    @Override
    public String getProcessedElementsHeader() {
        return RefactoringLocalize.pushDownMembersElementsHeader().get();
    }

    @Override
    public PsiElement[] getElements() {
        return myMembers;
    }

    @Override
    public String getCodeReferencesText(int usagesCount, int filesCount) {
        return RefactoringLocalize.classesToPushDownMembersTo(UsageViewBundle.getReferencesString(usagesCount, filesCount)).get();
    }

    @Override
    public @Nullable String getCommentReferencesText(int usagesCount, int filesCount) {
        return null;
    }
}
