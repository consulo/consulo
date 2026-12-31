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

public class GroupRenameDialog extends GroupInputDialog {
    private final BookmarksManager myManager;
    private final BookmarkGroup myGroup;

    public GroupRenameDialog(Project project, @Nullable Component parent, BookmarksManager manager, BookmarkGroup group) {
        super(project, parent);
        myManager = manager;
        myGroup = group;
    }

    @Override
    @RequiredUIAccess
    protected TextBox createComponent() {
        TextBox textBox = TextBox.create(myGroup.getName());
        textBox.setVisibleLength(30);
        textBox.selectAll();
        return textBox;
    }

    @RequiredUIAccess
    public CompletableFuture<BookmarkGroup> showAndGetGroup() {
        return showAndGetGroup(
            BookmarkLocalize.dialogGroupRenameTitle(),
            BookmarkLocalize.dialogGroupRenameButton(),
            new GroupInputValidator(myManager, List.of(myGroup)),
            myGroup.isDefault(),
            (name, isDefault) -> {
                myGroup.setName(name);
                myGroup.setDefault(isDefault);
                return myGroup;
            }
        );
    }
}
