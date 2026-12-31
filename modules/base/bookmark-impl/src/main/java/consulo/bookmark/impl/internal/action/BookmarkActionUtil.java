// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.provider.LineBookmarkProvider;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorGutterComponentEx;
import consulo.dataContext.DataContext;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.wm.ToolWindowId;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.tree.NodeDescriptor;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class BookmarkActionUtil {
    private BookmarkActionUtil() {
    }

    static @Nullable BookmarksManager getManager(AnActionEvent event) {
        Project project = event.getData(Project.KEY);
        return project == null ? null : BookmarksManager.getInstance(project);
    }

    static @Nullable BookmarksView getView(AnActionEvent event) {
        return event.getData(BookmarksView.BOOKMARKS_VIEW);
    }

    static List<AbstractTreeNode<?>> getNodes(DataContext context) {
        Object[] items = context.getData(BookmarksView.BOOKMARKS_VIEW) == null ? null : context.getData(PlatformDataKeys.SELECTED_ITEMS);
        List<AbstractTreeNode<?>> nodes = new ArrayList<>();
        if (items != null) {
            for (Object item : items) {
                if (item instanceof AbstractTreeNode<?> node) {
                    nodes.add(node);
                }
            }
        }
        return nodes;
    }

    static @Nullable AbstractTreeNode<?> getSingleNode(AnActionEvent event) {
        List<AbstractTreeNode<?>> nodes = getNodes(event.getDataContext());
        return nodes.size() == 1 ? nodes.getFirst() : null;
    }

    static @Nullable Bookmark getSingleBookmark(AnActionEvent event) {
        AbstractTreeNode<?> node = getSingleNode(event);
        return node != null && node.getValue() instanceof Bookmark bookmark ? bookmark : null;
    }

    private static @Nullable String getToolWindowId(DataContext context) {
        ToolWindow toolWindow = context.getData(ToolWindow.KEY);
        return toolWindow == null ? null : toolWindow.getId();
    }

    @RequiredReadAction
    static @Nullable Bookmark getContextBookmark(DataContext context, String place) {
        Editor editor = context.getData(Editor.KEY);
        Project project = editor != null && editor.getProject() != null ? editor.getProject() : context.getData(Project.KEY);
        String windowId = getToolWindowId(context);
        if (project == null || ToolWindowId.BOOKMARKS.equals(windowId)) {
            return null;
        }
        BookmarksManager manager = BookmarksManager.getInstance(project);

        if (ActionPlaces.EDITOR_TAB_POPUP.equals(place) || ToolWindowId.PROJECT_VIEW.equals(windowId)) {
            // Create file bookmark
            VirtualFile file = context.getData(VirtualFile.KEY);
            if (file != null) {
                return manager.createBookmark(file);
            }
        }

        if (editor != null) {
            LineBookmarkProvider provider = LineBookmarkProvider.find(project);
            return provider == null ? null : provider.createBookmark(editor, context.getData(EditorGutterComponentEx.LOGICAL_LINE_AT_CURSOR));
        }

        Object[] items = context.getData(PlatformDataKeys.SELECTED_ITEMS);
        if (items != null && items.length > 1) {
            return null;
        }
        Object item = items != null && items.length == 1 ? items[0] : null;
        if (item instanceof AbstractTreeNode<?> node) {
            item = node.getValue();
        }
        else if (item instanceof NodeDescriptor<?> descriptor) {
            item = descriptor.getElement();
        }
        Bookmark bookmark = item == null ? null : manager.createBookmark(item);
        if (bookmark == null) {
            bookmark = manager.createBookmark(context.getData(PsiElement.KEY));
        }
        return bookmark != null ? bookmark : manager.createBookmark(context.getData(VirtualFile.KEY));
    }

    /**
     * @return the bookmarks of the files when several ones are selected in the project view, null otherwise
     */
    @RequiredReadAction
    static @Nullable List<Bookmark> getContextBookmarks(DataContext context) {
        Project project = context.getData(Project.KEY);
        if (project == null || !ToolWindowId.PROJECT_VIEW.equals(getToolWindowId(context))) {
            return null;
        }
        VirtualFile[] files = context.getData(VirtualFile.KEY_OF_ARRAY);
        if (files == null || files.length < 2) {
            return null;
        }
        List<Bookmark> bookmarks = new ArrayList<>();
        for (VirtualFile file : files) {
            Bookmark bookmark = BookmarksManager.getInstance(project).createBookmark(file);
            if (bookmark != null) {
                bookmarks.add(bookmark);
            }
        }
        return bookmarks;
    }

    static String getDescription(BookmarksManager manager, Bookmark bookmark) {
        for (BookmarkGroup group : manager.getGroups(bookmark)) {
            String description = group.getDescription(bookmark);
            if (description != null && !description.isBlank()) {
                return description;
            }
        }
        return "";
    }
}
