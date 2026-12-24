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
package consulo.it.project.ui;

import consulo.application.Application;
import consulo.application.WriteAction;
import consulo.application.progress.ProgressManager;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.it.internal.HeadlessToolWindowFactory;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static consulo.it.index.ScanningTestSupport.waitFor;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A tool window factory may query an index to answer whether its tool window is needed, and wait until the indexes are loaded.
 * It must not be asked on the UI thread.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessProjectExtension.class)
public class ToolWindowValidationTest {
    /**
     * Waits like an index query does while the indexes are loading: under a read action, until released or interrupted by a write action.
     */
    private static final class BlockingValidator implements Predicate<Project> {
        private final AtomicInteger myCalls = new AtomicInteger();
        private volatile boolean myReleased;

        @Override
        public boolean test(Project project) {
            myCalls.incrementAndGet();
            while (!myReleased) {
                ProgressManager.checkCanceled();
                try {
                    Thread.sleep(5);
                }
                catch (InterruptedException e) {
                    throw new AssertionError(e);
                }
            }
            return true;
        }
    }

    @AfterEach
    public void resetValidator() {
        HeadlessToolWindowFactory.setValidator(null);
    }

    @Test
    public void factoryIsAskedInBackgroundUnderReadAction(HeadlessProjects projects) throws Exception {
        Queue<String> violations = new ConcurrentLinkedQueue<>();
        AtomicInteger calls = new AtomicInteger();
        HeadlessToolWindowFactory.setValidator(project -> {
            calls.incrementAndGet();
            if (HeadlessUIThread.isUIThread()) {
                violations.add("on the UI thread");
            }
            if (!project.getApplication().isReadAccessAllowed()) {
                violations.add("without a read action");
            }
            return true;
        });

        Project project = projects.open();
        assertThat(isRegistered(project)).as("registered while the project opens").isTrue();

        int callsOnOpen = calls.get();
        ToolWindowManager.getInstance(project).revalidateToolWindows();
        waitFor("the factory must be asked again", () -> calls.get() > callsOnOpen);

        assertThat(violations).isEmpty();
    }

    @Test
    public void uiThreadIsFreeWhileFactoryWaitsOnProjectOpen(HeadlessProjects projects) throws Exception {
        BlockingValidator validator = new BlockingValidator();
        HeadlessToolWindowFactory.setValidator(validator);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            CompletableFuture<Project> opening = new CompletableFuture<>();
            executor.execute(() -> complete(opening, projects::open));
            try {
                waitFor("the factory must be asked while the project opens", () -> validator.myCalls.get() > 0);

                HeadlessUIThread.flush();
                assertThat(opening).as("the factory still waits").isNotDone();
            }
            finally {
                validator.myReleased = true;
            }

            Project project = opening.get(HeadlessProjects.TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(isRegistered(project)).isTrue();
        }
    }

    @Test
    public void uiThreadAndWriteActionAreFreeWhileFactoryWaitsOnRevalidate(HeadlessProjects projects) throws Exception {
        Project project = projects.open();
        assertThat(isRegistered(project)).isFalse();

        BlockingValidator validator = new BlockingValidator();
        HeadlessToolWindowFactory.setValidator(validator);
        try {
            ToolWindowManager.getInstance(project).revalidateToolWindows();
            waitFor("the factory must be asked", () -> validator.myCalls.get() > 0);

            HeadlessUIThread.flush();

            int callsBeforeWrite = validator.myCalls.get();
            WriteAction.run(() -> assertThat(Application.get().isWriteAccessAllowed()).isTrue());
            waitFor("the factory interrupted by the write action must be asked again", () -> validator.myCalls.get() > callsBeforeWrite);

            assertThat(isRegistered(project)).as("the factory still waits").isFalse();
        }
        finally {
            validator.myReleased = true;
        }
        waitFor("the tool window must be registered once the factory answers", () -> isRegistered(project));

        HeadlessToolWindowFactory.setValidator(null);
        ToolWindowManager.getInstance(project).revalidateToolWindows();
        waitFor("the tool window must be unregistered once the factory refuses it", () -> !isRegistered(project));
    }

    private static <T> void complete(CompletableFuture<T> future, Callable<T> callable) {
        try {
            future.complete(callable.call());
        }
        catch (Throwable t) {
            future.completeExceptionally(t);
        }
    }

    private static boolean isRegistered(Project project) {
        return HeadlessUIThread.compute(() -> ToolWindowManager.getInstance(project).getToolWindow(HeadlessToolWindowFactory.ID) != null);
    }
}
