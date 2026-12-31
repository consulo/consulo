// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

@ActionImpl(id = "AddAnotherBookmark")
public class AddAnotherBookmarkAction extends ContextBookmarkAction {
    public AddAnotherBookmarkAction() {
        super(BookmarkLocalize.actionAddAnotherBookmarkText());
    }

    private static boolean isAdded(Context context) {
        Bookmark bookmark = context.single();
        return bookmark != null && !(bookmark instanceof LineBookmark) && context.manager().getType(bookmark) != null;
    }

    @Override
    protected void update(Presentation presentation, Context context, AnActionEvent event) {
        presentation.setEnabledAndVisible(isAdded(context));
    }

    @Override
    @RequiredUIAccess
    protected void perform(Context context) {
        Bookmark bookmark = context.single();
        if (bookmark != null && isAdded(context)) {
            BookmarkType type = context.manager().getType(bookmark);
            context.manager().add(bookmark, type == null ? BookmarkType.DEFAULT : type);
        }
    }
}
