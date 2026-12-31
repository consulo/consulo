// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkProvider;
import consulo.language.scratch.RootType;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Map;

@ExtensionImpl
public class RootTypeBookmarkProvider implements BookmarkProvider {
    private final Project myProject;

    @Inject
    public RootTypeBookmarkProvider(Project project) {
        myProject = project;
    }

    @Override
    public int getWeight() {
        return 150;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public int compare(Bookmark bookmark1, Bookmark bookmark2) {
        return StringUtil.naturalCompare(((RootTypeBookmark) bookmark1).getType().getId(), ((RootTypeBookmark) bookmark2).getType().getId());
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(Map<String, String> map) {
        String id = map.get("root.type.id");
        if (id != null) {
            for (RootType type : RootType.getAllRootTypes()) {
                if (type.getId().equals(id)) {
                    return new RootTypeBookmark(this, type);
                }
            }
        }
        return null;
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(@Nullable Object context) {
        return context instanceof RootType type ? new RootTypeBookmark(this, type) : null;
    }
}
