/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.memberPullUp;

import consulo.disposer.Disposable;
import consulo.language.editor.refactoring.classMember.AbstractMemberInfoStorage;
import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.classMember.MemberInfoChange;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.refactoring.ui.UnifiedAbstractMemberSelectionTable;
import consulo.language.editor.refactoring.ui.UnifiedMemberSelectionPanelBase;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.usage.UsageViewUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Chooses the super class to pull members up to, and the members to pull.
 */
public abstract class PullUpDialogBase<Storage extends AbstractMemberInfoStorage<Member, Class, MemberInfo>,
    MemberInfo extends MemberInfoBase<Member>,
    Member extends PsiElement,
    Class extends PsiElement> extends RefactoringDialogDescriptor {
    protected @Nullable UnifiedMemberSelectionPanelBase<Member, MemberInfo, UnifiedAbstractMemberSelectionTable<Member, MemberInfo>> myMemberSelectionPanel;
    protected MemberInfoModel<Member, MemberInfo> myMemberInfoModel;
    protected final Class myClass;
    protected final List<Class> mySuperClasses;
    protected final Storage myMemberInfoStorage;
    protected List<MemberInfo> myMemberInfos;
    private @Nullable Class mySuperClass;

    public PullUpDialogBase(Project project, Class aClass, List<Class> superClasses, Storage memberInfoStorage, LocalizeValue title) {
        super(project, title);
        myClass = aClass;
        mySuperClasses = superClasses;
        myMemberInfoStorage = memberInfoStorage;
        myMemberInfos = myMemberInfoStorage.getClassMemberInfos(aClass);
    }

    public @Nullable Class getSuperClass() {
        return mySuperClass;
    }

    public List<MemberInfo> getSelectedMemberInfos() {
        List<MemberInfo> list = new ArrayList<>(myMemberInfos.size());
        for (MemberInfo info : myMemberInfos) {
            if (info.isChecked() && myMemberInfoModel.isMemberEnabled(info)) {
                list.add(info);
            }
        }
        return list;
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(700, 500);
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        Class preselection = getPreselection();
        mySuperClass = preselection != null && mySuperClasses.contains(preselection)
            ? preselection
            : mySuperClasses.isEmpty() ? null : mySuperClasses.get(0);
        updateMemberInfo();
        myMemberInfoModel = createMemberInfoModel();
        myMemberInfoModel.memberInfoChanged(new MemberInfoChange<>(myMemberInfos));

        DockLayout panel = DockLayout.create();

        VerticalLayout north = VerticalLayout.create();
        north.add(Label.create(RefactoringLocalize.pullUpMembersTo(UsageViewUtil.getLongName(myClass))));
        ComboBox<Class> classCombo = ComboBox.create(mySuperClasses);
        initClassCombo(classCombo);
        if (mySuperClass != null) {
            classCombo.setValue(mySuperClass);
        }
        classCombo.addValueListener(event -> {
            Class superClass = event.getValue();
            if (superClass == null || superClass == mySuperClass) {
                return;
            }
            mySuperClass = superClass;
            updateMemberInfo();
            superClassChanged();
        });
        north.add(classCombo);
        panel.top(north);

        UnifiedAbstractMemberSelectionTable<Member, MemberInfo> table = createMemberSelectionTable(myMemberInfos);
        table.setMemberInfoModel(myMemberInfoModel);
        table.addMemberInfoChangeListener(myMemberInfoModel);
        myMemberSelectionPanel = new UnifiedMemberSelectionPanelBase<>(RefactoringLocalize.membersToBePulledUp(), table);
        panel.center(myMemberSelectionPanel.getComponent());

        addCustomElementsToCentralPanel(panel);
        return panel;
    }

    /**
     * Sets up the combo box of super classes - its renderer, mostly.
     */
    @RequiredUIAccess
    protected abstract void initClassCombo(ComboBox<Class> classCombo);

    /**
     * Called once the user chose another super class, after {@link #updateMemberInfo()}.
     */
    @RequiredUIAccess
    protected void superClassChanged() {
    }

    protected abstract @Nullable Class getPreselection();

    protected void updateMemberInfo() {
        Class superClass = mySuperClass;
        if (superClass != null) {
            myMemberInfos = myMemberInfoStorage.getIntermediateMemberInfosList(superClass);
        }
    }

    @RequiredUIAccess
    protected void addCustomElementsToCentralPanel(DockLayout panel) {
    }

    @RequiredUIAccess
    protected abstract UnifiedAbstractMemberSelectionTable<Member, MemberInfo> createMemberSelectionTable(List<MemberInfo> infos);

    protected abstract MemberInfoModel<Member, MemberInfo> createMemberInfoModel();
}
