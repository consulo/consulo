// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.TextBoxWithHistory;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Selects a list, or makes a new one when there is no list with the name.
 */
public class GroupSelectDialog extends GroupInputDialog {
    private final BookmarksManager myManager;
    private final List<? extends BookmarkGroup> myGroups;

    public GroupSelectDialog(
        Project project,
        @Nullable Component parent,
        BookmarksManager manager,
        List<? extends BookmarkGroup> groups
    ) {
        super(project, parent);
        myManager = manager;
        myGroups = groups;
    }

    @Override
    @RequiredUIAccess
    protected TextBox createComponent() {
        TextBoxWithHistory textBox = TextBoxWithHistory.create(myGroups.isEmpty() ? "" : myGroups.getFirst().getName());
        textBox.setHistory(myGroups.stream().map(BookmarkGroup::getName).toList());
        textBox.setVisibleLength(30);
        return textBox;
    }

    @RequiredUIAccess
    public CompletableFuture<BookmarkGroup> showAndGetGroup(boolean addBookmark) {
        return showAndGetGroup(
            addBookmark ? BookmarkLocalize.dialogBookmarkAddTitle() : BookmarkLocalize.dialogGroupSelectTitle(),
            addBookmark ? BookmarkLocalize.dialogBookmarkAddButton() : BookmarkLocalize.dialogGroupSelectButton(),
            new GroupInputValidator(myManager, myGroups),
            false,
            (name, isDefault) -> {
                BookmarkGroup group = myManager.getGroup(name);
                if (group == null) {
                    return myManager.addGroup(name, isDefault);
                }
                if (isDefault) {
                    group.setDefault(true);
                }
                return group;
            }
        );
    }
}
