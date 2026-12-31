// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.BookmarksManagerImpl;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.localize.LocalizeValue;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.image.Image;

abstract class NodeMoveAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    private final boolean myNext;

    protected NodeMoveAction(LocalizeValue text, Image icon, boolean next) {
        super(text, LocalizeValue.empty(), icon);
        myNext = next;
    }

    @Override
    public void update(AnActionEvent e) {
        boolean enabled = process(e, myNext, false);
        e.getPresentation().setEnabled(enabled);
        e.getPresentation().setVisible(enabled || !e.isFromContextMenu() || process(e, !myNext, false));
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        process(e, myNext, true);
    }

    private static boolean process(AnActionEvent event, boolean next, boolean perform) {
        BookmarksView view = BookmarkActionUtil.getView(event);
        AbstractTreeNode<?> node1 = BookmarkActionUtil.getSingleNode(event);
        if (view == null || node1 == null) {
            return false;
        }
        AbstractTreeNode<?> node2 = view.getSibling(node1, next);
        BookmarksManagerImpl manager = (BookmarksManagerImpl) BookmarksManager.getInstance(view.getProject());
        if (node1 instanceof GroupNode groupNode1 && node2 instanceof GroupNode groupNode2) {
            BookmarkGroup group1 = groupNode1.getValue();
            BookmarkGroup group2 = groupNode2.getValue();
            if (group1.isDefault() || group2.isDefault()) {
                return false;
            }
            if (perform) {
                manager.move(group1, group2);
            }
            return true;
        }
        if (node1 instanceof BookmarkNode<?> bookmarkNode1 && node2 instanceof BookmarkNode<?> bookmarkNode2) {
            BookmarkGroup group = bookmarkNode1.getBookmarkGroup();
            if (group == null || group != bookmarkNode2.getBookmarkGroup()) {
                return false;
            }
            if (perform) {
                manager.move(group, bookmarkNode1.getValue(), bookmarkNode2.getValue());
            }
            return true;
        }
        return false;
    }
}
