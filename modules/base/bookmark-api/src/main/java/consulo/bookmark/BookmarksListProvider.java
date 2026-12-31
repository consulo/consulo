// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.localize.LocalizeValue;
import consulo.navigation.OpenFileDescriptor;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ExtensionAPI(ComponentScope.PROJECT)
public interface BookmarksListProvider {
    int getWeight();

    Project getProject();

    @RequiredReadAction
    @Nullable AbstractTreeNode<?> createNode();

    @RequiredReadAction
    default @Nullable OpenFileDescriptor getDescriptor(AbstractTreeNode<?> node) {
        return null;
    }


    LocalizeValue getEditActionText();

    boolean canEdit(Object selection);

    @RequiredUIAccess
    void performEdit(Object selection, Component parent);


    LocalizeValue getDeleteActionText();

    boolean canDelete(List<?> selection);

    @RequiredUIAccess
    void performDelete(List<?> selection, Component parent);
}
