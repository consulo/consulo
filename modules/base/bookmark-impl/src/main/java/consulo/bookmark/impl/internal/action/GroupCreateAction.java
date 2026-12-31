// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.impl.internal.ui.GroupCreateDialog;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

@ActionImpl(id = "BookmarksView.Create")
public class GroupCreateAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public GroupCreateAction() {
        super(BookmarkLocalize.actionGroupCreateText(), LocalizeValue.empty(), PlatformIconGroup.generalAdd());
        setEnabledInModalContext(true);
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(BookmarkActionUtil.getView(e) != null);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        BookmarksView view = e.getRequiredData(BookmarksView.BOOKMARKS_VIEW);
        Project project = view.getProject();
        new GroupCreateDialog(project, view.getTree(), BookmarksManager.getInstance(project)).showAndGetGroup(false);
    }
}
