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
package consulo.it.vcs;

import consulo.dataContext.DataManager;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.Component;
import consulo.ui.Table;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.layout.Layout;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.RepositoryLocation;
import consulo.versionControlSystem.VcsDataKeys;
import consulo.versionControlSystem.history.DiffFromHistoryHandler;
import consulo.versionControlSystem.history.HistoryAsTreeProvider;
import consulo.versionControlSystem.history.VcsAbstractHistorySession;
import consulo.versionControlSystem.history.VcsAppendableHistorySessionPartner;
import consulo.versionControlSystem.history.VcsDependentHistoryComponents;
import consulo.versionControlSystem.history.VcsFileRevision;
import consulo.versionControlSystem.history.VcsHistoryProvider;
import consulo.versionControlSystem.history.VcsHistorySession;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import consulo.versionControlSystem.impl.internal.history.FileHistoryRefresher;
import consulo.versionControlSystem.util.VcsUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

import static consulo.it.index.ScanningTestSupport.waitFor;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The tabs with the history of a file: they are filled while the vcs is still answering.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtendWith(HeadlessProjectExtension.class)
public class FileHistoryTest {
    private static final int END = -1;

    private Project myProject;
    private Path myDirectory;
    private AbstractVcs<?> myVcs;
    private TestHistoryProvider myProvider;

    @BeforeEach
    public void setUp(HeadlessProjects projects) throws Exception {
        myDirectory = projects.newDirectory();
        Files.writeString(myDirectory.resolve("a.txt"), "a");
        Files.writeString(myDirectory.resolve("b.txt"), "b");
        myProject = projects.open(myDirectory);
        HeadlessProjects.awaitIdle(myProject);
        myVcs = new AbstractVcs<>(myProject, "FileHistoryTestVcs") {
            @Override
            public LocalizeValue getDisplayName() {
                return LocalizeValue.of("Test");
            }
        };
        myProvider = new TestHistoryProvider();
    }

    @Test
    public void selectionIsKeptWhileRevisionsAreLoading() throws Exception {
        BlockingQueue<Integer> revisions = show("a.txt");
        for (int i = 20; i > 15; i--) {
            revisions.add(i);
        }
        waitFor("the first revisions must be shown", () -> shown("a.txt").equals(List.of("20", "19", "18", "17", "16")));

        Table<VcsFileRevision> table = table("a.txt");
        HeadlessUIThread.run(() -> table.select(table.getDataModel().get(1)));
        for (int i = 15; i > 10; i--) {
            revisions.add(i);
        }
        waitFor("the next revisions must be shown", () -> shown("a.txt").size() == 10);
        revisions.add(END);

        assertThat(selected("a.txt")).containsExactly("19");
    }

    @Test
    public void historyOfTwoFilesIsLoadedAtTheSameTime() throws Exception {
        BlockingQueue<Integer> slow = show("a.txt");
        BlockingQueue<Integer> fast = show("b.txt");
        fast.add(2);
        fast.add(1);
        fast.add(END);

        waitFor("the second file must not wait for the first one", () -> shown("b.txt").equals(List.of("2", "1")));
        assertThat(shown("a.txt")).isEmpty();

        slow.add(7);
        slow.add(END);
        waitFor("the first file must be shown", () -> shown("a.txt").equals(List.of("7")));
    }

    @Test
    public void openedHistoryIsSelectedAgain() throws Exception {
        show("a.txt").add(END);
        waitFor("the tab of the first file must be opened", () -> content("a.txt") != null);
        show("b.txt").add(END);
        waitFor("the tab of the second file must be selected", () -> isSelected("b.txt"));

        myProvider.myRevisions.get("a.txt").add(END);
        showHistory("a.txt");

        waitFor("the tab of the first file must be selected", () -> isSelected("a.txt"));
        assertThat(contentManager().getContents()).filteredOn(content -> content.getDisplayName().endsWith("a.txt")).hasSize(1);
    }

    @Test
    public void listTakesTheFocusBeforeItIsLoaded() throws Exception {
        BlockingQueue<Integer> revisions = show("a.txt");
        waitFor("the tab must be opened", () -> isSelected("a.txt"));

        HeadlessUIThread.run(() -> {
            assertThat(table("a.txt")).isNotNull();
            assertThat(content("a.txt").getUIPreferredFocusableComponent()).isSameAs(table("a.txt"));
        });
        revisions.add(END);
    }

    private BlockingQueue<Integer> show(String name) {
        BlockingQueue<Integer> revisions = new LinkedBlockingQueue<>();
        myProvider.myRevisions.put(name, revisions);
        showHistory(name);
        return revisions;
    }

    private void showHistory(String name) {
        FilePath path = VcsUtil.getFilePath(myDirectory.resolve(name).toString(), false);
        HeadlessUIThread.run(() -> FileHistoryRefresher.findOrCreate(myProvider, path, myVcs).run(false, true));
    }

