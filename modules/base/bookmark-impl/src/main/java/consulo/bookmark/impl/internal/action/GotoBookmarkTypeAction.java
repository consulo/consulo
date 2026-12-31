// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.navigation.NavigationRunner;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

public class GotoBookmarkTypeAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    private final BookmarkType myType;

    public GotoBookmarkTypeAction(BookmarkType type) {
        super(BookmarkLocalize.gotoBookmarkTypeActionText(type.getMnemonic()));
        myType = type;
        setEnabledInModalContext(true);
    }

    @Override
    public void update(AnActionEvent e) {
        BookmarksManager manager = BookmarkActionUtil.getManager(e);
        e.getPresentation().setEnabledAndVisible(manager != null && manager.getBookmark(myType) != null);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        Bookmark bookmark = BookmarksManager.getInstance(project).getBookmark(myType);
        if (bookmark != null) {
            NavigationRunner.navigate(project, bookmark, true);
        }
    }
}
