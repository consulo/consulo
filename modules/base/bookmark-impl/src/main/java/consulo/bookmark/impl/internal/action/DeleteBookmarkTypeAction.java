// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

@ActionImpl(id = "DeleteMnemonicFromBookmark")
public class DeleteBookmarkTypeAction extends ContextBookmarkAction {
    public DeleteBookmarkTypeAction() {
        super(BookmarkLocalize.actionDeleteMnemonicText());
    }

    @Override
    protected void update(Presentation presentation, Context context, AnActionEvent event) {
        Bookmark bookmark = context.single();
        BookmarkType type = bookmark == null ? null : context.manager().getType(bookmark);
        presentation.setEnabledAndVisible(type != null && type != BookmarkType.DEFAULT);
    }

    @Override
    @RequiredUIAccess
    protected void perform(Context context) {
        Bookmark bookmark = context.single();
        if (bookmark != null) {
            context.manager().setType(bookmark, BookmarkType.DEFAULT);
        }
    }
}
