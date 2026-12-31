// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.application.dumb.DumbAware;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnSeparator;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

class ContextMenuActionGroup extends ActionGroup implements DumbAware {
    private final BookmarksView myView;

    ContextMenuActionGroup(BookmarksView view) {
        myView = view;
    }

    private static void addGroup(List<AnAction> actions, String id) {
        AnAction action = ActionManager.getInstance().getAction(id);
        if (action != null) {
            actions.add(action);
        }
    }

    @Override
    public AnAction[] getChildren(@Nullable AnActionEvent e) {
        List<AbstractTreeNode<?>> nodes = myView.getSelectedNodes();
        // Sub-item of a folder bookmark
        boolean isFolderItem = !nodes.isEmpty()
            && nodes.stream().allMatch(it -> it instanceof ProjectViewNode<?> && !(it instanceof BookmarkNode<?>));
        List<AnAction> actions = new ArrayList<>();
        if (isFolderItem) {
            addGroup(actions, "ProjectViewPopupMenu");
        }
        else {
            // Bookmark item
            addGroup(actions, "Bookmarks.ToolWindow.PopupMenu");
            if (!(myView.getSelectedNode() instanceof GroupNode)) {
                // Not a bookmark group: add some project view context menu actions
                actions.add(AnSeparator.create());
                addGroup(actions, "ProjectViewPopupMenuRunGroup");
                actions.add(AnSeparator.create());
                addGroup(actions, "VersionControlsGroup");
            }
        }
        return actions.toArray(AnAction.EMPTY_ARRAY);
    }
}
