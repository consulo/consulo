// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.impl.internal.ui.BookmarksPopup;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

@ActionImpl(id = "ShowBookmarks")
public class ShowLineBookmarksAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public ShowLineBookmarksAction() {
        super(BookmarkLocalize.showLineBookmarksActionText(), BookmarkLocalize.actionBookmarksShowDescription());
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(e.hasData(Project.KEY));
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        BookmarksPopup.showBookmarks(e.getRequiredData(Project.KEY));
    }
}
