// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal;

import consulo.bookmark.BookmarksListProvider;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

public final class BookmarksListProviderService {
    private static final ExtensionPointCacheKey<BookmarksListProvider, List<BookmarksListProvider>> CACHE_KEY =
        ExtensionPointCacheKey.create("BookmarksListProviderService", walker -> {
            List<BookmarksListProvider> providers = new ArrayList<>();
            walker.walk(providers::add);
            providers.sort(Comparator.comparingInt(BookmarksListProvider::getWeight).reversed());
            return List.copyOf(providers);
        });

    private BookmarksListProviderService() {
    }

    public static @Nullable BookmarksListProvider findProvider(Project project, Predicate<BookmarksListProvider> predicate) {
        for (BookmarksListProvider provider : getProviders(project)) {
            if (predicate.test(provider)) {
                return provider;
            }
        }
        return null;
    }

    public static List<BookmarksListProvider> getProviders(Project project) {
        if (project.isDisposed()) {
            return List.of();
        }
        return project.getExtensionPoint(BookmarksListProvider.class).getOrBuildCache(CACHE_KEY);
    }
}
