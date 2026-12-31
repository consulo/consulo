// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.bookmark.BookmarkType;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;

public abstract class ToggleBookmarkTypeAction extends ContextBookmarkAction {
    private final BookmarkType myType;

    protected ToggleBookmarkTypeAction(BookmarkType type) {
        super(BookmarkLocalize.bookmarkTypeToggleActionText(type.getMnemonic()));
        myType = type;
    }

    @Override
    protected void update(Presentation presentation, Context context, AnActionEvent event) {
        presentation.setEnabledAndVisible(context.bookmark() != null);
    }

    @Override
    @RequiredUIAccess
    protected void perform(Context context) {
        if (context.bookmark() != null) {
            context.manager().toggle(context.bookmark(), myType);
        }
    }
}
