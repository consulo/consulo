// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;

@ActionImpl(id = "BookmarksView.ChooseType")
public class NodeChooseTypeAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    public NodeChooseTypeAction() {
        super(BookmarkLocalize.mnemonicChooserMnemonicChangeActionText());
        setEnabledInModalContext(true);
    }

    @Override
    public void update(AnActionEvent e) {
        BookmarksManager manager = BookmarkActionUtil.getManager(e);
        Bookmark bookmark = BookmarkActionUtil.getSingleBookmark(e);
        BookmarkType type = manager == null || bookmark == null ? null : manager.getType(bookmark);
        e.getPresentation().setEnabledAndVisible(type != null);
        e.getPresentation().setText(
            type == BookmarkType.DEFAULT
                ? BookmarkLocalize.mnemonicChooserMnemonicAssignActionText()
                : BookmarkLocalize.mnemonicChooserMnemonicChangeActionText()
        );
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Bookmark bookmark = BookmarkActionUtil.getSingleBookmark(e);
        if (bookmark != null) {
            BookmarkTypeChooser.show(BookmarksManager.getInstance(e.getRequiredData(Project.KEY)), bookmark, e.getDataContext());
        }
    }
}
