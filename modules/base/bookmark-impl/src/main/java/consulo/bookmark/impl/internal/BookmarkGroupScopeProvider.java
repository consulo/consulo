/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.bookmark.impl.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.ReadAction;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.content.scope.SearchScope;
import consulo.content.scope.SearchScopeProvider;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.module.Module;
import consulo.project.Project;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * A scope for every list of bookmarks.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtensionImpl(id = "bookmarks", order = "first")
public class BookmarkGroupScopeProvider implements SearchScopeProvider {
    @Override
    public String getDisplayName() {
        return BookmarkLocalize.toolwindowBookmarksDisplayName().get();
    }

    @Override
    public List<SearchScope> getSearchScopes(Project project) {
        List<SearchScope> scopes = new ArrayList<>();
        for (BookmarkGroup group : BookmarksManager.getInstance(project).getGroups()) {
            if (!group.getBookmarks().isEmpty()) {
                scopes.add(new GroupScope(project, group));
            }
        }
        return scopes;
    }

    private static class GroupScope extends GlobalSearchScope {
        private final BookmarkGroup myGroup;

        private GroupScope(Project project, BookmarkGroup group) {
            super(project);
            myGroup = group;
        }

        @Override
        public String getDisplayName() {
            return BookmarkLocalize.scopeBookmarkGroup(myGroup.getName()).get();
        }

        @Override
        public boolean contains(VirtualFile file) {
            for (Bookmark bookmark : myGroup.getBookmarks()) {
                if (bookmark instanceof FileBookmark fileBookmark) {
                    if (VirtualFileUtil.isAncestor(fileBookmark.getFile(), file, false)) {
                        return true;
                    }
                }
                else if (ReadAction.compute(() -> bookmark.createNode() instanceof ProjectViewNode<?> node && node.contains(file))) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean isSearchInModuleContent(Module module) {
            return true;
        }

        @Override
        public boolean isSearchInLibraries() {
            return true;
        }
    }
}
