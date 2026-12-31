// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.util.DebouncedUpdates;
import consulo.application.util.diff.Diff;
import consulo.application.util.diff.FilesTooBigForDiffException;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkProvider;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FavoriteUrl;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.BookmarksManagerImpl;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.RangeMarker;
import consulo.document.event.BulkAwareDocumentListener;
import consulo.document.event.DocumentEvent;
import consulo.document.event.FileDocumentManagerListener;
import consulo.document.impl.event.DocumentEventImpl;
import consulo.document.util.TextRange;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFileSystemItem;
import consulo.language.psi.PsiUtilCore;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.virtualFileSystem.event.AsyncFileListener;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.event.VFileCreateEvent;
import consulo.virtualFileSystem.event.VFileDeleteEvent;
import consulo.virtualFileSystem.event.VFileEvent;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@ExtensionImpl(order = "last")
public class LineBookmarkProvider implements BookmarkProvider {
    private final Project myProject;

    private final @Nullable DebouncedUpdates<Object> validateQueue;
    private final @Nullable DebouncedUpdates<VirtualFile> bookmarkEditQueue;

    private record LineTexts(Document document, Map<LineBookmarkImpl, String> texts) {
    }

    private volatile @Nullable LineTexts lineTextsBeforeWholeTextReplace;

    @Inject
    public LineBookmarkProvider(Project project) {
        myProject = project;
        if (project.isDefault()) {
            validateQueue = null;
            bookmarkEditQueue = null;
            return;
        }
        validateQueue = new DebouncedUpdates<>(project, "validate-bookmarks", 100, true, ignored -> validateAndUpdate());
        bookmarkEditQueue = new DebouncedUpdates<>(project, "bookmark-edit", 2000, false, this::onBookmarkEdit);
        EditorFactory.getInstance().getEventMulticaster().addDocumentListener(new BookmarkDocumentListener(), project);
        VirtualFileManager.getInstance().addAsyncFileListener(this::prepareChange, project);
        Application.get().getMessageBus().connect(project).subscribe(FileDocumentManagerListener.class, new FileDocumentManagerListener() {
            @Override
            public void beforeDocumentSaving(Document document) {
                VirtualFile file = FileDocumentManager.getInstance().getFile(document);
                if (file != null && !(file instanceof LightVirtualFile)) {
                    bookmarkEditQueue.queue(file);
                }
            }
        });
    }

    public static @Nullable LineBookmarkProvider find(Project project) {
        return project.isDisposed() ? null : project.getExtensionPoint(BookmarkProvider.class).findExtension(LineBookmarkProvider.class);
    }

