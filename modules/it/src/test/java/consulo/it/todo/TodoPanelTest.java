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
package consulo.it.todo;

import consulo.application.ReadAction;
import consulo.application.ui.util.TodoPanelSettings;
import consulo.content.scope.AbstractPackageSet;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.it.HeadlessModules;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.it.TreeTester;
import consulo.language.editor.scope.NamedScopeManager;
import consulo.language.editor.todo.TodoConfiguration;
import consulo.language.editor.todo.impl.internal.AllTodosTreeBuilder;
import consulo.language.editor.todo.impl.internal.CurrentFileTodosTreeBuilder;
import consulo.language.editor.todo.impl.internal.ScopeBasedTodosPanel;
import consulo.language.editor.todo.impl.internal.TodoPanel;
import consulo.language.editor.todo.impl.internal.TodoTreeBuilder;
import consulo.language.psi.PsiDocumentManager;
import consulo.project.Project;
import consulo.project.ProjectPropertiesComponent;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.TreeNode;
import consulo.ui.ex.OccurenceNavigator;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentFactory;
import consulo.undoRedo.CommandProcessor;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The tabs of the TODO tool window: what they find, and how they follow the changes of the files.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtendWith(HeadlessProjectExtension.class)
public class TodoPanelTest {
    private Disposable myDisposable;
    private Path myDirectory;
    private Project myProject;

    @BeforeEach
    public void setUp(HeadlessProjects projects) throws Exception {
        myDisposable = Disposable.newDisposable();
        myDirectory = projects.newDirectory();
        write("a.txt", "first\nTODO one\nsecond\n  TODO two\n");
        write("dir/b.txt", "FIXME three\n");
        write("dir/none.txt", "nothing\n");
        myProject = projects.open(myDirectory);
        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(myDirectory);
        HeadlessModules.createModule(myProject, "main", root);
        HeadlessProjects.awaitIdle(myProject);
    }

    @AfterEach
    public void tearDown() {
        HeadlessUIThread.run(() -> Disposer.dispose(myDisposable));
    }

    @Test
    public void filesWithItems() throws Exception {
        TodoPanel panel = createPanel(new TodoPanelSettings(), new AllTodosTreeBuilder(myProject));
        waitFor(() -> rows(panel).size() == 5);
        assertThat(rows(panel)).containsExactly(
            "a.txt",
            "(2, 1) TODO one",
            "(4, 3) TODO two",
            "b.txt",
            "(1, 1) FIXME three"
        );
    }

    @Test
    public void changedFileIsReadAgain() throws Exception {
        TodoPanel panel = createPanel(new TodoPanelSettings(), new AllTodosTreeBuilder(myProject));
        waitFor(() -> rows(panel).size() == 5);

        edit("a.txt", "TODO only\n");
        edit("dir/none.txt", "TODO new\n");
        edit("dir/b.txt", "done\n");
        waitFor(() -> rows(panel).size() == 4);
        assertThat(rows(panel)).containsExactly("a.txt", "(1, 1) TODO only", "none.txt", "(1, 1) TODO new");

        delete("dir");
        waitFor(() -> rows(panel).size() == 2);
        assertThat(rows(panel)).containsExactly("a.txt", "(1, 1) TODO only");
    }

    @Test
    public void nothingIsReadWhileThePanelIsNotSeen() throws Exception {
        TodoPanel panel = createPanel(new TodoPanelSettings(), new AllTodosTreeBuilder(myProject));
        waitFor(() -> rows(panel).size() == 5);

        HeadlessUIThread.run(() -> panel.setUpdatable(false));
        edit("a.txt", "TODO only\n");
        HeadlessProjects.awaitIdle(myProject);
        assertThat(rows(panel)).hasSize(5);

        HeadlessUIThread.run(() -> panel.setUpdatable(true));
        waitFor(() -> rows(panel).size() == 4);
        assertThat(rows(panel)).contains("(1, 1) TODO only");
    }

