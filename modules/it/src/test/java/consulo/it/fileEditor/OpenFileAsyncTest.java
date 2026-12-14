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

import consulo.application.WriteAction;
import consulo.codeEditor.Editor;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.FileEditorOpenResult;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.internal.HeadlessEditorVirtualFile;
import consulo.it.internal.HeadlessFileEditorProvider;
import consulo.it.internal.HeadlessUIAccess;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.navigation.NonNavigatable;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Opening a file and navigating to it never wait on the thread which asks. A file with an editor of its own opens while a
 * write action is running; a text file opens once the write action has ended, and the UI thread is free meanwhile.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
@ExtendWith(HeadlessProjectExtension.class)
public class OpenFileAsyncTest {
    private static final long TIMEOUT_SECONDS = 30;

    @Test
    public void fileWithItsOwnEditorOpensWhileAWriteActionIsRunning(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        FileEditorManager manager = FileEditorManager.getInstance(project);
        HeadlessEditorVirtualFile file = new HeadlessEditorVirtualFile("own.editor");

        CountDownLatch releaseWrite = new CountDownLatch(1);
        CompletableFuture<Void> write = holdWriteAction(releaseWrite);
        try {
            CompletableFuture<FileEditorOpenResult> opened = onUIThread(() -> manager.openFileAsync(file, false));

            assertThat(opened).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(write).as("the write action is still running").isNotDone();
            assertThat(opened.join().getEditors()).hasSize(1).hasOnlyElementsOfType(HeadlessFileEditorProvider.Editor.class);
            assertThat(onUIThread(() -> CompletableFuture.completedFuture(manager.isFileOpen(file))))
                .succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .isEqualTo(Boolean.TRUE);
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        closeFile(manager, file);
    }

    @Test
    public void textFileOpensAfterTheWriteActionAndTheUIThreadIsFreeMeanwhile(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        FileEditorManager manager = FileEditorManager.getInstance(project);
        VirtualFile file = fixture.addFileToProject("src/notes.txt", "some text").getVirtualFile();

        CountDownLatch releaseWrite = new CountDownLatch(1);
        CompletableFuture<Void> write = holdWriteAction(releaseWrite);
        CompletableFuture<FileEditorOpenResult> opened;
        try {
            opened = onUIThread(() -> manager.openFileAsync(file, false));

            assertThat(isDoneWithin(opened, 500)).as("the document of a text file is loaded under a read lock").isFalse();
            // the open waits in background: the UI thread goes on working
            assertThat(HeadlessUIAccess.INSTANCE.giveAsync(() -> true)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(opened).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        Editor editor = opened.join().getTextEditor();
        assertThat(editor).isNotNull();
        assertThat(editor.getDocument().getText()).isEqualTo("some text");
        closeFile(manager, file);
    }

    @Test
    public void openingAnOpenFileGivesItsEditorsAgain(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        FileEditorManager manager = FileEditorManager.getInstance(project);
        HeadlessEditorVirtualFile file = new HeadlessEditorVirtualFile("again.editor");

        FileEditorOpenResult first = onUIThread(() -> manager.openFileAsync(file, false)).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        FileEditorOpenResult second = onUIThread(() -> manager.openFileAsync(file, false, true)).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(second.getEditors()).containsExactlyElementsOf(first.getEditors());
        closeFile(manager, file);
    }

    @Test
    public void navigationToAPlaceInAFileKeepsTheEditorWithTheCaretThere(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        VirtualFile file = fixture.addFileToProject("src/place.txt", "0123456789").getVirtualFile();
        Navigatable descriptor = OpenFileDescriptorFactory.getInstance(project).newBuilder(file).offset(7).build();

        NavigationResult result = onUIThread(() -> NavigationRunner.navigate(project, descriptor, false))
            .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(result.isNavigated()).isTrue();
        assertThat(result.holds(Editor.KEY)).isTrue();
        assertThat(result.holds(FileEditorOpenResult.KEY)).isTrue();

        Editor editor = result.getAsync(Editor.KEY).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(editor).isNotNull();
        assertThat(onUIThread(() -> CompletableFuture.completedFuture(editor.getCaretModel().getOffset())))
            .succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .isEqualTo(7);
        closeFile(FileEditorManager.getInstance(project), file);
    }

    @Test
    public void navigationWaitsForTheWriteActionInBackground(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        VirtualFile file = fixture.addFileToProject("src/later.txt", "later").getVirtualFile();
        Navigatable descriptor = OpenFileDescriptorFactory.getInstance(project).newBuilder(file).offset(2).build();

        CountDownLatch releaseWrite = new CountDownLatch(1);
        CompletableFuture<Void> write = holdWriteAction(releaseWrite);
        CompletableFuture<NavigationResult> navigated;
        try {
            navigated = onUIThread(() -> NavigationRunner.navigate(descriptor, NavigationRequest.of(project, false)));

            assertThat(isDoneWithin(navigated, 500)).isFalse();
            assertThat(HeadlessUIAccess.INSTANCE.giveAsync(() -> true)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(navigated).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(navigated.join().isNavigated()).isTrue();
        closeFile(FileEditorManager.getInstance(project), file);
    }

    @Test
    public void nothingToNavigateToIsNotANavigation(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();

        NavigationResult result = onUIThread(() -> NavigationRunner.navigate(project, NonNavigatable.INSTANCE, false))
            .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(result.isNavigated()).isFalse();
        assertThat(result.holds(Editor.KEY)).isFalse();
        assertThat(result.getAsync(Editor.KEY)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS).isNull();
    }

    @Test
    public void navigateOptionsAreOneAnswerForBothQuestions(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        VirtualFile file = fixture.addFileToProject("src/options.txt", "text").getVirtualFile();
        Navigatable descriptor = OpenFileDescriptorFactory.getInstance(project).newBuilder(file).build();

        assertThat(descriptor.calcNavigateOptions()).isEqualTo(NavigateOptions.SOURCE);
        assertThat(NonNavigatable.INSTANCE.calcNavigateOptions()).isEqualTo(NavigateOptions.NONE);

        assertThat(NavigateOptions.of(true)).isSameAs(NavigateOptions.SOURCE);
        assertThat(NavigateOptions.of(false)).isSameAs(NavigateOptions.NONE);
        assertThat(NavigateOptions.of(true, false)).isSameAs(NavigateOptions.NAVIGATE);
        assertThat(NavigateOptions.of(false, true)).isSameAs(NavigateOptions.SOURCE_ONLY);
    }

    /**
     * Starts the work on the UI thread, as an action would, and gives its future.
     */
    private static <T> CompletableFuture<T> onUIThread(Supplier<CompletableFuture<T>> work) {
        return HeadlessUIAccess.INSTANCE.giveAsync(work::get).thenCompose(future -> future);
    }

    private static void closeFile(FileEditorManager manager, VirtualFile file) throws Exception {
        HeadlessUIAccess.INSTANCE.giveAsync(() -> {
            manager.closeFile(file);
            return true;
        }).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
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

    private static boolean isDoneWithin(CompletableFuture<?> future, long millis) {
        try {
            future.get(millis, TimeUnit.MILLISECONDS);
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
