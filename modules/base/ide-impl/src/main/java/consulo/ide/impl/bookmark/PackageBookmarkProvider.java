// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.ide.impl.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkProvider;
import consulo.bookmark.FavoriteUrl;
import consulo.language.psi.PsiPackage;
import consulo.language.psi.PsiPackageManager;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.project.Project;
import consulo.project.ui.view.tree.PackageElement;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Map;

@ExtensionImpl
public class PackageBookmarkProvider implements BookmarkProvider {
    private static final String TYPE_PACKAGE = "package";

    private final Project myProject;

    @Inject
    public PackageBookmarkProvider(Project project) {
        myProject = project;
    }

    @Override
    public int getWeight() {
        return 100;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public int compare(Bookmark bookmark1, Bookmark bookmark2) {
        PackageBookmark package1 = (PackageBookmark) bookmark1;
        PackageBookmark package2 = (PackageBookmark) bookmark2;
        int result = StringUtil.naturalCompare(package1.getName(), package2.getName());
        if (result != 0) {
            return result;
        }
        result = StringUtil.naturalCompare(package1.getModule(), package2.getModule());
        return result != 0 ? result : Boolean.compare(package1.isLibrary(), package2.isLibrary());
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(Map<String, String> map) {
        return createBookmark(map.get("package"), map.get("module"), Boolean.parseBoolean(map.get("library")));
    }

    @RequiredReadAction
    private @Nullable Bookmark createBookmark(@Nullable String name, @Nullable String moduleName, boolean library) {
        PsiPackage psiPackage = name == null ? null : PsiPackageManager.getInstance(myProject).findAnyPackage(name);
        if (psiPackage == null) {
            return null;
        }
        Module module = moduleName == null ? null : ModuleManager.getInstance(myProject).findModuleByName(moduleName);
        return new PackageBookmark(this, new PackageElement(module, psiPackage, library));
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(@Nullable Object context) {
        if (context instanceof FavoriteUrl url && url.type().equals(TYPE_PACKAGE)) {
            return createBookmark(url.url(), url.moduleName(), false);
        }
        if (context instanceof PsiPackage psiPackage) {
            return new PackageBookmark(this, new PackageElement(null, psiPackage, false));
        }
        return context instanceof PackageElement element ? new PackageBookmark(this, element) : null;
    }
}
