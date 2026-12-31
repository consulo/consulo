// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.event;

import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.FileBookmark;
import consulo.virtualFileSystem.VirtualFile;

import java.util.function.Consumer;

public class FileBookmarksListener implements BookmarksListener {
    private final Consumer<VirtualFile> myConsumer;

    public FileBookmarksListener(Consumer<VirtualFile> consumer) {
        myConsumer = consumer;
    }

    @Override
    public void bookmarkAdded(BookmarkGroup group, Bookmark bookmark) {
        bookmarkTypeChanged(bookmark);
    }

    @Override
    public void bookmarkRemoved(BookmarkGroup group, Bookmark bookmark) {
        bookmarkTypeChanged(bookmark);
    }

    @Override
    public void bookmarkChanged(BookmarkGroup group, Bookmark bookmark) {
        bookmarkTypeChanged(bookmark);
    }

    @Override
    public void bookmarkTypeChanged(Bookmark bookmark) {
        if (bookmark instanceof FileBookmark fileBookmark) {
            myConsumer.accept(fileBookmark.getFile());
        }
    }
}
