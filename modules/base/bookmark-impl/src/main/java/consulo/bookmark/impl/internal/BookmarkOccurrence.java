// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal;

import consulo.application.util.registry.Registry;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.LineBookmark;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public final class BookmarkOccurrence {
    private final BookmarkGroup myGroup;
    private final Bookmark myBookmark;
    private final int myCurrent;
    private final @Nullable List<BookmarkOccurrence> mySnapshot;

    BookmarkOccurrence(BookmarkGroup group, Bookmark bookmark, int current, @Nullable List<BookmarkOccurrence> snapshot) {
        myGroup = group;
        myBookmark = bookmark;
        myCurrent = current;
        mySnapshot = snapshot;
    }

    public BookmarkOccurrence(BookmarkGroup group, Bookmark bookmark) {
        this(group, bookmark, -1, null);
    }

    public BookmarkGroup getGroup() {
        return myGroup;
    }

    public Bookmark getBookmark() {
        return myBookmark;
    }

    private List<BookmarkOccurrence> getSnapshot() {
        return mySnapshot != null ? mySnapshot : manager(myBookmark.getProvider().getProject()).getSnapshot();
    }

    public @Nullable BookmarkOccurrence nextLineBookmark() {
        return next(occurrence -> occurrence.myBookmark instanceof LineBookmark);
    }

    public @Nullable BookmarkOccurrence next(Predicate<BookmarkOccurrence> predicate) {
        List<BookmarkOccurrence> list = getSnapshot();
        int index = myCurrent < 0 ? list.lastIndexOf(this) : myCurrent;
        while (++index < list.size()) {
            BookmarkOccurrence occurrence = list.get(index);
            if (predicate.test(occurrence)) {
                return occurrence;
            }
        }
        return isCyclic() ? first(list, predicate) : null;
    }

    public @Nullable BookmarkOccurrence previousLineBookmark() {
        return previous(occurrence -> occurrence.myBookmark instanceof LineBookmark);
    }

    public @Nullable BookmarkOccurrence previous(Predicate<BookmarkOccurrence> predicate) {
        List<BookmarkOccurrence> list = getSnapshot();
        int index = myCurrent < 0 ? list.indexOf(this) : myCurrent;
        if (index < 0) {
            index = list.size();
        }
        while (--index >= 0) {
            BookmarkOccurrence occurrence = list.get(index);
            if (predicate.test(occurrence)) {
                return occurrence;
            }
        }
        return isCyclic() ? first(list.reversed(), predicate) : null;
    }

    @Override
    public int hashCode() {
        return Objects.hash(myGroup, myBookmark);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this
            || other instanceof BookmarkOccurrence that && that.myGroup.equals(myGroup) && that.myBookmark.equals(myBookmark);
    }

    private static BookmarksManagerImpl manager(Project project) {
        return (BookmarksManagerImpl) BookmarksManager.getInstance(project);
    }

    private static @Nullable BookmarkOccurrence first(List<BookmarkOccurrence> list, Predicate<BookmarkOccurrence> predicate) {
        for (BookmarkOccurrence occurrence : list) {
            if (predicate.test(occurrence)) {
                return occurrence;
            }
        }
        return null;
    }

    public static boolean isCyclic() {
        return Registry.is("ide.bookmark.occurrence.cyclic.iteration.allowed", false);
    }

    public static @Nullable BookmarkOccurrence firstLineBookmark(Project project) {
        return first(manager(project).getSnapshot(), occurrence -> occurrence.myBookmark instanceof LineBookmark);
    }

    public static @Nullable BookmarkOccurrence lastLineBookmark(Project project) {
        return first(manager(project).getSnapshot().reversed(), occurrence -> occurrence.myBookmark instanceof LineBookmark);
    }
}
