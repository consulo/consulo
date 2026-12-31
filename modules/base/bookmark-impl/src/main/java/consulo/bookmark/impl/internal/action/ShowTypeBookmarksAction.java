// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.ui.BookmarksPopup;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

@ActionImpl(id = "ShowTypeBookmarks")
public class ShowTypeBookmarksAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public ShowTypeBookmarksAction() {
        super(BookmarkLocalize.actionShowTypeBookmarksText());
    }

    @Override
    public void update(AnActionEvent e) {
        BookmarksManager manager = BookmarkActionUtil.getManager(e);
        e.getPresentation().setEnabled(manager != null && !manager.getAssignedTypes().isEmpty());
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        BookmarksPopup.showTypeBookmarks(e.getRequiredData(Project.KEY));
    }
}
