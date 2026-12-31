// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.bookmark.impl.internal.ui;

import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigationRunner;
import consulo.project.Project;
import consulo.ui.Size2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;

/**
 * The bookmarks of lines with a preview, and the bookmarks with mnemonics.
 */
public final class BookmarksPopup {
    private static final Size2D SIZE = new Size2D(800, 500);

    private BookmarksPopup() {
    }

    @RequiredUIAccess
    public static void showBookmarks(Project project) {
        BookmarksView view = new BookmarksView(project, true);
        view.getUIComponent().setSize(SIZE);
        JBPopup popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(view.getUIComponent(), view.getTree())
            .setDimensionServiceKey(project, "ShowBookmarks", false)
            .setTitle(BookmarkLocalize.popupTitleBookmarks())
            .setFocusable(true)
            .setRequestFocus(true)
            .setMovable(true)
            .setResizable(true)
            .createPopup();
        Disposer.register(popup, view);
        view.registerBookmarkTypeActions();
        view.addEditSourceListener(() -> popup.closeOk(null));
        popup.showCenteredInCurrentWindow(project);
    }

    @RequiredUIAccess
    public static void showTypeBookmarks(Project project) {
        BookmarksManager manager = BookmarksManager.getInstance(project);
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        for (BookmarkType type : BookmarkType.values()) {
            Bookmark bookmark = manager.getBookmark(type);
            if (bookmark != null) {
                group.add(new TypeAction(project, type, bookmark));
            }
        }
        ListPopup popup = JBPopupFactory.getInstance().createActionGroupPopup(
            BookmarkLocalize.popupTitleTypeBookmarks().get(),
            group.build(),
            DataContext.builder().add(Project.KEY, project).build(),
            JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
            true
        );
        popup.showCenteredInCurrentWindow(project);
    }

    private static class TypeAction extends DumbAwareAction {
        private final Project myProject;
        private final Bookmark myBookmark;

        private TypeAction(Project project, BookmarkType type, Bookmark bookmark) {
            super(getText(project, bookmark), LocalizeValue.empty(), type.getIcon());
            myProject = project;
            myBookmark = bookmark;
        }

        private static LocalizeValue getText(Project project, Bookmark bookmark) {
            String description = BookmarksManager.getInstance(project).getGroups(bookmark).stream()
                .map(group -> group.getDescription(bookmark))
                .filter(it -> it != null && !it.isBlank())
                .findFirst()
                .orElse(null);
            String place = bookmark instanceof LineBookmark line
                ? line.getFile().getName() + ":" + (line.getLine() + 1)
                : bookmark instanceof FileBookmark file ? file.getFile().getName() : "";
            return LocalizeValue.of(description == null ? place : description + "  " + place);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            NavigationRunner.navigate(myProject, myBookmark, true);
        }
    }
}
