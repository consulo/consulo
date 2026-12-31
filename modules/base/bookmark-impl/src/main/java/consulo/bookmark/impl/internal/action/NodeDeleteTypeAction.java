// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

import java.util.List;

@ActionImpl(id = "BookmarksView.DeleteType")
public class NodeDeleteTypeAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public NodeDeleteTypeAction() {
        super(BookmarkLocalize.actionDeleteMnemonicText());
        setEnabledInModalContext(true);
    }

    @Override
    public void update(AnActionEvent e) {
        BookmarksManager manager = BookmarkActionUtil.getManager(e);
        List<AbstractTreeNode<?>> nodes = BookmarkActionUtil.getNodes(e.getDataContext());
        boolean enabled = manager != null && !nodes.isEmpty();
        for (AbstractTreeNode<?> node : nodes) {
            BookmarkType type = enabled && node.getValue() instanceof Bookmark bookmark ? manager.getType(bookmark) : null;
            enabled &= type != null && type != BookmarkType.DEFAULT;
        }
        e.getPresentation().setEnabledAndVisible(enabled);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        BookmarksManager manager = BookmarksManager.getInstance(e.getRequiredData(Project.KEY));
        for (AbstractTreeNode<?> node : BookmarkActionUtil.getNodes(e.getDataContext())) {
            if (node.getValue() instanceof Bookmark bookmark) {
                manager.setType(bookmark, BookmarkType.DEFAULT);
            }
        }
    }
}
