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
package consulo.it.fileEditor;

import consulo.fileEditor.internal.FileEditorProviderManagerEx;
import consulo.application.WriteAction;
import consulo.fileEditor.internal.AcceptedFileEditorProvider;
import consulo.fileEditor.internal.FileEditorProviderManagerEx;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorRequest;
import consulo.fileEditor.text.TextEditorProvider;
import consulo.fileEditor.text.TextEditorRequest;
import consulo.it.HeadlessProjectExtension;
import consulo.it.internal.HeadlessEditorVirtualFile;
import consulo.it.internal.HeadlessFileEditorProvider;
import consulo.it.internal.HeadlessUIAccess;
import consulo.it.CodeInsightTestFixture;
import consulo.project.Project;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which editors open a file is decided without a read lock. A file with its own editor gets the answer while a write
 * action is running; a text file waits for the write to end, because its document is loaded under a read lock.
 *
 * @author VISTALL
 * @since 2026-12-13
 */
@ExtendWith(HeadlessProjectExtension.class)
public class FileEditorProvidersWithoutReadLockTest {
    private static final long TIMEOUT_SECONDS = 30;

    @Test
    public void fileWithItsOwnEditorIsAcceptedWhileAWriteActionIsRunning(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        HeadlessEditorVirtualFile file = new HeadlessEditorVirtualFile("own.editor");

        CountDownLatch releaseWrite = new CountDownLatch(1);
        CompletableFuture<Void> write = holdWriteAction(releaseWrite);
        try {
            CompletableFuture<List<AcceptedFileEditorProvider<?>>> providers = askProviders(project, file);

            assertThat(providers).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(write).as("the write action is still running").isNotDone();
            assertThat(providers.join()).extracting(AcceptedFileEditorProvider::provider)
                .hasOnlyElementsOfType(HeadlessFileEditorProvider.class)
                .hasSize(1);

            // the editor itself is created without a lock too
            FileEditor editor = HeadlessUIAccess.INSTANCE.giveAsync(() -> providers.join().get(0).create())
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(editor.getFile()).isEqualTo(file);
            assertThat(write).isNotDone();
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    @Test
    public void textFileWaitsForTheWriteActionAndComesWithItsDocument(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        VirtualFile file = fixture.addFileToProject("src/notes.txt", "some text").getVirtualFile();

        CountDownLatch releaseWrite = new CountDownLatch(1);
        CompletableFuture<Void> write = holdWriteAction(releaseWrite);
        CompletableFuture<List<AcceptedFileEditorProvider<?>>> providers;
        try {
            providers = askProviders(project, file);

            assertThat(providers).as("the document is loaded under a read lock")
                .isNotCompleted()
                .satisfies(it -> assertThat(waitsFor(it)).isFalse());
            // nobody waits on the UI thread meanwhile
            assertThat(HeadlessUIAccess.INSTANCE.giveAsync(() -> true)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(providers).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        AcceptedFileEditorProvider<?> text = providers.join().stream()
            .filter(it -> it.provider() instanceof TextEditorProvider)
            .findFirst()
            .orElseThrow();
        assertThat(text.result()).isInstanceOfSatisfying(
            TextEditorRequest.class,
            request -> assertThat(request.document().getText()).isEqualTo("some text")
        );
    }

    @Test
    public void aFileNobodyOpensGivesNoProviders(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        VirtualFile directory = fixture.addFileToProject("src/notes.txt", "some text").getVirtualFile().getParent();

        List<AcceptedFileEditorProvider<?>> providers = FileEditorProviderManagerEx.getInstanceEx()
            .getProvidersAsync()
            .runBlocking(CoroutineScope.of(project.coroutineContext()), new FileEditorRequest<>(project, directory))
            .getResult();

        assertThat(providers).isEmpty();
    }

    private static CompletableFuture<List<AcceptedFileEditorProvider<?>>> askProviders(Project project, VirtualFile file) {
        return FileEditorProviderManagerEx.getInstanceEx()
            .getProvidersAsync()
            .runAsync(CoroutineScope.of(project.coroutineContext()), new FileEditorRequest<>(project, file))
            .toFuture();
    }

    /**
     * Starts a write action on another thread and returns when it is running; it ends when the latch is released.
     */
    private static CompletableFuture<Void> holdWriteAction(CountDownLatch release) {
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Void> write = CompletableFuture.runAsync(() -> WriteAction.run(() -> {
            started.countDown();
            await(release);
        }));
        await(started);
        return write;
    }

    private static boolean waitsFor(CompletableFuture<?> future) {
        try {
            future.get(500, TimeUnit.MILLISECONDS);
            return true;
        }
        catch (TimeoutException e) {
            return false;
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
