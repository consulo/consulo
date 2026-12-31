// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.it.bookmark;

import consulo.application.ReadAction;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.provider.InvalidBookmark;
import consulo.bookmark.impl.internal.provider.LineBookmarkProvider;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.DocumentUtil;
import consulo.it.HeadlessModules;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.it.TreeTester;
import consulo.it.index.ScanningTestSupport;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.TreeNode;
import consulo.undoRedo.CommandProcessor;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(HeadlessProjectExtension.class)
public class BookmarkManagerTest {
    private static final String TEXT = "line 0\nline 1\noriginal\nline 3\n";

    private HeadlessProjects myProjects;
    private Path myDirectory;
    private Project myProject;

    @BeforeEach
    public void setUp(HeadlessProjects projects) throws Exception {
        myProjects = projects;
        myDirectory = projects.newDirectory();
        Files.createDirectories(myDirectory.resolve("dir"));
        Files.writeString(myDirectory.resolve("a.txt"), TEXT);
        Files.writeString(myDirectory.resolve("dir/b.txt"), "first\nsecond\n");
    }

    @Test
    public void wholeTextReplace() throws Exception {
        open();
        addBookmark(2);
        Bookmark before = getManager().getBookmarks().getFirst();
        edit(document -> document.setText(TEXT));
        settle();
        assertThat(getManager().getBookmarks()).containsExactly(before);
        assertThat(line()).isEqualTo(2);
    }

    @Test
    public void bookmarkSurvivesLineDeleteAndContentRestore() throws Exception {
        open();
        addBookmark(2);
        edit(document -> document.deleteString(document.getLineStartOffset(2) - 1, document.getLineEndOffset(2)));
        waitFor(() -> getManager().getBookmarks().getFirst() instanceof InvalidBookmark);
        List<Bookmark> deleted = getManager().getBookmarks();
        assertThat(deleted).hasSize(1).first().isInstanceOf(InvalidBookmark.class);
        assertThat(deleted.getFirst().getAttributes()).containsEntry("lineText", "original");

        edit(document -> document.setText(TEXT));
        waitFor(() -> getManager().getBookmarks().getFirst() instanceof LineBookmark);
        assertThat(getManager().getBookmarks()).hasSize(1);
        assertThat(line()).isEqualTo(2);
        assertThat(lineText()).isEqualTo("original");
    }

    @Test
    public void wholeTextReplaceInsideBulkUpdateStillReanchorsByLineText() throws Exception {
        open();
        addBookmark(2);
        edit(document -> DocumentUtil.executeInBulk(document, true, () -> document.setText("inserted\n" + TEXT)));
        waitFor(() -> line() == 3);
        assertThat(getManager().getBookmarks()).hasSize(1);
        assertThat(line()).isEqualTo(3);
        assertThat(lineText()).isEqualTo("original");
    }

    @Test
    public void bookmarkSurvivesBulkEditOnItsLine() throws Exception {
        open();
        addBookmark(2);
        getManager().setType(getManager().getBookmarks().getFirst(), BookmarkType.DIGIT_4);
        edit(document -> DocumentUtil.executeInBulk(document, true, () -> replaceLine(document, 2, "renamed")));
        settle();
        assertThat(line()).isEqualTo(2);
        assertThat(getManager().getType(live())).isEqualTo(BookmarkType.DIGIT_4);
    }

    @Test
    public void bookmarkFollowsLineShift() throws Exception {
        open();
        addBookmark(2);
        edit(document -> document.insertString(0, "one\ntwo\n"));
        waitFor(() -> line() == 4);
        assertThat(line()).isEqualTo(4);

        edit(document -> DocumentUtil.executeInBulk(document, true, () -> {
            replaceLine(document, 4, "renamed");
            document.deleteString(document.getLineStartOffset(1), document.getLineStartOffset(2));
        }));
        waitFor(() -> line() == 3);
        assertThat(line()).isEqualTo(3);
    }

