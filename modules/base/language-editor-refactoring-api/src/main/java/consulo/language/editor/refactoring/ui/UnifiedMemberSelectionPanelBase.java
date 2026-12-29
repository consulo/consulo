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

import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.ScrollableLayout;

/**
 * A titled, scrolling {@link UnifiedAbstractMemberSelectionTable} - the uni UI counterpart of
 * {@link MemberSelectionPanelBase}.
 */
public class UnifiedMemberSelectionPanelBase<Member extends PsiElement,
    MemberInfo extends MemberInfoBase<Member>,
    Table extends UnifiedAbstractMemberSelectionTable<Member, MemberInfo>> {
    private final Table myTable;
    private final LabeledLayout myComponent;

    @RequiredUIAccess
    public UnifiedMemberSelectionPanelBase(LocalizeValue title, Table table) {
        myTable = table;
        myComponent = LabeledLayout.create(title, ScrollableLayout.create(table.getComponent()), LabeledLayoutStyle.NO_INDENT);
    }

    public Table getTable() {
        return myTable;
    }

    public Component getComponent() {
        return myComponent;
    }
}
