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

import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.codeEditor.Editor;
import consulo.fileEditor.FileEditorManager;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.internal.HeadlessUIAccess;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNavigationSupport;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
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
 * Navigation to a PSI element finds the place under a read lock in background, so it may be asked for from the UI thread
 * while a write action is running.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
@ExtendWith(HeadlessProjectExtension.class)
public class PsiNavigationTest {
    private static final long TIMEOUT_SECONDS = 30;

    @Test
    public void navigationToAFileOpensItsEditor(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        PsiFile psiFile = fixture.addFileToProject("src/psiFile.txt", "file text");
        VirtualFile file = psiFile.getVirtualFile();

        NavigationResult result = onUIThread(() -> NavigationRunner.navigate(project, psiFile, false))
            .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(result.isNavigated()).isTrue();
        Editor editor = result.getAsync(Editor.KEY).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(editor).isNotNull();
        assertThat(editor.getDocument().getText()).isEqualTo("file text");
        closeFile(FileEditorManager.getInstance(project), file);
    }

    @Test
    public void navigationToAnElementWaitsForTheWriteActionInBackground(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        PsiFile psiFile = fixture.addFileToProject("src/psiElement.txt", "element text");
        VirtualFile file = psiFile.getVirtualFile();
        PsiElement element = ReadAction.compute(() -> psiFile.findElementAt(3));
        assertThat(element != null).as("an element at the offset").isTrue();

        CountDownLatch releaseWrite = new CountDownLatch(1);
        CompletableFuture<Void> write = holdWriteAction(releaseWrite);
        CompletableFuture<NavigationResult> navigated;
        try {
            navigated = onUIThread(() -> NavigationRunner.run(project, PsiNavigationSupport.getInstance().navigateAsync(element), false));

            assertThat(isDoneWithin(navigated, 500)).as("the place is found under a read lock").isFalse();
            assertThat(HeadlessUIAccess.INSTANCE.giveAsync(() -> true)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(navigated).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(navigated.join().isNavigated()).isTrue();
        assertThat(navigated.join().holds(Editor.KEY)).isTrue();
        closeFile(FileEditorManager.getInstance(project), file);
    }

    @Test
    public void descriptorOfAnElementPointsAtItsFile(CodeInsightTestFixture fixture) throws Exception {
        PsiFile psiFile = fixture.addFileToProject("src/psiDescriptor.txt", "descriptor text");
        PsiNavigationSupport support = PsiNavigationSupport.getInstance();

        assertThat(ReadAction.compute(() -> support.canNavigate(psiFile))).isTrue();
        assertThat(ReadAction.compute(() -> support.canNavigate(null))).isFalse();
        assertThat(ReadAction.compute(() -> support.getDescriptor(psiFile))).isNotNull();
    }

    private static <T> CompletableFuture<T> onUIThread(Supplier<CompletableFuture<T>> work) {
        return HeadlessUIAccess.INSTANCE.giveAsync(work::get).thenCompose(future -> future);
    }

    private static void closeFile(FileEditorManager manager, VirtualFile file) throws Exception {
        HeadlessUIAccess.INSTANCE.giveAsync(() -> {
            manager.closeFile(file);
            return true;
        }).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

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
