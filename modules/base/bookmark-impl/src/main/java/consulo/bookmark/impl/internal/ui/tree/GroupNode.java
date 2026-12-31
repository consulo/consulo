// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkGroupingProvider;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.icon.BookmarkIconGroup;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.AbstractTreeNodeCache;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.tree.PresentationData;
import consulo.virtualFileSystem.VirtualFile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class GroupNode extends AbstractTreeNode<BookmarkGroup> {
    private final AbstractTreeNodeCache<Bookmark, AbstractTreeNode<?>> myCache = new AbstractTreeNodeCache<>(this, Bookmark::createNode);

    private final Map<VirtualFile, FileNode> myGroupingFileNodes = new HashMap<>();

    GroupNode(Project project, BookmarkGroup group) {
        super(project, group);
    }

    public Map<VirtualFile, FileNode> getGroupingFileNodes() {
        return myGroupingFileNodes;
    }

    @Override
    @RequiredReadAction
    public synchronized Collection<AbstractTreeNode> getChildren() {
        List<Bookmark> bookmarks = getValue().getBookmarks();

        // shows line bookmarks only in the popup
        RootNode root = BookmarkNode.parentRootNode(this);
        BookmarksView view = root == null ? null : root.getValue();
        if (view != null && view.isPopup()) {
            bookmarks = bookmarks.stream().filter(LineBookmark.class::isInstance).toList();
        }

        // reuse cached nodes
        List<AbstractTreeNode<?>> nodes = myCache.getNodes(bookmarks);
        for (AbstractTreeNode<?> node : nodes) {
            if (node instanceof BookmarkNode<?> bookmarkNode) {
                bookmarkNode.setBookmarkGroup(getValue());
            }
        }
        for (BookmarkGroupingProvider provider : myProject.getExtensionPoint(BookmarkGroupingProvider.class).getExtensionList()) {
            nodes = provider.prepareGroup(nodes);
        }
        return new ArrayList<>(nodes);
    }

    @Override
    protected void update(PresentationData presentation) {
        String name = getValue().getName();
        presentation.setPresentableText(name); // configure speed search
        presentation.setIcon(BookmarkIconGroup.bookmarkslist());
        if (getValue().isDefault()) {
            presentation.addText(name + "  ", SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
            presentation.addText(BookmarkLocalize.defaultGroupMarker(), SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
    }
}
