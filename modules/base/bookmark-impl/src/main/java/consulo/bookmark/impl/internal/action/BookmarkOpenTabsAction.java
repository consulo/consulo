// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.BookmarksManagerImpl;
import consulo.bookmark.impl.internal.ui.GroupCreateDialog;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.fileEditor.FileEditorManager;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.virtualFileSystem.VirtualFile;

import java.util.List;

@ActionImpl(id = "BookmarkOpenTabs")
public class BookmarkOpenTabsAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public BookmarkOpenTabsAction() {
        super(BookmarkLocalize.actionBookmarkOpenTabsText());
    }

    @Override
    public void update(AnActionEvent e) {
        Project project = e.getData(Project.KEY);
        e.getPresentation().setVisible(project != null);
        e.getPresentation().setEnabled(project != null && FileEditorManager.getInstance(project).getOpenFiles().length > 0);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        BookmarksManagerImpl manager = (BookmarksManagerImpl) BookmarksManager.getInstance(project);
        List<VirtualFile> files = List.of(FileEditorManager.getInstance(project).getOpenFiles());
        new GroupCreateDialog(project, null, manager).showAndGetGroup(false).thenAccept(group -> manager.dragAddInto(group, files));
    }
}
