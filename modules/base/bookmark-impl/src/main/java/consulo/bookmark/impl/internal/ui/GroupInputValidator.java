// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;

class GroupInputValidator {
    private final BookmarksManager myManager;
    private final Collection<BookmarkGroup> myGroups;

    GroupInputValidator(BookmarksManager manager, Collection<? extends BookmarkGroup> groups) {
        myManager = manager;
        myGroups = List.copyOf(groups);
    }

    /**
     * @return null if the name is fine, an empty text if there is nothing to tell about the error
     */
    @Nullable LocalizeValue getErrorText(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return LocalizeValue.empty();
        }
        BookmarkGroup group = myManager.getGroup(name.trim());
        return group == null || myGroups.contains(group) ? null : BookmarkLocalize.dialogNameExistsError();
    }

    String findValidName(String name) {
        String initial = name.trim();
        if (getErrorText(initial) == null) {
            return initial;
        }
        for (int index = 1; index <= 99; index++) {
            String indexed = initial + " (" + index + ")";
            if (getErrorText(indexed) == null) {
                return indexed;
            }
        }
        return initial;
    }
}
