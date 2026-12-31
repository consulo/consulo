// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarksListProvider;
import consulo.bookmark.impl.internal.BookmarksListProviderService;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import org.jspecify.annotations.Nullable;

@ActionImpl(id = "BookmarksView.Rename")
public class NodeEditAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public NodeEditAction() {
        super(BookmarkLocalize.bookmarkGroupRenameActionText(), LocalizeValue.empty(), PlatformIconGroup.actionsEdit());
        setEnabledInModalContext(true);
    }

    private static @Nullable BookmarksListProvider findProvider(AnActionEvent e) {
        BookmarksView view = BookmarkActionUtil.getView(e);
        AbstractTreeNode<?> node = BookmarkActionUtil.getSingleNode(e);
        return view == null || node == null ? null : BookmarksListProviderService.findProvider(view.getProject(), it -> it.canEdit(node));
    }

    @Override
    public void update(AnActionEvent e) {
        BookmarksListProvider provider = findProvider(e);
        e.getPresentation().setEnabled(provider != null);
        if (provider != null) {
            e.getPresentation().setText(provider.getEditActionText());
        }
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        BookmarksListProvider provider = findProvider(e);
        AbstractTreeNode<?> node = BookmarkActionUtil.getSingleNode(e);
        if (provider != null && node != null) {
            provider.performEdit(node, e.getRequiredData(BookmarksView.BOOKMARKS_VIEW).getTree());
        }
    }
}
