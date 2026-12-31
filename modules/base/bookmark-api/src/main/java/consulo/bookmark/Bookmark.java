// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.navigation.Navigatable;
import consulo.project.ui.view.tree.AbstractTreeNode;
import org.jspecify.annotations.Nullable;

import java.util.Map;

public interface Bookmark extends Navigatable {
    /**
     * @return a provider used to create this root
     */
    BookmarkProvider getProvider();

    /**
     * @return attributes to save a bookmark and restore it with the provider
     * @see BookmarkProvider#createBookmark(Map)
     */
    Map<String, String> getAttributes();

    /**
     * @return creates a tree node for the Bookmarks tool window
     */
    @RequiredReadAction
    AbstractTreeNode<?> createNode();

    /**
     * @return {@link BookmarkGroup#getDescription} that will be set for new bookmarks.
     */
    default @Nullable String prepareDefaultDescription() {
        return null;
    }

    /**
     * @return a hash code value for this bookmark
     */
    @Override
    int hashCode();

    /**
     * @param other the reference object with which to compare
     * @return {@code true} if this bookmark is the same as the {@code other} argument, {@code false} otherwise
     */
    @Override
    boolean equals(@Nullable Object other);
}
