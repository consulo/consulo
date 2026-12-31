// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal;

import consulo.application.ReadAction;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.provider.LineBookmarkProvider;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseEventArea;
import consulo.codeEditor.event.EditorMouseListener;
import consulo.document.FileDocumentManager;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.virtualFileSystem.VirtualFile;

class LineBookmarkListener implements EditorMouseListener {
    private final Project myProject;

    LineBookmarkListener(Project project) {
        myProject = project;
    }

    private static boolean isUnexpected(EditorMouseEvent event) {
        return event.isConsumed()
            || event.isPopupTrigger()
            || event.getArea() != EditorMouseEventArea.LINE_MARKERS_AREA
            || !(event.getInputDetails() instanceof ModifiedInputDetails details)
            || !(Platform.current().os().isMac() ? details.withMeta() : details.withCtrl());
    }

    @Override
    public void mouseClicked(EditorMouseEvent event) {
        if (isUnexpected(event)) {
            return;
        }
        Project project = event.getEditor().getProject();
        if (project != null && project != myProject) {
            return;
        }
        LineBookmarkProvider provider = LineBookmarkProvider.find(myProject);
        VirtualFile file = FileDocumentManager.getInstance().getFile(event.getEditor().getDocument());
        if (provider == null || file == null) {
            return;
        }
        int line = event.getLogicalPosition().line;
        ReadAction.nonBlocking(() -> provider.createBookmark(file, line))
            .expireWith(myProject)
            .submitDefault()
            .onSuccess(bookmark -> {
                if (bookmark != null) {
                    BookmarksManager.getInstance(myProject).toggle(bookmark, BookmarkType.DEFAULT);
                }
            });
        event.consume();
    }
}
