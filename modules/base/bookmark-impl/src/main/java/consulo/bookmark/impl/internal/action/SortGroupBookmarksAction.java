// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.BookmarksManagerImpl;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

import java.util.LinkedHashSet;
import java.util.Set;

@ActionImpl(id = "BookmarksView.SortGroupBookmarks")
public class SortGroupBookmarksAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public SortGroupBookmarksAction() {
        super(BookmarkLocalize.actionSortGroupBookmarksText());
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(!getSelectedGroups(e).isEmpty());
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        BookmarksManagerImpl manager = (BookmarksManagerImpl) BookmarksManager.getInstance(e.getRequiredData(Project.KEY));
        getSelectedGroups(e).forEach(manager::sort);
    }

    private static Set<BookmarkGroup> getSelectedGroups(AnActionEvent event) {
        Set<BookmarkGroup> groups = new LinkedHashSet<>();
        for (AbstractTreeNode<?> node : BookmarkActionUtil.getNodes(event.getDataContext())) {
            for (Object it = node; it instanceof AbstractTreeNode<?> treeNode; it = treeNode.getParent()) {
                if (it instanceof GroupNode groupNode) {
                    groups.add(groupNode.getValue());
                }
            }
        }
        return groups;
    }
}
