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

import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.classMember.MemberInfoChange;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.refactoring.ui.UnifiedAbstractMemberSelectionTable;
import consulo.language.editor.refactoring.ui.UnifiedMemberSelectionPanelBase;
import consulo.language.editor.ui.util.DocCommentPanel;
import consulo.language.editor.ui.util.DocCommentPolicy;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.usage.UsageViewUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Asks which members to push down from a class to its inheritors.
 */
public abstract class AbstractPushDownDialog<MemberInfo extends MemberInfoBase<Member>, Member extends PsiElement, Klass extends PsiElement>
    extends RefactoringDialogDescriptor {
    private final List<MemberInfo> myMemberInfos;
    private final Klass myClass;
    private @Nullable DocCommentPanel myJavaDocPanel;
    private @Nullable MemberInfoModel<Member, MemberInfo> myMemberInfoModel;

    public AbstractPushDownDialog(Project project, MemberInfo[] memberInfos, Klass aClass) {
        super(project, RefactoringLocalize.pushMembersDownTitle());
        myMemberInfos = Arrays.asList(memberInfos);
        myClass = aClass;
    }

    public List<MemberInfo> getMemberInfos() {
        return myMemberInfos;
    }

    public Klass getSourceClass() {
        return myClass;
    }

    public List<MemberInfo> getSelectedMemberInfos() {
        MemberInfoModel<Member, MemberInfo> model = myMemberInfoModel;
        List<MemberInfo> result = new ArrayList<>();
        for (MemberInfo info : myMemberInfos) {
            if (info.isChecked() && (model == null || model.isMemberEnabled(info))) {
                result.add(info);
            }
        }
        return result;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#com.intellij.refactoring.memberPushDown.PushDownDialog";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(700, 500);
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        DockLayout panel = DockLayout.create();
        panel.top(Label.create(RefactoringLocalize.pushMembersFrom0DownLabel(UsageViewUtil.getLongName(myClass))));

        MemberInfoModel<Member, MemberInfo> memberInfoModel = createMemberInfoModel();
        myMemberInfoModel = memberInfoModel;
        memberInfoModel.memberInfoChanged(new MemberInfoChange<>(myMemberInfos));

        UnifiedAbstractMemberSelectionTable<Member, MemberInfo> table = createMemberSelectionTable(myMemberInfos);
        table.setMemberInfoModel(memberInfoModel);
        table.addMemberInfoChangeListener(memberInfoModel);
        panel.center(new UnifiedMemberSelectionPanelBase<>(RefactoringLocalize.membersToBePushedDownPanelTitle(), table).getComponent());

        DocCommentPanel javaDocPanel = new DocCommentPanel(RefactoringLocalize.pushDownJavadocPanelTitle());
        javaDocPanel.setPolicy(getDocCommentPolicy());
        myJavaDocPanel = javaDocPanel;
        panel.right(javaDocPanel.getComponent());
        return panel;
    }

    protected abstract MemberInfoModel<Member, MemberInfo> createMemberInfoModel();

    @RequiredUIAccess
    protected abstract UnifiedAbstractMemberSelectionTable<Member, MemberInfo> createMemberSelectionTable(List<MemberInfo> infos);

    protected abstract int getDocCommentPolicy();

    @Override
    @RequiredUIAccess
    protected void doAction() {
        DocCommentPanel javaDocPanel = myJavaDocPanel;
        int policy = javaDocPanel != null ? javaDocPanel.getPolicy() : getDocCommentPolicy();
        invokeRefactoring(new PushDownProcessor<>(myClass, getSelectedMemberInfos(), new DocCommentPolicy(policy)));
    }
}
