// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionRef;
import consulo.bookmark.BookmarksListProvider;
import consulo.bookmark.impl.internal.BookmarkRemember;
import consulo.bookmark.impl.internal.BookmarksListProviderService;
import consulo.bookmark.impl.internal.BookmarksViewStateComponent;
import consulo.bookmark.impl.internal.state.BookmarksViewState;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.impl.internal.ui.tree.FileNode;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

import java.util.List;

@ActionImpl(id = "BookmarksView.Delete", shortcutFrom = @ActionRef(id = "$Delete"))
public class NodeDeleteAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public NodeDeleteAction() {
        super(BookmarkLocalize.bookmarkDeleteActionText());
        setEnabledInModalContext(true);
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(false);
        BookmarksView view = BookmarkActionUtil.getView(e);
        List<AbstractTreeNode<?>> nodes = BookmarkActionUtil.getNodes(e.getDataContext());
        if (view == null || nodes.isEmpty()) {
            return;
        }
        BookmarksListProvider provider = BookmarksListProviderService.findProvider(view.getProject(), it -> it.canDelete(nodes));
        if (provider != null) {
            e.getPresentation().setText(provider.getDeleteActionText());
            e.getPresentation().setEnabledAndVisible(true);
        }
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        deleteSelectedNodes(BookmarkActionUtil.getNodes(e.getDataContext()), e.getRequiredData(BookmarksView.BOOKMARKS_VIEW));
    }

    private static boolean askBeforeDeleting(BookmarksViewState state, List<AbstractTreeNode<?>> nodes) {
        if (!state.askBeforeDeletingLists || nodes.isEmpty()) {
            return false;
        }
        if (nodes.size() > 1) {
            return true;
        }
        AbstractTreeNode<?> node = nodes.getFirst();
        // what is in a folder is not counted
        if (node instanceof GroupNode groupNode) {
            return groupNode.getValue().getBookmarks().size() > 1;
        }
        return node instanceof FileNode fileNode && fileNode.getChildren().size() > 1;
    }

    @RequiredUIAccess
    static void deleteSelectedNodes(List<AbstractTreeNode<?>> nodes, BookmarksView view) {
        BookmarksViewState state = BookmarksViewStateComponent.getState(view.getProject());
        if (!askBeforeDeleting(state, nodes)) {
            performDelete(nodes, view);
            return;
        }

        LocalizeValue title;
        LocalizeValue message;
        if (nodes.size() == 1 && nodes.getFirst() instanceof FileNode node) {
            title = BookmarkLocalize.dialogMessageDeleteSingleNodeTitle();
            message = BookmarkLocalize.dialogMessageDeleteSingleNode(node.getChildren().size(), node.getVirtualFile().getName());
        }
        else if (nodes.size() == 1 && nodes.getFirst() instanceof GroupNode node) {
            title = BookmarkLocalize.dialogMessageDeleteSingleListTitle();
            message = BookmarkLocalize.dialogMessageDeleteSingleList(node.getValue().getName());
        }
        else if (nodes.stream().allMatch(GroupNode.class::isInstance)) {
            title = BookmarkLocalize.dialogMessageDeleteMultipleListsTitle();
            message = BookmarkLocalize.dialogMessageDeleteMultipleLists();
        }
        else {
            title = BookmarkLocalize.dialogMessageDeleteMultipleNodesTitle();
            message = BookmarkLocalize.dialogMessageDeleteMultipleNodes();
        }

        MessageBoxBuilder.<Boolean>create()
            .id("bookmarks.delete")
            .asWarning()
            .title(title)
            .text(message)
            .button(MessageButtonRole.YES, BookmarkLocalize.dialogMessageDeleteButton(), true)
            .asDefaultButton()
            .button(MessageButtonRole.CANCEL, CommonLocalize.buttonCancel(), false)
            .asExitButton()
            .remember(new BookmarkRemember(() -> !state.askBeforeDeletingLists, () -> state.askBeforeDeletingLists = false))
            .showAsync(view.getTree())
            .thenAccept(delete -> {
                if (delete) {
                    performDelete(nodes, view);
                }
            });
    }

    @RequiredUIAccess
    private static void performDelete(List<AbstractTreeNode<?>> nodes, BookmarksView view) {
        BookmarksListProvider provider = BookmarksListProviderService.findProvider(view.getProject(), it -> it.canDelete(nodes));
        if (provider != null) {
            provider.performDelete(nodes, view.getTree());
        }
    }
}
