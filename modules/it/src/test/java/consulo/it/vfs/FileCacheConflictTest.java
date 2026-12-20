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
import consulo.document.FileDocumentManager.ConflictResolution;
import consulo.it.HeadlessAnswers;
import consulo.it.HeadlessApplicationExtension;
import consulo.it.HeadlessUIThread;
import consulo.ui.MessageButtonRole;
import consulo.undoRedo.CommandProcessor;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A file changed on disk while its document has unsaved changes: the user is asked which text to keep, unless a client
 * overrode how such a conflict is resolved.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class FileCacheConflictTest {
    private static final String CONFLICT_DIALOG_ID = "file.cache.conflict";
    private static final long TIMEOUT_SECONDS = 30;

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
    public void loadingTheFileSystemChangesReloadsTheDocument(Application application, @TempDir Path tempDir) throws Exception {
        HeadlessAnswers answers = HeadlessAnswers.of(myScope).messageBox(CONFLICT_DIALOG_ID, MessageButtonRole.YES);
        Path path = tempDir.resolve("conflict.txt");
        Fixture fixture = open(path, "line1\nline2\n");

        edit(application, fixture.document(), "memory\n");
        changeOnDisk(application, fixture, path, "disk\n");

        answers.awaitAllAnswered();
        // the answer reloads the document on the ui thread, after the question returned
        waitFor(
            () -> "disk\n".equals(fixture.document().getText()) && !FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document()),
            () -> "document: " + fixture.document().getText()
        );

        assertThat(answers.shown()).containsExactly(CONFLICT_DIALOG_ID);
        assertThat(FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document())).isFalse();
    }

    @Test
    public void keepingTheMemoryChangesKeepsTheDocument(Application application, @TempDir Path tempDir) throws Exception {
        HeadlessAnswers answers = HeadlessAnswers.of(myScope).messageBox(CONFLICT_DIALOG_ID, MessageButtonRole.NO);
        Path path = tempDir.resolve("conflict.txt");
        Fixture fixture = open(path, "line1\nline2\n");

        edit(application, fixture.document(), "memory\n");
        changeOnDisk(application, fixture, path, "disk\n");

        answers.awaitAllAnswered();
        HeadlessUIThread.flush();

        assertThat(fixture.document().getText()).isEqualTo("memory\n");
        assertThat(FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document())).isTrue();
        assertThat(Files.readString(path)).isEqualTo("disk\n");
    }

    @Test
    public void keepMemoryChangesOverrideAsksNothing(Application application, @TempDir Path tempDir) throws Exception {
        HeadlessAnswers answers = HeadlessAnswers.of(myScope);
        FileDocumentManager.getInstance().overrideConflictResolution(ConflictResolution.KEEP_MEMORY_CHANGES, myScope);
        Path path = tempDir.resolve("conflict.txt");
        Fixture fixture = open(path, "line1\nline2\n");

        edit(application, fixture.document(), "memory\n");
        changeOnDisk(application, fixture, path, "disk\n");
        HeadlessUIThread.flush();
        HeadlessUIThread.flush();

        assertThat(answers.shown()).isEmpty();
        answers.assertAllAnswered();
        assertThat(fixture.document().getText()).isEqualTo("memory\n");
        assertThat(FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document())).isTrue();
    }

    @Test
    public void mergeOverrideMergesAndSavesBothChanges(Application application, @TempDir Path tempDir) throws Exception {
        HeadlessAnswers answers = HeadlessAnswers.of(myScope);
        FileDocumentManager.getInstance().overrideConflictResolution(ConflictResolution.MERGE, myScope);
        Path path = tempDir.resolve("conflict.txt");
        Fixture fixture = open(path, "first\nsecond\nthird\n");

        edit(application, fixture.document(), "first memory\nsecond\nthird\n");
        changeOnDisk(application, fixture, path, "first\nsecond\nthird disk\n");

        String merged = "first memory\nsecond\nthird disk\n";
        waitFor(
            () -> merged.equals(readQuietly(path)),
            () -> "disk: " + readQuietly(path) + ", document: " + fixture.document().getText()
                + ", unsaved: " + FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document())
        );
        HeadlessUIThread.flush();

        assertThat(answers.shown()).isEmpty();
        answers.assertAllAnswered();
        assertThat(fixture.document().getText()).isEqualTo(merged);
        assertThat(FileDocumentManager.getInstance().isDocumentUnsaved(fixture.document())).isFalse();
    }

    @Test
    public void keepMemoryChangesWinsOverALaterMerge(Application application, @TempDir Path tempDir) throws Exception {
        HeadlessAnswers answers = HeadlessAnswers.of(myScope);
        FileDocumentManager.getInstance().overrideConflictResolution(ConflictResolution.KEEP_MEMORY_CHANGES, myScope);
        FileDocumentManager.getInstance().overrideConflictResolution(ConflictResolution.MERGE, myScope);
        Path path = tempDir.resolve("conflict.txt");
        Fixture fixture = open(path, "first\nsecond\nthird\n");

        edit(application, fixture.document(), "first memory\nsecond\nthird\n");
        changeOnDisk(application, fixture, path, "first\nsecond\nthird disk\n");
        HeadlessUIThread.flush();
        HeadlessUIThread.flush();

        assertThat(answers.shown()).isEmpty();
        assertThat(fixture.document().getText()).isEqualTo("first memory\nsecond\nthird\n");
        assertThat(Files.readString(path)).isEqualTo("first\nsecond\nthird disk\n");
    }

    private static Fixture open(Path path, String text) throws Exception {
        Files.writeString(path, text);
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
        assertThat(file).isNotNull();
        Document document = ReadAction.compute(() -> FileDocumentManager.getInstance().getDocument(file));
        assertThat(document).isNotNull();
        assertThat(document.getText()).isEqualTo(text);
        return new Fixture(file, document);
    }

    private static void edit(Application application, Document document, String text) {
        WriteAction.run(
            () -> application.getInstance(TransferredWriteActionService.class).runOnEdtWithTransferredWriteActionAndWait(
                () -> CommandProcessor.getInstance().runUndoTransparentAction(
                    () -> document.replaceString(0, document.getTextLength(), text)
                )
            )
        );
        assertThat(FileDocumentManager.getInstance().isDocumentUnsaved(document)).isTrue();
    }

    private static void changeOnDisk(Application application, Fixture fixture, Path path, String text) throws Exception {
        Files.writeString(path, text);
        WriteAction.run(
            () -> application.getInstance(TransferredWriteActionService.class)
                .runOnEdtWithTransferredWriteActionAndWait(() -> fixture.file().refresh(false, false))
        );
    }

    private static String readQuietly(Path path) {
        try {
            return Files.readString(path);
        }
        catch (Exception e) {
            return "";
        }
    }

    private static void waitFor(BooleanSupplier condition, Supplier<String> state) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as(() -> "the condition was not met in time - " + state.get()).isLessThan(deadline);
            Thread.sleep(50);
        }
    }

    private record Fixture(VirtualFile file, Document document) {
    }
}
