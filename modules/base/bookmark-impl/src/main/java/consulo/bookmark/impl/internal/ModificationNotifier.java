// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal;

import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.event.BookmarksListener;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.toolWindow.ToolWindow;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

class ModificationNotifier implements BookmarksListener {
    private final Project myProject;
    private final AtomicLong myModification = new AtomicLong();

    @Nullable List<BookmarkOccurrence> snapshot;

    ModificationNotifier(Project project) {
        myProject = project;
    }

    long getCount() {
        return myModification.get();
    }

    private void invokeLater(@RequiredUIAccess Runnable runnable) {
        if (!myProject.isDisposed()) {
            myProject.getUIAccess().give(() -> {
                if (!myProject.isDisposed()) {
                    runnable.run();
                }
            });
        }
    }

    void selectLater(@RequiredUIAccess Consumer<BookmarksView> select) {
        invokeLater(() -> {
            ToolWindow window = ToolWindowManager.getInstance(myProject).getToolWindow(ToolWindowId.BOOKMARKS);
            Content content = window == null || !window.isVisible() ? null : window.getContentManager().getSelectedContent();
            BookmarksView view = content == null ? null : content.getUserData(BookmarksView.BOOKMARKS_VIEW);
            if (view != null) {
                select.accept(view);
            }
        });
    }

    private void notifyLater(Consumer<BookmarksListener> notify) {
        snapshot = null; // cleanup cached snapshot
        myModification.incrementAndGet();
        invokeLater(() -> {
            if (myProject.isOpen()) {
                notify.accept(myProject.getMessageBus().syncPublisher(BookmarksListener.class));
            }
        });
    }

    @Override
    public void groupsSorted() {
        notifyLater(BookmarksListener::groupsSorted);
    }

    @Override
    public void groupAdded(BookmarkGroup group) {
        notifyLater(it -> it.groupAdded(group));
    }

    @Override
    public void groupRemoved(BookmarkGroup group) {
        notifyLater(it -> it.groupRemoved(group));
    }

    @Override
    public void groupRenamed(BookmarkGroup group) {
        notifyLater(it -> it.groupRenamed(group));
    }

    @Override
    public void bookmarksSorted(BookmarkGroup group) {
        notifyLater(it -> it.bookmarksSorted(group));
    }

    @Override
    public void bookmarkAdded(BookmarkGroup group, Bookmark bookmark) {
        notifyLater(it -> it.bookmarkAdded(group, bookmark));
    }

    @Override
    public void bookmarkRemoved(BookmarkGroup group, Bookmark bookmark) {
        notifyLater(it -> it.bookmarkRemoved(group, bookmark));
    }

    @Override
    public void bookmarkChanged(BookmarkGroup group, Bookmark bookmark) {
        notifyLater(it -> it.bookmarkChanged(group, bookmark));
    }

    @Override
    public void bookmarkTypeChanged(Bookmark bookmark) {
        notifyLater(it -> it.bookmarkTypeChanged(bookmark));
    }

    @Override
    public void defaultGroupChanged(@Nullable BookmarkGroup oldGroup, @Nullable BookmarkGroup newGroup) {
        notifyLater(it -> it.defaultGroupChanged(oldGroup, newGroup));
    }
}
