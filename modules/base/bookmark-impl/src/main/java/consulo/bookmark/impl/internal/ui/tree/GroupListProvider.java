// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.BookmarksListProvider;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.ui.GroupRenameDialog;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ExtensionImpl
public class GroupListProvider implements BookmarksListProvider {
    private final Project myProject;

    @Inject
    public GroupListProvider(Project project) {
        myProject = project;
    }

    @Override
    public int getWeight() {
        return Integer.MAX_VALUE;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    @RequiredReadAction
    public @Nullable AbstractTreeNode<?> createNode() {
        return null;
    }

    @Override
    public LocalizeValue getEditActionText() {
        return BookmarkLocalize.bookmarkGroupRenameActionText();
    }

    @Override
    public boolean canEdit(Object selection) {
        return selection instanceof GroupNode;
    }

    @Override
    @RequiredUIAccess
    public void performEdit(Object selection, Component parent) {
        if (selection instanceof GroupNode node) {
            new GroupRenameDialog(myProject, parent, BookmarksManager.getInstance(myProject), node.getValue()).showAndGetGroup();
        }
    }

    @Override
    public LocalizeValue getDeleteActionText() {
        return BookmarkLocalize.bookmarkGroupDeleteActionText();
    }

    @Override
    public boolean canDelete(List<?> selection) {
        return !selection.isEmpty() && selection.stream().allMatch(it -> it instanceof GroupNode);
    }

    @Override
    @RequiredUIAccess
    public void performDelete(List<?> selection, Component parent) {
        for (Object it : selection) {
            if (it instanceof GroupNode node) {
                node.getValue().remove();
            }
        }
    }
}
