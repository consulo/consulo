// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksListProvider;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.localize.LocalizeValue;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ExtensionImpl
public class BookmarkListProvider implements BookmarksListProvider {
    private final Project myProject;

    @Inject
    public BookmarkListProvider(Project project) {
        myProject = project;
    }

    @Override
    public int getWeight() {
        return Integer.MAX_VALUE;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    @RequiredReadAction
    public @Nullable AbstractTreeNode<?> createNode() {
        return null;
    }

    @Override
    @RequiredReadAction
    public @Nullable OpenFileDescriptor getDescriptor(AbstractTreeNode<?> node) {
        OpenFileDescriptorFactory factory = OpenFileDescriptorFactory.getInstance(myProject);
        if (node.getValue() instanceof LineBookmark bookmark) {
            return factory.newBuilder(bookmark.getFile()).line(bookmark.getLine()).build();
        }
        return node.getValue() instanceof FileBookmark bookmark ? factory.newBuilder(bookmark.getFile()).build() : null;
    }

    @Override
    public LocalizeValue getEditActionText() {
        return BookmarkLocalize.actionBookmarkEditDescription();
    }

    @Override
    public boolean canEdit(Object selection) {
        return selection instanceof BookmarkNode<?>;
    }

    @Override
    @RequiredUIAccess
    public void performEdit(Object selection, Component parent) {
        if (selection instanceof BookmarkNode<?> node && node.getBookmarkGroup() != null) {
            performEdit(node.getBookmarkGroup(), node.getValue(), parent);
        }
    }

    @RequiredUIAccess
    public static void performEdit(BookmarkGroup group, Bookmark bookmark, @Nullable Component parent) {
        String description = group.getDescription(bookmark);
        InputBoxBuilder.text()
            .id("bookmark.description")
            .title(BookmarkLocalize.dialogBookmarkEditDescriptionTitle())
            .text(BookmarkLocalize.dialogBookmarkEditDescriptionMessage())
            .value(StringUtil.notNullize(description))
            .showAsync(parent)
            .thenAccept(it -> {
                if (description != null) {
                    group.setDescription(bookmark, it);
                }
                else {
                    group.add(bookmark, BookmarkType.DEFAULT, it);
                }
            });
    }

    @Override
    public LocalizeValue getDeleteActionText() {
        return BookmarkLocalize.bookmarkDeleteActionText();
    }

    @Override
    public boolean canDelete(List<?> selection) {
        return !selection.isEmpty() && selection.stream().allMatch(it -> it instanceof BookmarkNode<?>);
    }

    @Override
    @RequiredUIAccess
    public void performDelete(List<?> selection, Component parent) {
        selection.forEach(BookmarkListProvider::performDelete);
    }

    @RequiredUIAccess
    private static void performDelete(Object node) {
        if (node instanceof FileNode fileNode) {
            fileNode.getChildren().forEach(BookmarkListProvider::performDelete);
        }
        if (node instanceof BookmarkNode<?> bookmarkNode && bookmarkNode.getBookmarkGroup() != null) {
            bookmarkNode.getBookmarkGroup().remove(bookmarkNode.getValue());
        }
    }
}
