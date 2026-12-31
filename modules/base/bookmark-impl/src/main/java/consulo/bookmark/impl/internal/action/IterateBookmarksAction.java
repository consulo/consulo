// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationRunner;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

abstract class IterateBookmarksAction extends ContextBookmarkAction {
    private final boolean myForward;

    protected IterateBookmarksAction(LocalizeValue text, LocalizeValue description, Image icon, boolean forward) {
        super(text, description);
        getTemplatePresentation().setIcon(icon);
        myForward = forward;
    }

    private @Nullable LineBookmark getNextBookmark(Context context) {
        LineBookmark current = context.bookmark() instanceof LineBookmark bookmark ? bookmark : null;
        return context.project().getInstance(NextBookmarkService.class).next(myForward, current);
    }

    @Override
    protected void update(Presentation presentation, Context context, AnActionEvent event) {
        BookmarksView view = context.dataContext().getData(BookmarksView.BOOKMARKS_VIEW);
        presentation.setVisible(true);
        if (view == null) {
            presentation.setEnabled(getNextBookmark(context) != null);
        }
        else {
            presentation.setEnabled(myForward ? view.hasNextOccurence() : view.hasPreviousOccurence());
        }
    }

    @Override
    @RequiredUIAccess
    protected void perform(Context context) {
        BookmarksView view = context.dataContext().getData(BookmarksView.BOOKMARKS_VIEW);
        if (view == null) {
            LineBookmark bookmark = getNextBookmark(context);
            if (bookmark != null) {
                NavigationRunner.navigate(context.project(), bookmark, true);
            }
        }
        else if (myForward) {
            view.goNextOccurence();
        }
        else {
            view.goPreviousOccurence();
        }
    }
}
