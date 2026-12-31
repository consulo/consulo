// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.bookmark;

import org.jspecify.annotations.Nullable;

import java.util.List;

public interface BookmarkGroup {
    String getName();

    void setName(String name);

    boolean isDefault();

    void setDefault(boolean isDefault);

    /**
     * @return a list of contained bookmarks
     */
    List<Bookmark> getBookmarks();

    /**
     * @return a bookmark description or {@code null} if the bookmark is not contained in this group
     */
    @Nullable String getDescription(Bookmark bookmark);

    void setDescription(Bookmark bookmark, String description);

    boolean canAdd(Bookmark bookmark);

    default boolean add(Bookmark bookmark, BookmarkType type) {
        return add(bookmark, type, null);
    }

    /**
     * @return {@code false} if the bookmark is not added, or if the user is asked first because the type is taken by another bookmark
     */
    boolean add(Bookmark bookmark, BookmarkType type, @Nullable String description);

    boolean canRemove(Bookmark bookmark);

    boolean remove(Bookmark bookmark);

    void remove();
}
