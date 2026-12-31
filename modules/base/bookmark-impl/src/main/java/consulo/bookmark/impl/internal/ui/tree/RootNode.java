// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksListProvider;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.BookmarksListProviderService;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.AbstractTreeNodeCache;
import consulo.ui.ex.tree.PresentationData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class RootNode extends AbstractTreeNode<BookmarksView> {
    private final AbstractTreeNodeCache<BookmarkGroup, GroupNode> myCache =
        new AbstractTreeNodeCache<>(this, group -> new GroupNode(myProject, group));

    public RootNode(BookmarksView view) {
        super(view.getProject(), view);
    }

    @RequiredReadAction
    private List<AbstractTreeNode> getExtra() {
        List<AbstractTreeNode> nodes = new ArrayList<>();
        for (BookmarksListProvider provider : BookmarksListProviderService.getProviders(myProject)) {
            AbstractTreeNode<?> node = provider.createNode();
            if (node != null) {
                node.setParent(this);
                nodes.add(node);
            }
        }
        return nodes;
    }

    private static boolean anyLineBookmark(BookmarkGroup group) {
        return group.getBookmarks().stream().anyMatch(LineBookmark.class::isInstance);
    }

    @Override
    @RequiredReadAction
    public Collection<AbstractTreeNode> getChildren() {
        boolean isPopup = getValue().isPopup();
        List<BookmarkGroup> groups = new ArrayList<>(BookmarksManager.getInstance(myProject).getGroups());
        if (isPopup) {
            groups.removeIf(group -> !anyLineBookmark(group));
        }
        List<AbstractTreeNode> nodes = new ArrayList<>(myCache.getNodes(groups));
        if (!isPopup) {
            nodes.addAll(getExtra());
        }
        else if (nodes.size() == 1) {
            return nodes.getFirst().getChildren();
        }
        return nodes;
    }

    @Override
    protected void update(PresentationData presentation) {
    }
}