    @Test
    public void directories() throws Exception {
        TodoPanelSettings settings = new TodoPanelSettings();
        settings.arePackagesShown = true;
        TodoPanel panel = createPanel(settings, new AllTodosTreeBuilder(myProject));

        waitFor(() -> rows(panel).size() == 6);
        assertThat(rows(panel)).contains("dir", "b.txt", "(1, 1) FIXME three", "a.txt", "(2, 1) TODO one");
        assertThat(rows(panel).indexOf("dir")).isLessThan(rows(panel).indexOf("a.txt"));
    }

    @Test
    public void occurrences() throws Exception {
        TodoPanel panel = createPanel(new TodoPanelSettings(), new AllTodosTreeBuilder(myProject));
        waitFor(() -> rows(panel).size() == 5);

        List<String> selected = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            selected.add(go(panel, true));
        }
        assertThat(selected).containsExactly("(2, 1) TODO one", "(4, 3) TODO two", "(1, 1) FIXME three");
        waitFor(() -> !panel.getOccurenceNavigator().hasNextOccurence());
        assertThat(panel.getOccurenceNavigator().hasNextOccurence()).isFalse();

        assertThat(go(panel, false)).isEqualTo("(4, 3) TODO two");
    }

    @Test
    public void currentFile() throws Exception {
        CurrentFileTodosTreeBuilder builder = new CurrentFileTodosTreeBuilder(myProject);
        TodoPanel panel = createPanel(new TodoPanelSettings(), builder);
        assertThat(rows(panel)).isEmpty();

        builder.setFile(findFile("dir/b.txt"));
        waitFor(() -> !rows(panel).isEmpty());
        assertThat(rows(panel)).containsExactly("(1, 1) FIXME three");

        // the root is another one when the file has no items
        edit("dir/b.txt", "done\n");
        waitFor(() -> rows(panel).isEmpty());
        assertThat(rows(panel)).isEmpty();
    }

    @Test
    public void itemWithSeveralLines() throws Exception {
        AllTodosTreeBuilder builder = new AllTodosTreeBuilder(myProject);
        TodoPanel panel = createPanel(new TodoPanelSettings(), builder);
        waitFor(() -> rows(panel).size() == 5);

        edit("dir/b.txt", "text\n  FIXME three\n    second line\n     third line\n  not of it\n");
        String lines = "(2, 3) FIXME three\nsecond line\nthird line";
        waitFor(() -> dump(panel).contains(lines));
        assertThat(dump(panel)).contains(lines).doesNotContain("not of it");

        HeadlessUIThread.run(() -> TodoConfiguration.getInstance().setMultiLine(false));
        try {
            HeadlessUIThread.run(builder::rebuildCache);
            waitFor(() -> !dump(panel).contains("second line"));
            assertThat(dump(panel)).contains("(2, 3) FIXME three").doesNotContain("second line");
        }
        finally {
            HeadlessUIThread.run(() -> TodoConfiguration.getInstance().setMultiLine(true));
        }
    }

    @Test
    public void scopeIsFollowed() throws Exception {
        NamedScopeManager scopes = NamedScopeManager.getInstance(myProject);
        HeadlessUIThread.run(() -> scopes.setScopes(new NamedScope[]{scope("a.txt")}));
        ProjectPropertiesComponent.getInstance(myProject).setValue("TODO_SCOPE", "Test Scope");
        TodoPanel panel = createPanel(content -> new ScopeBasedTodosPanel(myProject, new TodoPanelSettings(), content));
        waitFor(() -> rows(panel).size() == 3);
        assertThat(rows(panel)).containsExactly("a.txt", "(2, 1) TODO one", "(4, 3) TODO two");

        // the scope is edited in the settings, and stays selected
        HeadlessUIThread.run(() -> scopes.setScopes(new NamedScope[]{scope("b.txt")}));
        waitFor(() -> rows(panel).size() == 2);
        assertThat(rows(panel)).containsExactly("b.txt", "(1, 1) FIXME three");
        assertThat(ProjectPropertiesComponent.getInstance(myProject).getValue("TODO_SCOPE")).isEqualTo("Test Scope");
    }

    private static NamedScope scope(String fileName) {
        return new NamedScope("Test Scope", new AbstractPackageSet("file:" + fileName) {
            @Override
            public boolean contains(VirtualFile file, Project project, @Nullable NamedScopesHolder holder) {
                return file.getName().equals(fileName);
            }
        });
    }

    private String dump(TodoPanel panel) {
        rows(panel);
        return TreeTester.of(panel.getTree()).dump();
    }

    private TodoPanel createPanel(TodoPanelSettings settings, TodoTreeBuilder builder) throws Exception {
        return createPanel(content -> new TodoPanel(myProject, settings, false, content, builder));
    }

    private TodoPanel createPanel(Function<Content, TodoPanel> factory) throws Exception {
        TodoPanel panel = HeadlessUIThread.compute(() -> {
            Content content = ContentFactory.getInstance().createUIContent(null, "todo", false);
            TodoPanel result = factory.apply(content);
            Disposer.register(myDisposable, result);
            result.setUpdatable(true);
            return result;
        });
        TreeTester.of(panel.getTree()).show();
        waitFor(() -> HeadlessUIThread.compute(() -> !panel.getTree().getRootNode().getLoadedChildren().isEmpty()));
        HeadlessProjects.awaitIdle(myProject);
        return panel;
    }

    /**
     * @return the elements below the first one, all of them opened
     */
    private List<String> rows(TodoPanel panel) {
        TreeTester<AbstractTreeNode> tester = TreeTester.of(panel.getTree());
        tester.settle();
        HeadlessUIThread.run(() -> panel.getTree().expandAll());
        tester.settle();
        return HeadlessUIThread.compute(() -> {
            List<String> rows = new ArrayList<>();
            collect(panel.getTree().getRootNode().getLoadedChildren().getFirst(), rows);
            return rows;
        });
    }

    private static void collect(TreeNode<AbstractTreeNode> parent, List<String> rows) {
        for (TreeNode<AbstractTreeNode> node : parent.getLoadedChildren()) {
            String text = node.getValue().getPresentation().getPresentableText().get();
            rows.add(text.substring(text.lastIndexOf('/') + 1));
            collect(node, rows);
        }
    }

    private String go(TodoPanel panel, boolean next) throws Exception {
        String before = selected(panel);
        OccurenceNavigator navigator = panel.getOccurenceNavigator();
        waitFor(() -> next ? navigator.hasNextOccurence() : navigator.hasPreviousOccurence());
        HeadlessUIThread.run(() -> {
            if (next) {
                navigator.goNextOccurence();
            }
            else {
                navigator.goPreviousOccurence();
            }
        });
        waitFor(() -> !selected(panel).equals(before));
        TreeTester.of(panel.getTree()).settle();
        HeadlessProjects.awaitIdle(myProject);
        return selected(panel);
    }

    private static String selected(TodoPanel panel) {
        return HeadlessUIThread.compute(() -> {
            TreeNode<AbstractTreeNode> node = panel.getTree().getSelectedNode();
            return node == null ? "" : node.getValue().getPresentation().getPresentableText().get();
        });
    }

    private void write(String name, String text) throws IOException {
        Path file = myDirectory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private VirtualFile findFile(String name) {
        return LocalFileSystem.getInstance().findFileByNioFile(myDirectory.resolve(name));
    }

    private void edit(String name, String text) throws Exception {
        Document document = ReadAction.compute(() -> FileDocumentManager.getInstance().getDocument(findFile(name)));
        HeadlessUIThread.run(
            () -> CommandProcessor.getInstance().newCommand().project(myProject).inWriteAction().run(() -> document.setText(text))
        );
        HeadlessUIThread.run(() -> PsiDocumentManager.getInstance(myProject).commitAllDocuments());
    }

    private void delete(String name) {
        VirtualFile file = findFile(name);
        HeadlessUIThread.run(() -> CommandProcessor.getInstance().newCommand().project(myProject).inWriteAction().run(() -> {
            try {
                file.delete(this);
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }));
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(50);
        }
    }
}
