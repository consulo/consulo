// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkProvider;
import consulo.bookmark.FavoriteUrl;
import consulo.module.Module;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Map;

@ExtensionImpl
public class ModuleBookmarkProvider implements BookmarkProvider {
    private final Project myProject;

    @Inject
    public ModuleBookmarkProvider(Project project) {
        myProject = project;
    }

    @Override
    public int getWeight() {
        return 200;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public int compare(Bookmark bookmark1, Bookmark bookmark2) {
        ModuleBookmark module1 = (ModuleBookmark) bookmark1;
        ModuleBookmark module2 = (ModuleBookmark) bookmark2;
        if (module1.isGroup() != module2.isGroup()) {
            return module1.isGroup() ? -1 : 1;
        }
        return StringUtil.naturalCompare(module1.getName(), module2.getName());
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(Map<String, String> map) {
        String group = map.get("group");
        return group != null ? createGroupBookmark(group) : createModuleBookmark(map.get("module"));
    }

    private @Nullable ModuleBookmark createGroupBookmark(@Nullable String name) {
        return name == null ? null : new ModuleBookmark(this, name, true);
    }

    private @Nullable ModuleBookmark createModuleBookmark(@Nullable String name) {
        return name == null ? null : new ModuleBookmark(this, name, false);
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(@Nullable Object context) {
        return switch (context) {
            case FavoriteUrl url -> switch (url.type()) {
                case FavoriteUrl.TYPE_MODULE_GROUP -> createGroupBookmark(url.url());
                // the name of the module is not in the url
                case FavoriteUrl.TYPE_MODULE -> createModuleBookmark(url.moduleName());
                default -> null;
            };
            case Module module -> createModuleBookmark(module.getName());
            case null, default -> null;
        };
    }
}
