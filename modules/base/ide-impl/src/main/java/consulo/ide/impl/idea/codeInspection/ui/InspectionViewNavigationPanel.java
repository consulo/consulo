// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.ide.impl.idea.codeInspection.ui;

import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.Indenter;

/**
 * Links to what is in a group.
 *
 * @author Dmitry Batkovich
 */
final class InspectionViewNavigationPanel {
    private InspectionViewNavigationPanel() {
    }

    @RequiredUIAccess
    static Component create(InspectionTreeNode node, InspectionTree tree) {
        VerticalLayout links = VerticalLayout.create();
        for (InspectionTreeNode child : node.getChildren()) {
            links.add(Hyperlink.create(LocalizeValue.of(child.toString()), event -> tree.select(child)));
        }

        VerticalLayout layout = VerticalLayout.create();
        layout.add(Label.create(InspectionLocalize.inspectionsViewSelectInspectionLabel()));
        layout.add(Indenter.indent(links));
        layout.paddingBuilder().allSet(Space.LARGE).apply();
        return ScrollableLayout.create(layout);
    }
}
