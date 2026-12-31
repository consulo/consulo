// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.action;

import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.BookmarkOccurrence;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.action.EditorActionHandler;
import consulo.dataContext.DataContext;
import consulo.document.FileDocumentManager;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

class NextBookmarkInEditor extends EditorActionHandler {
    private final boolean myForward;

    NextBookmarkInEditor(boolean forward) {
        myForward = forward;
    }

    @Override
    protected boolean isEnabledForCaret(Editor editor, Caret caret, DataContext dataContext) {
        return getNextBookmark(editor, dataContext) != null;
    }

    @Override
    @RequiredUIAccess
    protected void doExecute(Editor editor, @Nullable Caret caret, DataContext dataContext) {
        LineBookmark bookmark = getNextBookmark(editor, dataContext);
        if (bookmark == null || bookmark.getLine() >= editor.getDocument().getLineCount()) {
            return;
        }
        LogicalPosition position = new LogicalPosition(bookmark.getLine(), 0);
        editor.getSelectionModel().removeSelection();
        editor.getCaretModel().removeSecondaryCarets();
        editor.getCaretModel().moveToLogicalPosition(position);
        editor.getScrollingModel().scrollTo(position, ScrollType.CENTER);
    }

    private @Nullable LineBookmark getNextBookmark(Editor editor, DataContext context) {
        VirtualFile file = editor.isOneLineMode() ? null : FileDocumentManager.getInstance().getFile(editor.getDocument());
        Project project = editor.getProject() != null ? editor.getProject() : context.getData(Project.KEY);
        if (file == null || project == null) {
            return null;
        }
        List<LineBookmark> bookmarks = new ArrayList<>();
        for (Bookmark it : BookmarksManager.getInstance(project).getBookmarks()) {
            if (it instanceof LineBookmark bookmark && bookmark.getFile().equals(file)) {
                bookmarks.add(bookmark);
            }
        }
        if (bookmarks.isEmpty()) {
            return null;
        }
        int line = editor.getCaretModel().getLogicalPosition().line;
        Comparator<LineBookmark> comparator = Comparator.comparingInt(LineBookmark::getLine);
        bookmarks.sort(myForward ? comparator : comparator.reversed());
        for (LineBookmark bookmark : bookmarks) {
            if (myForward ? bookmark.getLine() > line : bookmark.getLine() < line) {
                return bookmark;
            }
        }
        LineBookmark first = bookmarks.getFirst();
        return BookmarkOccurrence.isCyclic() && first.getLine() != line ? first : null;
    }
}
