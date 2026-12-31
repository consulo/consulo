// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

@ActionImpl(id = "BookmarksView.DefaultGroup")
public class ToggleDefaultGroupAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public ToggleDefaultGroupAction() {
        super(BookmarkLocalize.defaultBookmarkGroupMarkActionText());
    }

    @Override
    public void update(AnActionEvent e) {
        boolean isGroup = BookmarkActionUtil.getSingleNode(e) instanceof GroupNode;
        e.getPresentation().setEnabledAndVisible(isGroup);
        if (isGroup) {
            BookmarkGroup group = ((GroupNode) BookmarkActionUtil.getSingleNode(e)).getValue();
            e.getPresentation().setText(
                group.isDefault() ? BookmarkLocalize.defaultBookmarkGroupUnmarkActionText() : BookmarkLocalize.defaultBookmarkGroupMarkActionText()
            );
        }
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        if (BookmarkActionUtil.getSingleNode(e) instanceof GroupNode node) {
            node.getValue().setDefault(!node.getValue().isDefault());
        }
    }
}
