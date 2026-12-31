// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import org.jspecify.annotations.Nullable;

/**
 * Finds the element of a favorite which was saved by an older version, a bookmark is made of it.
 */
@ExtensionAPI(ComponentScope.PROJECT)
public interface AbstractUrlFavoriteConverter {
    /**
     * @return the type of the favorites this converter knows, see {@link FavoriteUrl#type()}
     */
    String getFavoriteTypeId();

    /**
     * @param url        what identifies the element
     * @param moduleName the module of the element if it was saved
     * @return an element which a {@link BookmarkProvider} makes a bookmark of, null if there is none anymore
     */
    @RequiredReadAction
    @Nullable Object createBookmarkContext(String url, @Nullable String moduleName);
}
