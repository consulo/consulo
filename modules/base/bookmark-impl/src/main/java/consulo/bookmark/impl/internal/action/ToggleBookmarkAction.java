// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.annotation.component.ActionParentRef;
import consulo.annotation.component.ActionRef;
import consulo.annotation.component.ActionRefAnchor;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.impl.internal.ui.GroupSelectDialog;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.codeEditor.Editor;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

import java.util.List;

@ActionImpl(
    id = "ToggleBookmark",
    parents = @ActionParentRef(value = @ActionRef(id = "TouchBarDefault_cmd"), anchor = ActionRefAnchor.LAST)
)
public class ToggleBookmarkAction extends ContextBookmarkAction {
    public ToggleBookmarkAction() {
        super(BookmarkLocalize.actionBookmarkToggleText(), BookmarkLocalize.actionBookmarkToggleDescription());
    }

    @Override
    protected void update(Presentation presentation, Context context, AnActionEvent event) {
        if (context.bookmarks() != null) {
            presentation.setEnabledAndVisible(true);
            presentation.setText(BookmarkLocalize.bookmarkAddMultipleActionText());
            return;
        }
        Bookmark bookmark = context.bookmark();
        presentation.setEnabledAndVisible(bookmark != null);
        if (!event.isFromContextMenu()) {
            presentation.setText(BookmarkLocalize.actionBookmarkToggleText());
        }
        else if (bookmark != null && context.manager().getType(bookmark) != null) {
            presentation.setText(BookmarkLocalize.bookmarkDeleteActionText());
        }
        else {
            presentation.setText(BookmarkLocalize.bookmarkAddActionText());
        }
    }

    @Override
    @RequiredUIAccess
    protected void perform(Context context) {
        List<Bookmark> bookmarks = context.bookmarks();
        if (bookmarks != null) {
            addMultipleBookmarks(context, bookmarks);
        }
        else if (context.bookmark() != null) {
            addSingleBookmark(context, context.bookmark());
        }
    }

    @RequiredUIAccess
    private static void addSingleBookmark(Context context, Bookmark bookmark) {
        BookmarkType type = context.manager().getType(bookmark);
        context.manager().toggle(bookmark, type == null ? BookmarkType.DEFAULT : type);
        Editor editor = context.dataContext().getData(Editor.KEY);
        String selectedText = editor == null ? null : editor.getSelectionModel().getSelectedText();
        if (selectedText != null && !selectedText.isBlank()) {
            for (BookmarkGroup group : context.manager().getGroups(bookmark)) {
                group.setDescription(bookmark, selectedText);
            }
        }
    }

    @RequiredUIAccess
    private static void addMultipleBookmarks(Context context, List<Bookmark> bookmarks) {
        new GroupSelectDialog(context.project(), null, context.manager(), context.manager().getGroups())
            .showAndGetGroup(false)
            .thenAccept(group -> bookmarks.forEach(bookmark -> group.add(bookmark, BookmarkType.DEFAULT)));
    }
}
