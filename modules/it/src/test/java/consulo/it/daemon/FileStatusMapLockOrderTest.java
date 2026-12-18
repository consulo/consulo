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
package consulo.it.daemon;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.document.Document;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.editor.FileStatusMap;
import consulo.language.editor.highlight.TextEditorHighlightingPass;
import consulo.language.editor.impl.highlight.TextEditorHighlightingPassManager;
import consulo.language.editor.internal.DaemonCodeAnalyzerInternal;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.SandProblemHighlightFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The file status map is asked by the traffic light under its own monitor, and the write thread marks files dirty under
 * the same monitor while it holds the write lock. Asking a {@code ProblemHighlightFilter} inside that monitor waits for
 * the read lock - a filter may take one - and the two threads deadlock. The filter is asked when passes are created.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessProjectExtension.class)
public class FileStatusMapLockOrderTest {
    private static final int TIMEOUT_SECONDS = 30;

    private static final long NO_WAIT_MILLIS = 5000;

    @Test
    public void statusIsReadWithoutTheReadLock(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", "class Item { \"body\" }\n");
        Document document = fixture.getDocument();
        FileStatusMap statusMap = DaemonCodeAnalyzerInternal.getInstanceEx(fixture.getProject()).getFileStatusMap();

        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> write = holdWriteAction(release);
        try {
            // the traffic light asks this without a read lock
            CompletableFuture<Boolean> allDirtyScopesAreNull = CompletableFuture.supplyAsync(() -> statusMap.allDirtyScopesAreNull(document));

            assertThat(isDoneWithin(allDirtyScopesAreNull, NO_WAIT_MILLIS))
                .as("allDirtyScopesAreNull must not wait for the read lock while a write action runs")
                .isTrue();
        }
        finally {
            release.countDown();
            write.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    @Test
    public void filteredFileGetsNoPasses(CodeInsightTestFixture fixture) throws Exception {
        PsiFile highlighted = fixture.addFileToProject("some.sand", "class Item { \"body\" }\n");
        PsiFile filtered = fixture.addFileToProject(SandProblemHighlightFilter.SKIP_MARKER + ".sand", "class Item { \"body\" }\n");

        assertThat(instantiatePasses(fixture.getProject(), highlighted)).as("a highlighted file gets passes").isNotEmpty();
        assertThat(instantiatePasses(fixture.getProject(), filtered)).as("the filter refuses every pass").isEmpty();
    }

    private static List<TextEditorHighlightingPass> instantiatePasses(Project project, PsiFile file) throws Exception {
        Document document = ReadAction.compute(() -> file.getViewProvider().getDocument());
        Editor editor = project.getUIAccess().giveAsync(() -> EditorFactory.getInstance().createEditor(document, project)).join();
        try {
            return Application.get().executeOnPooledThread(() -> ReadAction.compute(
                () -> TextEditorHighlightingPassManager.getInstance(project).instantiatePasses(file, editor, new int[0])
            )).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        finally {
            project.getUIAccess().giveAsync(() -> {
                EditorFactory.getInstance().releaseEditor(editor);
                return null;
            }).join();
        }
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
