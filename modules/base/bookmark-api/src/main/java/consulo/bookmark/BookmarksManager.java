// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

@ServiceAPI(ComponentScope.PROJECT)
public interface BookmarksManager {
    static BookmarksManager getInstance(Project project) {
        return project.getInstance(BookmarksManager.class);
    }

    @RequiredReadAction
    @Nullable Bookmark createBookmark(@Nullable Object context);

    List<Bookmark> getBookmarks();

    /**
     * @return default bookmark group
     */
    @Nullable BookmarkGroup getDefaultGroup();

    @Nullable BookmarkGroup getGroup(String name);

    /**
     * @return list of bookmark groups
     */
    List<BookmarkGroup> getGroups();

    /**
     * @return list of groups containing the specified bookmark
     */
    List<BookmarkGroup> getGroups(Bookmark bookmark);

    @Nullable BookmarkGroup addGroup(String name, boolean isDefault);

    @Nullable Bookmark getBookmark(BookmarkType type);

    Set<BookmarkType> getAssignedTypes();

    /**
     * @return a bookmark type or {@code null} if the bookmark is not set
     */
    @Nullable BookmarkType getType(Bookmark bookmark);

    /**
     * Changes type of the bookmark contained
     */
    void setType(Bookmark bookmark, BookmarkType type);

    void toggle(Bookmark bookmark, BookmarkType type);

    void add(Bookmark bookmark, BookmarkType type);

    void remove(Bookmark bookmark);

    void remove();

    void update(Map<Bookmark, @Nullable Bookmark> map);
}
