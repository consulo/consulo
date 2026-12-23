/*
 * Copyright 2013-2026 consulo.io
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

import consulo.annotation.access.RequiredReadAction;
import consulo.component.util.Iconable;
import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.classMember.MemberInfoChange;
import consulo.language.editor.refactoring.classMember.MemberInfoChangeListener;
import consulo.language.editor.refactoring.classMember.MemberInfoModel;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.icon.IconDescriptorUpdaters;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.ui.image.ImageEffects;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.StandardColors;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * A table of class members to check for a refactoring, with an optional column which makes a checked member abstract.
 * The uni UI counterpart of {@link AbstractMemberSelectionTable}: the same {@link MemberInfoModel} decides which
 * members are enabled, checked when disabled, abstract and flagged.
 */
public abstract class UnifiedAbstractMemberSelectionTable<T extends PsiElement, M extends MemberInfoBase<T>> {
    private static final int CHECK_COLUMN_WIDTH = 30;
    private static final int ABSTRACT_COLUMN_WIDTH = 100;
    public static final Image EMPTY_OVERRIDE_ICON = AbstractMemberSelectionTable.EMPTY_OVERRIDE_ICON;

    private static final TextAttribute WARNING = new TextAttribute(TextAttribute.STYLE_PLAIN, StandardColors.BLUE, null);

    protected List<M> myMemberInfos;
    protected MemberInfoModel<T, M> myMemberInfoModel;

    private final List<MemberInfoChangeListener<T, M>> myListeners = new ArrayList<>();
    private final MutableFlatDataModel<M> myModel;
    private final Table<M> myTable;

