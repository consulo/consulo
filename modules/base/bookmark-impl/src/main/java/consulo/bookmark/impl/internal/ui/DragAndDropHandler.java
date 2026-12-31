// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.application.ReadAction;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.BookmarkOccurrence;
import consulo.bookmark.impl.internal.BookmarksManagerImpl;
import consulo.bookmark.impl.internal.BookmarksViewStateComponent;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.Component;
import consulo.ui.DragAndDropTransferHandler;
import consulo.ui.TreeNode;
import consulo.ui.clipboard.DataTransfer;
import consulo.ui.clipboard.DataTransferType;
import consulo.util.io.FileUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class DragAndDropHandler implements DragAndDropTransferHandler<TreeNode<AbstractTreeNode>> {
    private record Attached(List<BookmarkOccurrence> occurrences, List<BookmarkGroup> groups) {
    }

    private final BookmarksView myView;

    DragAndDropHandler(BookmarksView view) {
        myView = view;
    }

    private BookmarksManagerImpl getManager() {
        return (BookmarksManagerImpl) BookmarksManager.getInstance(myView.getProject());
    }

    private static @Nullable BookmarkOccurrence bookmarkOccurrence(@Nullable AbstractTreeNode<?> node) {
        return node instanceof BookmarkNode<?> bookmarkNode && bookmarkNode.getBookmarkGroup() != null
            ? new BookmarkOccurrence(bookmarkNode.getBookmarkGroup(), bookmarkNode.getValue())
            : null;
    }

    private @Nullable Attached attach(List<TreeNode<AbstractTreeNode>> nodes) {
        List<BookmarkOccurrence> bookmarks = new ArrayList<>();
        List<BookmarkGroup> groups = new ArrayList<>();
        for (TreeNode<AbstractTreeNode> node : nodes) {
            BookmarkOccurrence occurrence = bookmarkOccurrence(node.getValue());
            if (occurrence != null) {
                bookmarks.add(occurrence);
            }
            else if (node.getValue() instanceof GroupNode groupNode) {
                groups.add(groupNode.getValue());
            }
        }
        if (nodes.isEmpty()) {
            return null;
        }
        if (bookmarks.isEmpty()) {
            return groups.size() == nodes.size() ? new Attached(List.of(), groups) : null; // not only groups are selected
        }
        if (bookmarks.size() != nodes.size()) {
            return null; // not only bookmarks are selected
        }
        if (BookmarksViewStateComponent.getState(myView.getProject()).groupLineBookmarks) {
            int count = 0;
            Set<VirtualFile> set = new HashSet<>();
            for (BookmarkOccurrence it : bookmarks) {
                if (it.getBookmark() instanceof LineBookmark lineBookmark) {
                    count++;
                    set.add(lineBookmark.getFile());
                }
            }
            if (count > 0) {
                if (count < bookmarks.size()) {
                    for (BookmarkOccurrence it : bookmarks) {
                        Bookmark bookmark = it.getBookmark();
                        if (bookmark instanceof FileBookmark fileBookmark && !(bookmark instanceof LineBookmark)) {
                            set.remove(fileBookmark.getFile());
                        }
                    }
                    if (!set.isEmpty()) {
                        return null; // do not drag line bookmarks without corresponding file bookmark
                    }
                    return new Attached(bookmarks.stream().filter(it -> !(it.getBookmark() instanceof LineBookmark)).toList(), List.of());
                }
                if (set.size() != 1) {
                    return null; // do not drag line bookmarks with different file grouping
                }
            }
        }
        return new Attached(bookmarks, List.of());
    }

    @Override
    public @Nullable DataTransfer createTransfer(Component component) {
        return null;
    }

    @Override
    public @Nullable DataTransfer createDragTransfer(Component component, List<TreeNode<AbstractTreeNode>> items, boolean move) {
        if (!move || attach(items) == null) {
            return null;
        }
        return DataTransfer.of(items.getFirst().getValue().getPresentation().getPresentableText().get());
    }

    @Override
    public boolean drop(Component component, DropContext<TreeNode<AbstractTreeNode>> context) {
        AbstractTreeNode<?> node = context.getTarget().getValue();
        if (node == null) {
            return false;
        }
        boolean strict = context.getPosition() == DropPosition.INTO;
        boolean above = context.getPosition() == DropPosition.ABOVE;
        boolean updateOnly = context.isCheckOnly();
        BookmarkGroup group = node instanceof GroupNode groupNode ? groupNode.getValue() : null;
        BookmarkOccurrence occurrence = bookmarkOccurrence(node);
        BookmarksManagerImpl manager = getManager();

        if (context.getItems().isEmpty()) {
            return dropFiles(context, group, occurrence, above);
        }

        Attached attached = attach(context.getItems());
        if (attached == null) {
            return false;
        }
        if (!attached.groups().isEmpty()) {
            if (group == null) {
                return false;
            }
            return updateOnly ? manager.canDrag(above, group, attached.groups()) : manager.drag(above, group, attached.groups());
        }
        if (group != null && strict) {
            return updateOnly ? manager.canDragInto(group, attached.occurrences()) : manager.dragInto(group, attached.occurrences());
        }
        if (occurrence == null) {
            return false;
        }
        return updateOnly
            ? manager.canDrag(above, occurrence, attached.occurrences())
            : manager.drag(above, occurrence, attached.occurrences());
    }

    private boolean dropFiles(
        DropContext<TreeNode<AbstractTreeNode>> context,
        @Nullable BookmarkGroup group,
        @Nullable BookmarkOccurrence occurrence,
        boolean above
    ) {
        BookmarkGroup target = group != null ? group : occurrence == null ? null : occurrence.getGroup();
        List<File> files = context.getTransfer().get(DataTransferType.FILE_LIST);
        if (target == null || files == null) {
            return false;
        }
        List<String> paths = files.stream().map(it -> FileUtil.toSystemIndependentName(it.getPath())).toList();
        BookmarksManagerImpl manager = getManager();
        if (!manager.canDragAddInto(target, paths)) {
            return false;
        }
        if (!context.isCheckOnly()) {
            ReadAction.nonBlocking(() -> {
                    List<VirtualFile> result = new ArrayList<>();
                    for (String path : paths) {
                        VirtualFile file = LocalFileSystem.getInstance().findFileByPath(path);
                        if (file != null) {
                            result.add(file);
                        }
                    }
                    return result;
                })
                .expireWith(myView)
                .submitDefault()
                .onSuccess(it -> {
                    if (group != null) {
                        manager.dragAddInto(group, it);
                    }
                    else {
                        manager.dragAdd(above, occurrence, it);
                    }
                });
        }
        return true;
    }
}