    @Override
    public int getWeight() {
        return Integer.MIN_VALUE;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    private BookmarksManager getManager() {
        return BookmarksManager.getInstance(myProject);
    }

    @Override
    public int compare(Bookmark bookmark1, Bookmark bookmark2) {
        FileBookmark fileBookmark1 = bookmark1 instanceof FileBookmark it ? it : null;
        FileBookmark fileBookmark2 = bookmark2 instanceof FileBookmark it ? it : null;
        if (fileBookmark1 == null && fileBookmark2 == null) {
            return 0;
        }
        if (fileBookmark1 == null) {
            return -1;
        }
        if (fileBookmark2 == null) {
            return 1;
        }
        VirtualFile file1 = fileBookmark1.getFile();
        VirtualFile file2 = fileBookmark2.getFile();
        if (file1.equals(file2)) {
            LineBookmark lineBookmark1 = bookmark1 instanceof LineBookmark it ? it : null;
            LineBookmark lineBookmark2 = bookmark2 instanceof LineBookmark it ? it : null;
            if (lineBookmark1 == null && lineBookmark2 == null) {
                return 0;
            }
            if (lineBookmark1 == null) {
                return -1;
            }
            if (lineBookmark2 == null) {
                return 1;
            }
            return Integer.compare(lineBookmark1.getLine(), lineBookmark2.getLine());
        }
        if (file1.isDirectory() && !file2.isDirectory()) {
            return -1;
        }
        if (!file1.isDirectory() && file2.isDirectory()) {
            return 1;
        }
        return StringUtil.naturalCompare(file1.getPresentableName(), file2.getPresentableName());
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(Map<String, String> map) {
        String url = map.get("url");
        if (url == null) {
            return null;
        }
        int line = StringUtil.parseInt(map.get("line"), -1);
        String lineText = map.get("lineText");
        String memorialKey = map.get("memorialKey");
        boolean isMemorial = "true".equals(map.get("memorial"));
        Bookmark bookmark = createValidBookmark(url, line, lineText, isMemorial ? null : memorialKey);
        return bookmark != null ? bookmark : new InvalidBookmark(this, url, line, lineText, memorialKey, isMemorial);
    }

    @Override
    @RequiredReadAction
    public @Nullable Bookmark createBookmark(@Nullable Object context) {
        return switch (context) {
            case FavoriteUrl url -> switch (url.type()) {
                case FavoriteUrl.TYPE_DIRECTORY, FavoriteUrl.TYPE_PSI_FILE -> createBookmark(Map.of("url", url.url()));
                default -> null;
            };
            case PsiElement element -> createBookmark(element);
            case VirtualFile file -> createBookmark(file, -1);
            case null, default -> null;
        };
    }

    public @Nullable FileBookmark createBookmark(VirtualFile file, int line) {
        return createBookmark(file, line, null, null);
    }

    @Nullable FileBookmark createBookmark(VirtualFile file, int line, @Nullable String expectedText, @Nullable String memorialKey) {
        if (!file.isValid() || file instanceof LightVirtualFile) {
            return null;
        }
        return line >= 0 ? new LineBookmarkImpl(this, file, line, expectedText, memorialKey) : new FileBookmarkImpl(this, file);
    }

    public @Nullable FileBookmark createBookmark(Editor editor, @Nullable Integer line) {
        if (editor.isOneLineMode()) {
            return null;
        }
        VirtualFile file = FileDocumentManager.getInstance().getFile(editor.getDocument());
        return file == null ? null : createBookmark(file, line != null ? line : editor.getCaretModel().getLogicalPosition().line);
    }

    @RequiredReadAction
    private @Nullable Bookmark createValidBookmark(String url, int line, @Nullable String expectedText, @Nullable String memorialKey) {
        VirtualFile file = VirtualFileManager.getInstance().findFileByUrl(url);
        if (file == null) {
            return null;
        }
        if (expectedText != null && line >= 0) {
            Document document = FileDocumentManager.getInstance().getDocument(file);
            if (document == null || !expectedText.equals(readLineText(document, line))) {
                return null;
            }
        }
        return createBookmark(file, line, expectedText, memorialKey);
    }

    @RequiredReadAction
    private @Nullable FileBookmark createBookmark(PsiElement element) {
        if (element instanceof PsiFileSystemItem item) {
            VirtualFile file = item.getVirtualFile();
            return file == null ? null : createBookmark(file, -1);
        }
        if (element instanceof PsiCompiledElement) {
            return null;
        }
        VirtualFile file = PsiUtilCore.getVirtualFile(element);
        if (file == null || file instanceof LightVirtualFile) {
            return null;
        }
        Document document = FileDocumentManager.getInstance().getDocument(file);
        if (document == null) {
            return null;
        }
        int offset = element.getTextOffset();
        return offset >= 0 && offset <= document.getTextLength() ? createBookmark(file, document.getLineNumber(offset)) : null;
    }

    private class BookmarkDocumentListener implements BulkAwareDocumentListener {
        @Override
        public void beforeDocumentChange(DocumentEvent event) {
            if (isWholeTextReplaced(event)) {
                captureLineTexts(event.getDocument());
            }
            BulkAwareDocumentListener.super.beforeDocumentChange(event);
        }

        @Override
        public void beforeDocumentChangeNonBulk(DocumentEvent event) {
            captureExpectedText(event.getDocument());
        }

        @Override
        public void bulkUpdateStarting(Document document) {
            captureExpectedText(document);
        }

        @Override
        public void documentChangedNonBulk(DocumentEvent event) {
            afterDocumentChange(event.getDocument(), event);
        }

        @Override
        public void bulkUpdateFinished(Document document) {
            afterDocumentChange(document, null);
        }

        @Override
        public void documentChanged(DocumentEvent event) {
            if (isWholeTextReplaced(event) && event.getDocument().isInBulkUpdate()) {
                afterDocumentChange(event.getDocument(), event);
            }
            else {
                BulkAwareDocumentListener.super.documentChanged(event);
            }
        }
    }

    private static boolean isWholeTextReplaced(DocumentEvent event) {
        return event.isWholeTextReplaced();
    }

    private void captureLineTexts(Document document) {
        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        if (file == null) {
            return;
        }
        Map<LineBookmarkImpl, String> lineTexts = new HashMap<>();
        for (LineBookmarkImpl bookmark : getLineBookmarks(file)) {
            String text = readLineText(document, bookmark.getLine());
            if (text != null) {
                lineTexts.put(bookmark, text);
            }
        }
        lineTextsBeforeWholeTextReplace = new LineTexts(document, lineTexts);
    }

    private List<LineBookmarkImpl> getLineBookmarks(VirtualFile file) {
        List<LineBookmarkImpl> bookmarks = new ArrayList<>();
        for (Bookmark bookmark : getManager().getBookmarks()) {
            if (bookmark instanceof LineBookmarkImpl lineBookmark && lineBookmark.getFile().equals(file)) {
                bookmarks.add(lineBookmark);
            }
        }
        return bookmarks;
    }

    private List<InvalidBookmark> getInvalidBookmarks(VirtualFile file) {
        List<InvalidBookmark> bookmarks = new ArrayList<>();
        for (Bookmark bookmark : getManager().getBookmarks()) {
            if (bookmark instanceof InvalidBookmark invalidBookmark && invalidBookmark.getUrl().equals(file.getUrl())) {
                bookmarks.add(invalidBookmark);
            }
        }
        return bookmarks;
    }

    private void afterDocumentChange(Document document, @Nullable DocumentEvent event) {
        LineTexts lineTexts = lineTextsBeforeWholeTextReplace;
        Map<LineBookmarkImpl, String> lineTextsBefore =
            lineTexts != null && lineTexts.document() == document ? lineTexts.texts() : Map.of();
        lineTextsBeforeWholeTextReplace = null;
        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        if (file == null || file instanceof LightVirtualFile) {
            return;
        }

        boolean wholeTextReplaced = event != null && isWholeTextReplaced(event);
        if (wholeTextReplaced && updateBookmarksUsingDiffMapping(file, document, event, lineTextsBefore)) {
            return;
        }

        validateBookmarksUsingRangeMarker(file, document);

        if (!wholeTextReplaced && bookmarkEditQueue != null) {
            bookmarkEditQueue.queue(file);
            if (!getInvalidBookmarks(file).isEmpty()) {
                requestValidation();
            }
        }
    }

    private void validateBookmarksUsingRangeMarker(VirtualFile file, Document document) {
        BookmarksManagerImpl manager = (BookmarksManagerImpl) getManager();
        Map<LineBookmarkImpl, Integer> map = new TreeMap<>(Comparator.comparingInt(LineBookmarkImpl::getLine));
        Set<Integer> set = new HashSet<>();
        for (LineBookmarkImpl bookmark : getLineBookmarks(file)) {
            RangeMarker rangeMarker = manager.findLineHighlighter(bookmark);
            if (rangeMarker == null) {
                rangeMarker = bookmark.getRangeMarker();
            }
            int line = rangeMarker != null && rangeMarker.isValid() ? document.getLineNumber(rangeMarker.getStartOffset()) : -1;
            if (bookmark.getLine() == line) {
                set.add(line);
            }
            else {
                map.put(bookmark, line);
            }
        }
        if (map.isEmpty()) {
            return;
        }
        Map<Bookmark, @Nullable Bookmark> bookmarks = new HashMap<>();
        for (Map.Entry<LineBookmarkImpl, Integer> entry : map.entrySet()) {
            LineBookmarkImpl bookmark = entry.getKey();
            int line = entry.getValue();
            if (line < 0) {
                bookmarks.put(bookmark, bookmark.invalidated());
            }
            else {
                bookmarks.put(bookmark, set.add(line) ? bookmark.movedTo(line, readLineText(document, line)) : null);
            }
        }
        manager.update(bookmarks);
    }

    private static class LineTextIndexBuilder {
        private final Document myDocument;

        private LineTextIndexBuilder(Document document) {
            myDocument = document;
        }

        private int findLineByText(String text, int preferredLine) {
            if (text.equals(readLineText(myDocument, preferredLine))) {
                return preferredLine;
            }

            for (int distance = 1; distance < Math.max(myDocument.getLineCount(), preferredLine + 1); distance++) {
                if (text.equals(readLineText(myDocument, preferredLine - distance))) {
                    return preferredLine - distance;
                }
                if (text.equals(readLineText(myDocument, preferredLine + distance))) {
                    return preferredLine + distance;
                }
            }

            return -1;
        }
    }

    private static void updateLineBookmark(
        LineBookmarkImpl bookmark,
        DocumentEventImpl event,
        Document document,
        LineTextIndexBuilder indexBuilder,
        Set<Integer> processedLines,
        Map<Bookmark, @Nullable Bookmark> updates,
        @Nullable String lineTextBefore
    ) throws FilesTooBigForDiffException {
        int mappedLine = event.translateLineViaDiffStrict(bookmark.getLine());
        String expectedText = bookmark.getExpectedText();
        String mappedLineText = readLineText(document, mappedLine);

        if (mappedLineText != null && (mappedLineText.equals(expectedText) || mappedLineText.equals(lineTextBefore))) {
            if (!processedLines.add(mappedLine)) {
                updates.put(bookmark, bookmark.invalidated());
            }
            else if (bookmark.getLine() != mappedLine) {
                updates.put(bookmark, bookmark.movedTo(mappedLine));
            }
        }
        else if (expectedText != null) {
            int preferredLine = mappedLine >= 0 ? mappedLine : bookmark.getLine();
            int foundLine = indexBuilder.findLineByText(expectedText, preferredLine);
            updates.put(bookmark, foundLine >= 0 && processedLines.add(foundLine) ? bookmark.movedTo(foundLine) : bookmark.invalidated());
        }
        else {
            updates.put(bookmark, bookmark.invalidated());
        }
    }

    private void tryRestoreInvalidBookmark(
        InvalidBookmark bookmark,
        VirtualFile file,
        Document document,
        DocumentEventImpl event,
        LineTextIndexBuilder indexBuilder,
        Set<Integer> processedLines,
        Map<Bookmark, @Nullable Bookmark> updates
    ) {
        String expectedText = bookmark.getExpectedText();
        if (expectedText == null) {
            return;
        }

        Set<Integer> insertedLines;
        try {
            insertedLines = findInsertedLines(document, event);
        }
        catch (FilesTooBigForDiffException ignored) {
            insertedLines = Set.of();
        }

        if (!insertedLines.isEmpty()) {
            for (int line : insertedLines) {
                if (expectedText.equals(readLineText(document, line))) {
                    updates.put(bookmark, processedLines.add(line)
                        ? createBookmark(file, line, expectedText, bookmark.getRestoredMemorialKey())
                        : null);
                    return;
                }
            }
        }
        else {
            int foundLine = indexBuilder.findLineByText(expectedText, bookmark.getLine());
            if (foundLine >= 0) {
                updates.put(bookmark, processedLines.add(foundLine)
                    ? createBookmark(file, foundLine, expectedText, bookmark.getRestoredMemorialKey())
                    : null);
            }
        }
    }

    private static Set<Integer> findInsertedLines(Document document, DocumentEventImpl event) throws FilesTooBigForDiffException {
        Set<Integer> mappedNewLines = new HashSet<>();

        int startLine = document.getLineNumber(event.getOffset());
        int oldFragmentLineCount = Diff.splitLines(event.getOldFragment()).length;
        int newFragmentLineCount = Diff.splitLines(event.getNewFragment()).length;

        for (int oldLine = startLine; oldLine < startLine + oldFragmentLineCount; oldLine++) {
            int newLine = event.translateLineViaDiffStrict(oldLine);
            if (newLine >= 0) {
                mappedNewLines.add(newLine);
            }
        }

        Set<Integer> insertedLines = new HashSet<>();
        for (int newLine = startLine; newLine < startLine + newFragmentLineCount; newLine++) {
            if (!mappedNewLines.contains(newLine)) {
                insertedLines.add(newLine);
            }
        }

        return insertedLines;
    }

    private boolean updateBookmarksUsingDiffMapping(
        VirtualFile file,
        Document document,
        DocumentEvent event,
        Map<LineBookmarkImpl, String> lineTextsBefore
    ) {
        if (!(event instanceof DocumentEventImpl eventImpl)) {
            return false;
        }

        try {
            Map<Bookmark, @Nullable Bookmark> updates = new HashMap<>();
            Set<Integer> processedLines = new HashSet<>();
            LineTextIndexBuilder indexBuilder = new LineTextIndexBuilder(document);

            List<InvalidBookmark> invalidBookmarks = getInvalidBookmarks(file);
            for (LineBookmarkImpl bookmark : getLineBookmarks(file)) {
                updateLineBookmark(
                    bookmark, eventImpl, document, indexBuilder, processedLines, updates, lineTextsBefore.get(bookmark)
                );
            }
            for (InvalidBookmark bookmark : invalidBookmarks) {
                tryRestoreInvalidBookmark(bookmark, file, document, eventImpl, indexBuilder, processedLines, updates);
            }

            if (!updates.isEmpty()) {
                getManager().update(updates);
            }
            return true;
        }
        catch (FilesTooBigForDiffException ignored) {
            return false;
        }
    }

    private AsyncFileListener.@Nullable ChangeApplier prepareChange(List<? extends VFileEvent> events) {
        for (VFileEvent event : events) {
            if (event instanceof VFileCreateEvent || event instanceof VFileDeleteEvent || event instanceof VFileContentChangeEvent) {
                requestValidation();
                break;
            }
        }
        return null;
    }

    public void requestValidation() {
        if (validateQueue != null) {
            validateQueue.queue(this);
        }
    }

    public boolean hasPendingUpdates() {
        return validateQueue != null && !validateQueue.isAllExecuted() || bookmarkEditQueue != null && !bookmarkEditQueue.isAllExecuted();
    }

    private void onBookmarkEdit(Set<VirtualFile> files) {
        BookmarksManager manager = getManager();

        Map<Bookmark, @Nullable Bookmark> replacements = ReadAction.compute(() -> {
            Map<Bookmark, @Nullable Bookmark> result = new HashMap<>();
            for (Bookmark it : manager.getBookmarks()) {
                if (!(it instanceof LineBookmarkImpl bookmark) || !files.contains(bookmark.getFile())) {
                    continue;
                }
                String oldExpectedText = bookmark.getExpectedText();
                Document document = FileDocumentManager.getInstance().getCachedDocument(bookmark.getFile());
                String currentText = document == null ? null : readLineText(document, bookmark.getLine());
                if (oldExpectedText == null || currentText == null || currentText.equals(oldExpectedText)) {
                    continue;
                }
                String memorialKey = bookmark.getMemorialKey() != null ? bookmark.getMemorialKey() : UUID.randomUUID().toString();
                result.put(bookmark, new LineBookmarkImpl(this, bookmark.getFile(), bookmark.getLine(), currentText, memorialKey));
            }
            return result;
        });

        if (replacements.isEmpty()) {
            return;
        }
        manager.update(replacements);

        for (Map.Entry<Bookmark, @Nullable Bookmark> entry : replacements.entrySet()) {
            LineBookmarkImpl original = (LineBookmarkImpl) entry.getKey();
            if (original.isMemorialAdded() || !(entry.getValue() instanceof LineBookmarkImpl replacement)) {
                continue;
            }
            InvalidBookmark memorial = new InvalidBookmark(
                this,
                original.getFile().getUrl(),
                original.getLine(),
                original.getExpectedText(),
                replacement.getMemorialKey(),
                true
            );
            for (BookmarkGroup group : manager.getGroups(original)) {
                group.add(memorial, BookmarkType.DEFAULT, null);
            }
        }
    }

    private void captureExpectedText(Document document) {
        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        if (file != null) {
            for (LineBookmarkImpl bookmark : getLineBookmarks(file)) {
                bookmark.ensureExpectedTextInitialized(document);
            }
        }
    }

    private void validateAndUpdate() {
        BookmarksManager manager = getManager();
        Map<Bookmark, @Nullable Bookmark> bookmarks = ReadAction.nonBlocking(() -> {
            Map<String, LineTextIndexBuilder> indexBuilderCache = new HashMap<>();
            Map<Bookmark, @Nullable Bookmark> result = new HashMap<>();
            for (Bookmark bookmark : manager.getBookmarks()) {
                Bookmark validated = validate(bookmark, indexBuilderCache);
                if (validated != null) {
                    result.put(bookmark, validated);
                }
            }
            return result;
        }).expireWith(myProject).executeSynchronously();
        if (!bookmarks.isEmpty()) {
            manager.update(bookmarks);
        }
    }

    @RequiredReadAction
    private @Nullable Bookmark validate(Bookmark it, Map<String, LineTextIndexBuilder> indexBuilderCache) {
        if (it instanceof InvalidBookmark bookmark) {
            String url = bookmark.getUrl();
            String expectedText = bookmark.getExpectedText();
            Bookmark created = createValidBookmark(url, bookmark.getLine(), expectedText, bookmark.getRestoredMemorialKey());
            if (created != null) {
                return created;
            }

            if (expectedText != null && bookmark.getLine() >= 0) {
                LineTextIndexBuilder indexBuilder = indexBuilderCache.get(url);
                if (indexBuilder == null) {
                    VirtualFile file = VirtualFileManager.getInstance().findFileByUrl(url);
                    Document document = file == null ? null : FileDocumentManager.getInstance().getDocument(file);
                    if (document == null) {
                        return null;
                    }
                    indexBuilder = new LineTextIndexBuilder(document);
                    indexBuilderCache.put(url, indexBuilder);
                }
                int foundLine = indexBuilder.findLineByText(expectedText, bookmark.getLine());
                if (foundLine >= 0) {
                    return createValidBookmark(url, foundLine, expectedText, bookmark.getRestoredMemorialKey());
                }
            }
            return null;
        }
        if (it instanceof FileBookmarkImpl bookmark) {
            return bookmark.getFile().isValid() ? null : new InvalidBookmark(this, bookmark.getFile().getUrl(), -1, null, null, false);
        }
        if (it instanceof LineBookmarkImpl bookmark) {
            return bookmark.getFile().isValid() ? null : bookmark.invalidated();
        }
        return null;
    }

    @RequiredReadAction
    public static @Nullable String readLineText(LineBookmark bookmark) {
        if (bookmark instanceof LineBookmarkImpl lineBookmark && lineBookmark.getExpectedText() != null) {
            return lineBookmark.getExpectedText();
        }
        Document document = FileDocumentManager.getInstance().getDocument(bookmark.getFile());
        return document == null ? null : readLineText(document, bookmark.getLine());
    }

    public static @Nullable String readLineText(Document document, int line) {
        if (line < 0 || document.getLineCount() <= line) {
            return null;
        }
        int start = document.getLineStartOffset(line);
        int end = document.getLineEndOffset(line);
        return start < 0 || end < start ? null : document.getText(TextRange.create(start, end));
    }
}
