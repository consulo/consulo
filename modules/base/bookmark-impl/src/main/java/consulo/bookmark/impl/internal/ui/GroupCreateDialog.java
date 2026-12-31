// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class GroupCreateDialog extends GroupInputDialog {
    private final BookmarksManager myManager;
    private final GroupInputValidator myValidator;

    public GroupCreateDialog(Project project, @Nullable Component parent, BookmarksManager manager) {
        super(project, parent);
        myManager = manager;
        myValidator = new GroupInputValidator(manager, List.of());
    }

    @Override
    @RequiredUIAccess
    protected TextBox createComponent() {
        TextBox textBox = TextBox.create(myValidator.findValidName(BookmarkLocalize.dialogGroupNewGroupName().get()));
        textBox.setVisibleLength(30);
        textBox.selectAll();
        return textBox;
    }

    @RequiredUIAccess
    public CompletableFuture<BookmarkGroup> showAndGetGroup(boolean addBookmark) {
        return showAndGetGroup(
            addBookmark ? BookmarkLocalize.dialogBookmarkAddTitle() : BookmarkLocalize.dialogGroupCreateTitle(),
            addBookmark ? BookmarkLocalize.dialogBookmarkAddButton() : BookmarkLocalize.dialogGroupCreateButton(),
            myValidator,
            false,
            myManager::addGroup
        );
    }
}
