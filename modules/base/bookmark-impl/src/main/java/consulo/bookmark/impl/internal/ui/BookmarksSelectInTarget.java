// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.view.SelectInContext;
import consulo.project.ui.view.SelectInTarget;
import consulo.project.ui.view.StandardTargetWeights;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import jakarta.inject.Inject;

@ExtensionImpl
public class BookmarksSelectInTarget implements SelectInTarget, DumbAware {
    private final Project myProject;

    @Inject
    public BookmarksSelectInTarget(Project project) {
        myProject = project;
    }

    @Override
    public LocalizeValue getActionText() {
        return BookmarkLocalize.selectInTargetName();
    }

    @Override
    public String getToolWindowId() {
        return ToolWindowId.BOOKMARKS;
    }

    @Override
    public float getWeight() {
        return StandardTargetWeights.FAVORITES_WEIGHT;
    }

    @Override
    @RequiredReadAction
    public boolean canSelect(SelectInContext context) {
        VirtualFile file = context.getVirtualFile();
        for (Bookmark bookmark : BookmarksManager.getInstance(myProject).getBookmarks()) {
            if (bookmark instanceof FileBookmark fileBookmark && VirtualFileUtil.isAncestor(fileBookmark.getFile(), file, false)) {
                return true;
            }
        }
        return false;
    }

    @Override
    @RequiredUIAccess
    public void selectIn(SelectInContext context, boolean requestFocus) {
        ToolWindow window = ToolWindowManager.getInstance(myProject).getToolWindow(ToolWindowId.BOOKMARKS);
        if (window == null) {
            return;
        }
        Runnable select = () -> {
            Content content = window.getContentManager().getSelectedContent();
            BookmarksView view = content == null ? null : content.getUserData(BookmarksView.BOOKMARKS_VIEW);
            if (view != null) {
                view.select(context.getVirtualFile());
            }
        };
        if (requestFocus) {
            window.activate(select);
        }
        else {
            window.show(select);
        }
    }
}
