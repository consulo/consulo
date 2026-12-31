// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.bookmark.event;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicAPI;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import org.jspecify.annotations.Nullable;

@TopicAPI(ComponentScope.PROJECT)
public interface BookmarksListener {
    default void groupsSorted() {
    }

    default void groupAdded(BookmarkGroup group) {
    }

    default void groupRemoved(BookmarkGroup group) {
    }

    default void groupRenamed(BookmarkGroup group) {
    }

    default void bookmarksSorted(BookmarkGroup group) {
    }

    default void bookmarkAdded(BookmarkGroup group, Bookmark bookmark) {
    }

    default void bookmarkRemoved(BookmarkGroup group, Bookmark bookmark) {
    }

    default void bookmarkChanged(BookmarkGroup group, Bookmark bookmark) {
    }

    default void bookmarkTypeChanged(Bookmark bookmark) {
    }

    default void defaultGroupChanged(@Nullable BookmarkGroup oldGroup, @Nullable BookmarkGroup newGroup) {
    }

    default void structureChanged(@Nullable Object node) {
    }
}
