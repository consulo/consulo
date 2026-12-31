// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.dataContext.DataContext;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.DeleteProvider;

import java.util.List;

public class BookmarksDeleteProvider implements DeleteProvider {
    @Override
    @RequiredUIAccess
    public void deleteElement(DataContext dataContext) {
        BookmarksView view = dataContext.getData(BookmarksView.BOOKMARKS_VIEW);
        if (view != null) {
            NodeDeleteAction.deleteSelectedNodes(BookmarkActionUtil.getNodes(dataContext), view);
        }
    }

    @Override
    public boolean canDeleteElement(DataContext dataContext) {
        List<AbstractTreeNode<?>> nodes = BookmarkActionUtil.getNodes(dataContext);
        return !nodes.isEmpty() && nodes.stream().allMatch(it -> it instanceof BookmarkNode<?>);
    }
}
