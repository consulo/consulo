// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ActionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

@ActionImpl(id = "ToggleBookmarkWithMnemonic")
public class ChooseBookmarkTypeAction extends ContextBookmarkAction {
    public ChooseBookmarkTypeAction() {
        super(BookmarkLocalize.actionBookmarkToggleWithMnemonicText(), BookmarkLocalize.actionBookmarkToggleDescription());
    }

    @Override
    protected void update(Presentation presentation, Context context, AnActionEvent event) {
        Bookmark bookmark = context.single();
        presentation.setEnabledAndVisible(bookmark != null);
        BookmarkType type = bookmark == null ? null : context.manager().getType(bookmark);
        if (type == null) {
            presentation.setText(BookmarkLocalize.mnemonicChooserBookmarkCreateActionText());
        }
        else if (type == BookmarkType.DEFAULT) {
            presentation.setText(BookmarkLocalize.mnemonicChooserMnemonicAssignActionText());
        }
        else {
            presentation.setText(BookmarkLocalize.mnemonicChooserMnemonicChangeActionText());
        }
    }

    @Override
    @RequiredUIAccess
    protected void perform(Context context) {
        Bookmark bookmark = context.single();
        if (bookmark != null) {
            BookmarkTypeChooser.show(context.manager(), bookmark, context.dataContext());
        }
    }
}