    @Test
    public void firstEditLeavesOneMemorialFurtherEditsAreSilent() throws Exception {
        open();
        addBookmark(2);
        for (String text : List.of("first edit", "second edit", "third edit")) {
            edit(document -> replaceLine(document, 2, text));
            waitFor(() -> text.equals(lineText()) && !memorials().isEmpty());
            assertThat(lineText()).isEqualTo(text);
            assertThat(memorials()).containsExactly("original");
        }

        edit(document -> replaceLine(document, 2, "original"));
        waitFor(() -> memorials().isEmpty() && "original".equals(lineText()));
        assertThat(getManager().getBookmarks()).hasSize(1);
        assertThat(lineText()).isEqualTo("original");
    }

    @Test
    public void mnemonicBelongsToOneBookmark() throws Exception {
        open();
        Bookmark first = addBookmark(0);
        Bookmark second = addBookmark(1);
        getManager().setType(first, BookmarkType.LETTER_A);
        assertThat(getManager().getBookmark(BookmarkType.LETTER_A)).isEqualTo(first);
        assertThat(getManager().getAssignedTypes()).contains(BookmarkType.LETTER_A);

        getManager().remove(first);
        assertThat(getManager().getBookmark(BookmarkType.LETTER_A)).isNull();
        assertThat(getManager().getBookmarks()).containsExactly(second);
    }

    @Test
    public void groupsAndOrderAreRestored() throws Exception {
        open();
        Bookmark line = addBookmark(2);
        BookmarkGroup group = getManager().addGroup("Second", false);
        assertThat(group).isNotNull();
        Bookmark directory = bookmark(findFile("dir"));
        Bookmark file = bookmark(findFile("dir/b.txt"));
        group.add(directory, BookmarkType.DIGIT_1, "the directory");
        group.add(file, BookmarkType.DEFAULT);
        List<Bookmark> order = group.getBookmarks();

        ScanningTestSupport.saveProject(myProject, myProject.getApplication());
        String saved = Files.readString(myDirectory.resolve(".consulo/workspace.xml"));
        assertThat(saved).contains("BookmarksManager").contains("Second");
        myProjects.close(myProject);
        open();
        waitFor(() -> getManager().getBookmarks().size() == 3);

        assertThat(getManager().getGroups()).extracting(BookmarkGroup::getName).contains("Second");
        BookmarkGroup restored = getManager().getGroup("Second");
        assertThat(restored.getBookmarks()).extracting(it -> it.getAttributes().get("url"))
            .containsExactlyElementsOf(order.stream().map(it -> it.getAttributes().get("url")).toList());
        Bookmark restoredDirectory = getManager().getBookmark(BookmarkType.DIGIT_1);
        assertThat(restored.getDescription(restoredDirectory)).isEqualTo("the directory");
        assertThat(line()).isEqualTo(((LineBookmark) line).getLine());
    }

    @Test
    public void bookmarksAndFavoritesOfOlderVersion() throws Exception {
        String root = "file://$PROJECT_DIR$";
        Files.createDirectories(myDirectory.resolve(".consulo"));
        Files.writeString(myDirectory.resolve(".consulo/workspace.xml"), """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="BookmarkManagerImpl">
                <bookmark url="%1$s/a.txt" description="the last" line="2" mnemonic="3" />
                <bookmark url="%1$s/dir/b.txt" line="0" />
              </component>
              <component name="FavoritesManager">
                <favorites_list name="Mine">
                  <favorite_root url="%1$s/dir" module="main" type="directory" />
                  <favorite_root url="%1$s/a.txt" module="main" type="psiFile" />
                </favorites_list>
              </component>
            </project>
            """.formatted(root));
        open();
        waitFor(() -> getManager().getBookmarks().size() == 4);

        LineBookmark bookmark = (LineBookmark) getManager().getBookmark(BookmarkType.DIGIT_3);
        assertThat(bookmark).isNotNull();
        assertThat(bookmark.getLine()).isEqualTo(2);
        BookmarkGroup lines = getManager().getGroups(bookmark).getFirst();
        assertThat(lines.getName()).isEqualTo(myProject.getName());
        assertThat(lines.getDescription(bookmark)).isEqualTo("the last");
        assertThat(lines.getBookmarks()).hasSize(2);

        BookmarkGroup favorites = getManager().getGroup("Mine");
        assertThat(favorites).isNotNull();
        assertThat(favorites.getBookmarks()).extracting(it -> ((FileBookmark) it).getFile().getName())
            .containsExactlyInAnyOrder("dir", "a.txt");

        ScanningTestSupport.saveProject(myProject, myProject.getApplication());
        String saved = Files.readString(myDirectory.resolve(".consulo/workspace.xml"));
        assertThat(saved).doesNotContain("BookmarkManagerImpl").doesNotContain("FavoritesManager").contains("BookmarksManager");
    }

