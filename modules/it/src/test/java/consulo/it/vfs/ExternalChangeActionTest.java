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
package consulo.it.vfs;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.it.HeadlessApplicationExtension;
import consulo.language.psi.internal.ExternalChangeActionUtil;
import consulo.undoRedo.CommandProcessor;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Document listeners tell a change which came from the disk from an edit of the user by {@link ExternalChangeActionUtil}.
 *
 * @author VISTALL
 * @since 2026-12-25
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class ExternalChangeActionTest {
    private static final Marks NONE = new Marks(false, false);
    private static final Marks EXTERNAL = new Marks(true, false);
    private static final Marks EXTERNAL_DOCUMENT = new Marks(true, true);

    private Disposable myScope = Disposable.newDisposable();

    @BeforeEach
    public void setUp() {
        myScope = Disposable.newDisposable();
    }

    @AfterEach
    public void tearDown() {
        Disposer.dispose(myScope);
    }

    @Test
    public void reloadFromDiskIsAnExternalDocumentChange(Application application, @TempDir Path tempDir) throws Exception {
        Path path = tempDir.resolve("external.txt");
        Fixture fixture = open(path, "before\n");
        List<Marks> marks = recordDocumentChanges(fixture.document());

        Files.writeString(path, "changed on disk\n");
        runInWriteActionOnUIThread(application, () -> fixture.file().refresh(false, false));

        assertThat(fixture.document().getText()).isEqualTo("changed on disk\n");
        assertThat(marks).containsExactly(EXTERNAL_DOCUMENT);
        assertThat(Marks.current()).isEqualTo(NONE);
        assertThat(FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document())).isFalse();
    }

    @Test
    public void editIsNotAnExternalChange(Application application, @TempDir Path tempDir) throws Exception {
        Fixture fixture = open(tempDir.resolve("external.txt"), "before\n");
        List<Marks> marks = recordDocumentChanges(fixture.document());

        runInWriteActionOnUIThread(
            application,
            () -> CommandProcessor.getInstance().runUndoTransparentAction(() -> fixture.document().insertString(0, "typed "))
        );

        assertThat(marks).containsExactly(NONE);
        assertThat(FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document())).isTrue();
    }

    @Test
    public void changeOfTheWritableFlagIsAnExternalChange(Application application, @TempDir Path tempDir) throws Exception {
        assumeTrue(isReadOnlyFlagRespected(tempDir), "root writes to a read only file as to any other");

        Fixture fixture = open(tempDir.resolve("external.txt"), "before\n");
        List<Marks> marks = Collections.synchronizedList(new ArrayList<>());
        fixture.document().addPropertyChangeListener(event -> {
            if (Document.PROP_WRITABLE.equals(event.getPropertyName())) {
                marks.add(Marks.current());
            }
        });

        runInWriteActionOnUIThread(application, () -> fixture.file().setWritable(false));

        assertThat(fixture.document().isWritable()).isFalse();
        assertThat(marks).containsExactly(EXTERNAL);
        assertThat(Marks.current()).isEqualTo(NONE);
    }

    private static boolean isReadOnlyFlagRespected(Path directory) throws IOException {
        Path probe = Files.createFile(directory.resolve("probe.txt"));
        try {
            return probe.toFile().setWritable(false, false) && !Files.isWritable(probe);
        }
        finally {
            probe.toFile().setWritable(true, false);
            Files.delete(probe);
        }
    }

    @Test
    public void nestedActionsRestoreTheMarks() {
        List<Marks> marks = new ArrayList<>();

        ExternalChangeActionUtil.externalChangeAction(() -> {
            marks.add(Marks.current());
            ExternalChangeActionUtil.externalDocumentChangeAction(() -> marks.add(Marks.current())).run();
            marks.add(Marks.current());
        }).run();

        assertThat(marks).containsExactly(EXTERNAL, EXTERNAL_DOCUMENT, EXTERNAL);
        assertThat(Marks.current()).isEqualTo(NONE);
    }

    @Test
    public void failedActionRestoresTheMarks() {
        Runnable action = ExternalChangeActionUtil.externalDocumentChangeAction(() -> {
            throw new IllegalStateException("expected");
        });

        assertThatThrownBy(action::run).isInstanceOf(IllegalStateException.class).hasMessage("expected");
        assertThat(Marks.current()).isEqualTo(NONE);
    }

    private List<Marks> recordDocumentChanges(Document document) {
        List<Marks> marks = Collections.synchronizedList(new ArrayList<>());
        document.addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                marks.add(Marks.current());
            }
        }, myScope);
        return marks;
    }

    private static Fixture open(Path path, String text) throws Exception {
        Files.writeString(path, text);
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
        assertThat(file).isNotNull();
        Document document = ReadAction.compute(() -> FileDocumentManager.getInstance().getDocument(file));
        assertThat(document).isNotNull();
        return new Fixture(file, document);
    }

    private static void runInWriteActionOnUIThread(Application application, ThrowingRunnable action) {
        WriteAction.run(
            () -> application.getInstance(TransferredWriteActionService.class).runOnEdtWithTransferredWriteActionAndWait(() -> {
                try {
                    action.run();
                }
                catch (Exception e) {
                    throw new AssertionError(e);
                }
            })
        );
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private record Marks(boolean externalChange, boolean externalDocumentChange) {
        private static Marks current() {
            return new Marks(
                ExternalChangeActionUtil.isExternalChangeInProgress(),
                ExternalChangeActionUtil.isExternalDocumentChangeInProgress()
            );
        }
    }

    private record Fixture(VirtualFile file, Document document) {
    }
}