    private ContentManager contentManager() {
        return ToolWindowManager.getInstance(myProject).getToolWindow(ToolWindowId.VCS).getContentManager();
    }

    private @Nullable Content content(String name) {
        for (Content content : contentManager().getContents()) {
            if (content.getDisplayName().endsWith(name)) {
                return content;
            }
        }
        return null;
    }

    private boolean isSelected(String name) {
        Content content = content(name);
        return content != null && contentManager().getSelectedContent() == content;
    }

    private List<String> shown(String name) {
        List<String> result = new ArrayList<>();
        HeadlessUIThread.run(() -> {
            Table<VcsFileRevision> table = table(name);
            if (table != null) {
                table.getDataModel().forEach(revision -> result.add(revision.getRevisionNumber().asString()));
            }
        });
        return result;
    }

    private List<String> selected(String name) {
        List<String> result = new ArrayList<>();
        HeadlessUIThread.run(() -> {
            Component component = content(name).getUIComponent();
            for (VcsFileRevision revision : DataManager.getInstance().getDataContext(component).getData(VcsDataKeys.VCS_FILE_REVISIONS)) {
                result.add(revision.getRevisionNumber().asString());
            }
        });
        return result;
    }

    private @Nullable Table<VcsFileRevision> table(String name) {
        Content content = content(name);
        return content == null ? null : findTable(content.getUIComponent());
    }

    @SuppressWarnings("unchecked")
    private static @Nullable Table<VcsFileRevision> findTable(Component component) {
        if (component instanceof Table<?> table) {
            return (Table<VcsFileRevision>) table;
        }
        List<Table<VcsFileRevision>> found = new ArrayList<>();
        if (component instanceof Layout<?> layout) {
            layout.forEachChild(child -> {
                Table<VcsFileRevision> table = findTable(child);
                if (table != null) {
                    found.add(table);
                }
            });
        }
        return found.isEmpty() ? null : found.get(0);
    }

    private record TestRevision(int number) implements VcsFileRevision {
        @Override
        public VcsRevisionNumber getRevisionNumber() {
            return new VcsRevisionNumber.Int(number);
        }

        @Override
        public Date getRevisionDate() {
            return new Date(number);
        }

        @Override
        public String getAuthor() {
            return "author";
        }

        @Override
        public String getCommitMessage() {
            return "message " + number;
        }

        @Override
        public @Nullable String getBranchName() {
            return null;
        }

        @Override
        public @Nullable RepositoryLocation getChangedRepositoryPath() {
            return null;
        }

        @Override
        public byte[] loadContent() {
            return getContent();
        }

        @Override
        public byte[] getContent() {
            return new byte[0];
        }
    }

    /**
     * Answers with the revisions which a test puts into the queue of a file, until {@link #END}.
     */
    private static class TestHistoryProvider implements VcsHistoryProvider {
        private final Map<String, BlockingQueue<Integer>> myRevisions = new ConcurrentHashMap<>();

        @Override
        public void reportAppendableHistory(FilePath path, VcsAppendableHistorySessionPartner partner) {
            partner.reportCreatedEmptySession(new TestSession(List.of()));
            BlockingQueue<Integer> revisions = myRevisions.get(path.getName());
            try {
                for (int number = revisions.take(); number != END; number = revisions.take()) {
                    partner.acceptRevision(new TestRevision(number));
                }
            }
            catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }

        @Override
        public VcsDependentHistoryComponents getUICustomization(VcsHistorySession session) {
            return VcsDependentHistoryComponents.empty();
        }

        @Override
        public AnAction[] getAdditionalActions(Runnable refresher) {
            return AnAction.EMPTY_ARRAY;
        }

        @Override
        public boolean isDateOmittable() {
            return false;
        }

        @Override
        public @Nullable String getHelpId() {
            return null;
        }

        @Override
        public @Nullable VcsHistorySession createSessionFor(FilePath filePath) {
            return null;
        }

        @Override
        public boolean supportsHistoryForDirectories() {
            return false;
        }

        @Override
        public @Nullable DiffFromHistoryHandler getHistoryDiffHandler() {
            return null;
        }

        @Override
        public boolean canShowHistoryFor(VirtualFile file) {
            return true;
        }
    }

    private static class TestSession extends VcsAbstractHistorySession {
        private TestSession(List<VcsFileRevision> revisions) {
            super(revisions);
        }

        @Override
        protected @Nullable VcsRevisionNumber calcCurrentRevisionNumber() {
            return null;
        }

        @Override
        public @Nullable HistoryAsTreeProvider getHistoryAsTreeProvider() {
            return null;
        }

        @Override
        public VcsHistorySession copy() {
            return new TestSession(getRevisionList());
        }
    }
}