    @Test
    public void window() throws Exception {
        open();
        addBookmark(1);
        addBookmark(2);
        BookmarkGroup group = getManager().addGroup("Second", false);
        group.add(bookmark(findFile("dir")), BookmarkType.DEFAULT);

        BookmarksView view = HeadlessUIThread.compute(() -> new BookmarksView(myProject, false));
        try {
            TreeTester.of(view.getTree()).show();
            waitFor(() -> rows(view).size() >= 7);
            assertThat(rows(view)).contains("a.txt", "Second", "dir", "b.txt");
            assertThat(rows(view).indexOf("Second")).isLessThan(rows(view).indexOf("dir"));

            getManager().remove(group.getBookmarks().getFirst());
            waitFor(() -> !rows(view).contains("dir"));
            assertThat(rows(view)).contains("Second").doesNotContain("dir");
        }
        finally {
            HeadlessUIThread.run(() -> Disposer.dispose(view));
        }
    }

    private void open() throws Exception {
        myProject = myProjects.open(myDirectory);
        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(myDirectory);
        HeadlessModules.createModule(myProject, "main", root);
        HeadlessProjects.awaitIdle(myProject);
    }

    private BookmarksManager getManager() {
        return BookmarksManager.getInstance(myProject);
    }

    private Bookmark addBookmark(int line) throws Exception {
        Bookmark bookmark = ReadAction.compute(() -> LineBookmarkProvider.find(myProject).createBookmark(findFile("a.txt"), line));
        assertThat(bookmark).isInstanceOf(LineBookmark.class);
        HeadlessUIThread.run(() -> getManager().add(bookmark, BookmarkType.DEFAULT));
        settle();
        return bookmark;
    }

    private Bookmark bookmark(VirtualFile file) {
        return ReadAction.compute(() -> getManager().createBookmark(file));
    }

    private @Nullable LineBookmark live() {
        return getManager().getBookmarks().stream()
            .filter(LineBookmark.class::isInstance)
            .map(LineBookmark.class::cast)
            .findFirst()
            .orElse(null);
    }

    private int line() {
        LineBookmark bookmark = live();
        return bookmark == null ? -1 : bookmark.getLine();
    }

    private @Nullable String lineText() {
        LineBookmark bookmark = live();
        return bookmark == null ? null : bookmark.getAttributes().get("lineText");
    }

    private List<String> memorials() {
        return getManager().getBookmarks().stream()
            .filter(InvalidBookmark.class::isInstance)
            .map(it -> it.getAttributes().get("lineText"))
            .toList();
    }

    private List<String> rows(BookmarksView view) {
        TreeTester<AbstractTreeNode> tester = TreeTester.of(view.getTree());
        tester.settle();
        HeadlessUIThread.run(() -> view.getTree().expandAll());
        tester.settle();
        return HeadlessUIThread.compute(() -> {
            List<String> rows = new ArrayList<>();
            collect(view.getTree().getRootNode(), rows);
            return rows;
        });
    }

    private static void collect(TreeNode<AbstractTreeNode> parent, List<String> rows) {
        for (TreeNode<AbstractTreeNode> node : parent.getLoadedChildren()) {
            rows.add(node.getValue().getPresentation().getPresentableText().get());
            collect(node, rows);
        }
    }

    private static void replaceLine(Document document, int line, String text) {
        document.replaceString(document.getLineStartOffset(line), document.getLineEndOffset(line), text);
    }

    private VirtualFile findFile(String name) {
        return LocalFileSystem.getInstance().findFileByNioFile(myDirectory.resolve(name));
    }

    private void edit(Consumer<Document> action) {
        Document document = ReadAction.compute(() -> FileDocumentManager.getInstance().getDocument(findFile("a.txt")));
        HeadlessUIThread.run(
            () -> CommandProcessor.getInstance().newCommand().project(myProject).inWriteAction().run(() -> action.accept(document))
        );
    }

    private void settle() throws Exception {
        HeadlessProjects.awaitIdle(myProject);
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + 15_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(50);
        }
    }
}