    /**
     * @param abstractColumnHeader the header of the "make abstract" column, empty for none
     */
    @RequiredUIAccess
    protected UnifiedAbstractMemberSelectionTable(
        Collection<M> memberInfos,
        @Nullable MemberInfoModel<T, M> memberInfoModel,
        LocalizeValue abstractColumnHeader
    ) {
        myMemberInfos = new ArrayList<>(memberInfos);
        myMemberInfoModel = memberInfoModel != null ? memberInfoModel : new DefaultMemberInfoModel<>();

        myModel = FlatDataModel.of(myMemberInfos);
        myTable = Table.create(myModel);
        myTable.setAllowMultipleSelect(true);
        myTable.setSpeedSearchConverter(MemberInfoBase::getDisplayName);

        myTable.addColumn(LocalizeValue.empty(), this::isMemberInfoSelected)
            .setWidth(CHECK_COLUMN_WIDTH)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()), false)
            ))
            .setEditor(new TableItemEditor<>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<Boolean> createComponent(M memberInfo) {
                    return CheckBox.create(LocalizeValue.empty(), memberInfo.isChecked());
                }

                @Override
                @RequiredUIAccess
                public void commit(M memberInfo, @Nullable Boolean value) {
                    memberInfo.setChecked(Boolean.TRUE.equals(value));
                    fireMemberInfoChange(Collections.singletonList(memberInfo));
                    redraw();
                }

                @Override
                public boolean isEditable(M memberInfo) {
                    return myMemberInfoModel.isMemberEnabled(memberInfo);
                }
            });

        myTable.addColumn(RefactoringLocalize.memberColumn(), memberInfo -> memberInfo)
            .setRenderer((presentation, item) -> {
                M memberInfo = item.getValue();
                if (memberInfo == null) {
                    return;
                }
                presentation.withIcon(ImageEffects.appendRight(
                    ImageEffects.appendRight(getMemberIcon(memberInfo, 0), Image.empty(Image.DEFAULT_ICON_SIZE)),
                    getOverrideIcon(memberInfo)
                ));
                String tooltip = myMemberInfoModel.getTooltipText(memberInfo);
                if (tooltip != null) {
                    presentation.withTooltip(LocalizeValue.of(tooltip));
                }
                presentation.append(memberInfo.getDisplayName(), getNameAttribute(memberInfo));
            });

        if (abstractColumnHeader.isNotEmpty()) {
            myTable.addColumn(abstractColumnHeader, memberInfo -> getAbstractColumnValue(memberInfo) instanceof Boolean value ? value : null)
                .setWidth(ABSTRACT_COLUMN_WIDTH)
                .setResizable(false)
                .setRenderer(ComponentItemRenderer.reusable(
                    () -> DockLayout.create().center(CheckBox.create(LocalizeValue.empty())),
                    (holder, item) -> {
                        // a member which cannot be abstract shows no box - the holder paints nothing for a hidden one
                        Boolean value = item.getValue();
                        holder.forEachChild(child -> {
                            if (child instanceof CheckBox checkBox) {
                                checkBox.setVisible(value != null);
                                checkBox.setValue(Boolean.TRUE.equals(value), false);
                            }
                        });
                    }
                ))
                .setEditor(new TableItemEditor<>() {
                    @Override
                    @RequiredUIAccess
                    public ValueComponent<Boolean> createComponent(M memberInfo) {
                        return CheckBox.create(LocalizeValue.empty(), memberInfo.isToAbstract());
                    }

                    @Override
                    @RequiredUIAccess
                    public void commit(M memberInfo, @Nullable Boolean value) {
                        memberInfo.setToAbstract(Boolean.TRUE.equals(value));
                        fireMemberInfoChange(Collections.singletonList(memberInfo));
                        redraw();
                    }

                    @Override
                    public boolean isEditable(M memberInfo) {
                        return isAbstractColumnEditable(memberInfo);
                    }
                });
        }
    }

    public Table<M> getComponent() {
        return myTable;
    }

    private TextAttribute getNameAttribute(M memberInfo) {
        if (!myMemberInfoModel.isMemberEnabled(memberInfo)) {
            return TextAttribute.GRAYED;
        }
        int problem = myMemberInfoModel.checkForProblems(memberInfo);
        if (problem == MemberInfoModel.ERROR) {
            return TextAttribute.ERROR;
        }
        if (problem == MemberInfoModel.WARNING) {
            return WARNING;
        }
        return TextAttribute.REGULAR;
    }

    public Collection<M> getSelectedMemberInfos() {
        List<M> list = new ArrayList<>(myMemberInfos.size());
        for (M info : myMemberInfos) {
            if (isMemberInfoSelected(info)) {
                list.add(info);
            }
        }
        return list;
    }

    private boolean isMemberInfoSelected(M info) {
        boolean memberEnabled = myMemberInfoModel.isMemberEnabled(info);
        return (memberEnabled && info.isChecked()) || (!memberEnabled && myMemberInfoModel.isCheckedWhenDisabled(info));
    }

    public MemberInfoModel<T, M> getMemberInfoModel() {
        return myMemberInfoModel;
    }

    public void setMemberInfoModel(MemberInfoModel<T, M> memberInfoModel) {
        myMemberInfoModel = memberInfoModel;
    }

    /**
     * Shows the members again after their state changed outside the table.
     */
    @RequiredUIAccess
    public void fireExternalDataChange() {
        redraw();
    }

    @RequiredUIAccess
    public void redraw() {
        for (M memberInfo : myMemberInfos) {
            myModel.update(memberInfo);
        }
    }

    @RequiredUIAccess
    public void setMemberInfos(Collection<M> memberInfos) {
        myMemberInfos = new ArrayList<>(memberInfos);
        fireMemberInfoChange(memberInfos);
        myModel.replaceAll(myMemberInfos);
    }

    public void addMemberInfoChangeListener(MemberInfoChangeListener<T, M> listener) {
        myListeners.add(listener);
    }

    protected void fireMemberInfoChange(Collection<M> changedMembers) {
        MemberInfoChange<T, M> event = new MemberInfoChange<>(changedMembers);
        for (MemberInfoChangeListener<T, M> listener : myListeners) {
            listener.memberInfoChanged(event);
        }
    }

    /**
     * The value of the "make abstract" column: a checked or unchecked box, or null for none.
     */
    protected abstract @Nullable Object getAbstractColumnValue(M memberInfo);

    protected abstract boolean isAbstractColumnEditable(M memberInfo);

    protected abstract Image getOverrideIcon(M memberInfo);

    @RequiredReadAction
    protected Image getMemberIcon(M memberInfo, @Iconable.IconFlags int flags) {
        return IconDescriptorUpdaters.getIcon(memberInfo.getMember(), flags);
    }
}
