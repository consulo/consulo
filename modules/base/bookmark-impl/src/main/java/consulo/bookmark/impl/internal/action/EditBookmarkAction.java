// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.impl.internal.ui.tree.BookmarkListProvider;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

import java.util.List;

@ActionImpl(id = "EditBookmark")
public class EditBookmarkAction extends ContextBookmarkAction {
    public EditBookmarkAction() {
        super(BookmarkLocalize.actionBookmarkEditDescription(), BookmarkLocalize.actionBookmarkEditDescriptionDescription());
    }

    @Override
    protected void update(Presentation presentation, Context context, AnActionEvent event) {
        Bookmark bookmark = context.single();
        presentation.setEnabledAndVisible(bookmark != null && context.manager().getType(bookmark) != null);
    }

    @Override
    @RequiredUIAccess
    protected void perform(Context context) {
        Bookmark bookmark = context.single();
        List<BookmarkGroup> groups = bookmark == null ? List.of() : context.manager().getGroups(bookmark);
        if (!groups.isEmpty()) {
            BookmarkListProvider.performEdit(groups.getFirst(), bookmark, context.dataContext().getData(Component.KEY));
        }
    }
}
