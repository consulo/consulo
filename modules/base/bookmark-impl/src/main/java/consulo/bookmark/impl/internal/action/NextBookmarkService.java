// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.BookmarkOccurrence;
import consulo.project.Project;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class NextBookmarkService implements Comparator<LineBookmark> {
    private final Project myProject;

    @Inject
    public NextBookmarkService(Project project) {
        myProject = project;
    }

    private List<LineBookmark> getBookmarks() {
        List<LineBookmark> bookmarks = new ArrayList<>();
        for (Bookmark bookmark : BookmarksManager.getInstance(myProject).getBookmarks()) {
            if (bookmark instanceof LineBookmark lineBookmark) {
                bookmarks.add(lineBookmark);
            }
        }
        bookmarks.sort(this);
        return bookmarks;
    }

    @Override
    public int compare(LineBookmark bookmark1, LineBookmark bookmark2) {
        int result = bookmark1.getFile().getPath().compareTo(bookmark2.getFile().getPath());
        return result != 0 ? result : Integer.compare(bookmark1.getLine(), bookmark2.getLine());
    }

    private static int next(boolean forward, int index) {
        if (index < 0) {
            return -index - (forward ? 1 : 2);
        }
        return index - (forward ? -1 : 1);
    }

    public @Nullable LineBookmark next(boolean forward, @Nullable LineBookmark bookmark) {
        List<LineBookmark> bookmarks = getBookmarks();
        if (bookmarks.isEmpty()) {
            return null;
        }
        if (bookmark != null) {
            int index = next(forward, Collections.binarySearch(bookmarks, bookmark, this));
            LineBookmark next = index >= 0 && index < bookmarks.size() ? bookmarks.get(index) : null;
            if (next != null || !BookmarkOccurrence.isCyclic()) {
                return next;
            }
        }
        return forward ? bookmarks.getFirst() : bookmarks.getLast();
    }
}
