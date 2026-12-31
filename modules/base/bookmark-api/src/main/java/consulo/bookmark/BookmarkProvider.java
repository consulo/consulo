// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.Map;

@ExtensionAPI(ComponentScope.PROJECT)
public interface BookmarkProvider extends Comparator<Bookmark> {
    int getWeight();

    Project getProject();

    @RequiredReadAction
    @Nullable Bookmark createBookmark(Map<String, String> map);

    /**
     * @param context a file, a PSI element, a module or another selected object. For the lists of favorites, which are groups of
     *                bookmarks now, it is a {@link FavoriteUrl}
     */
    @RequiredReadAction
    @Nullable Bookmark createBookmark(@Nullable Object context);
}
