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
package consulo.it.application;

import consulo.application.Application;
import consulo.application.NonBlockingReadAction;
import consulo.application.ReadAction;
import consulo.application.progress.ProgressIndicator;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.component.ProcessCanceledException;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.project.DumbModeTask;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.util.concurrent.CancellablePromise;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A non-blocking read action which waits for its constraints is cancelled when a project of them is closed: the constraints
 * are not asked for the closed project anymore. An error logged while doing it fails the test.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessProjectExtension.class)
public class NonBlockingReadActionDisposeTest {
    private static final long TIMEOUT_SECONDS = HeadlessProjects.TIMEOUT_SECONDS;

    /**
     * The first constraint is waited for in a dumb project, meanwhile the project of the second one is closed.
     */
    @Test
    public void submittedActionIsCancelledWhenProjectIsClosedWhileWaiting(HeadlessProjects projects) throws Exception {
        Project dumbProject = projects.open();
        Project closedProject = projects.open();
        AtomicInteger runs = new AtomicInteger();

        CountDownLatch smart = startDumbMode(dumbProject);
        CancellablePromise<Integer> promise;
        try {
            promise = action(runs, dumbProject, closedProject).submit(AppExecutorUtil.getAppExecutorService());
            projects.close(closedProject);
        }
        finally {
            smart.countDown();
        }

        HeadlessProjects.awaitIdle(dumbProject);
        awaitSmartQueue(dumbProject);

        assertThat(promise.isCancelled()).isTrue();
        assertThat(runs.get()).isZero();
    }

    @Test
    public void synchronousActionIsCancelledWhenProjectIsClosedWhileWaiting(HeadlessProjects projects) throws Exception {
        Project dumbProject = projects.open();
        Project closedProject = projects.open();
        AtomicInteger runs = new AtomicInteger();

        CountDownLatch smart = startDumbMode(dumbProject);
        CompletableFuture<Integer> result;
        try {
            result = CompletableFuture.supplyAsync(
                () -> action(runs, dumbProject, closedProject).executeSynchronously(),
                AppExecutorUtil.getAppExecutorService()
            );
            projects.close(closedProject);
        }
        finally {
            smart.countDown();
        }

        assertThatThrownBy(() -> result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).hasCauseInstanceOf(ProcessCanceledException.class);

        HeadlessProjects.awaitIdle(dumbProject);
        awaitSmartQueue(dumbProject);
        assertThat(runs.get()).isZero();
    }

    /**
     * The waiting itself is interrupted, so there is no one who needs the action, also when its constraints are satisfied later.
     */
    @Test
    public void interruptedSynchronousActionDoesNotAskClosedProject(HeadlessProjects projects) throws Exception {
        Project dumbProject = projects.open();
        Project closedProject = projects.open();
        AtomicInteger runs = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();

        CountDownLatch smart = startDumbMode(dumbProject);
        try {
            Thread thread = new Thread(() -> {
                try {
                    action(runs, dumbProject, closedProject).executeSynchronously();
                }
                catch (Throwable e) {
                    failure.set(e);
                }
            }, "interrupted read action");
            thread.start();
            // long enough to come to the waiting; an interrupt before it ends the action as well
            thread.join(500);
            assertThat(thread.isAlive()).isTrue();
            thread.interrupt();
            thread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
            assertThat(failure.get()).isInstanceOf(ProcessCanceledException.class);

            projects.close(closedProject);
        }
        finally {
            smart.countDown();
        }

        HeadlessProjects.awaitIdle(dumbProject);
        awaitSmartQueue(dumbProject);
        assertThat(runs.get()).isZero();
    }

    /**
     * An action which is submitted too late is just cancelled, also when the caller holds the read lock.
     */
    @Test
    public void actionForClosedProjectIsCancelled(Application application, HeadlessProjects projects) throws Exception {
        Project closedProject = projects.open();
        projects.close(closedProject);
        AtomicInteger runs = new AtomicInteger();

        CancellablePromise<Integer> promise = application.runReadAction(
            () -> ReadAction.nonBlocking(runs::incrementAndGet)
                .withDocumentsCommitted(closedProject)
                .submit(AppExecutorUtil.getAppExecutorService())
        );

        assertThat(promise.isCancelled()).isTrue();
        assertThat(runs.get()).isZero();
    }

    /**
     * The usual way: the action waits for the end of the dumb mode, and is run after it.
     */
    @Test
    public void actionIsRunWhenConstraintsAreSatisfied(HeadlessProjects projects) throws Exception {
        Project project = projects.open();
        AtomicInteger runs = new AtomicInteger();

        CountDownLatch smart = startDumbMode(project);
        CancellablePromise<Integer> promise;
        CompletableFuture<Integer> synchronous;
        try {
            promise = action(runs, project, project).submit(AppExecutorUtil.getAppExecutorService());
            synchronous = CompletableFuture.supplyAsync(
                () -> action(runs, project, project).executeSynchronously(),
                AppExecutorUtil.getAppExecutorService()
            );
            assertThat(runs.get()).isZero();
        }
        finally {
            smart.countDown();
        }

        promise.blockingGet((int) TIMEOUT_SECONDS, TimeUnit.SECONDS);
        synchronous.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(runs.get()).isEqualTo(2);
    }

    private static NonBlockingReadAction<Integer> action(AtomicInteger runs, Project smartProject, Project committedProject) {
        return ReadAction.nonBlocking(runs::incrementAndGet).inSmartMode(smartProject).withDocumentsCommitted(committedProject);
    }

    /**
     * @return a latch which ends the dumb mode
     */
    private static CountDownLatch startDumbMode(Project project) throws Exception {
        HeadlessProjects.awaitIdle(project);

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch smart = new CountDownLatch(1);
        DumbService.getInstance(project).queueTask(new DumbModeTask() {
            @Override
            public void performInDumbMode(ProgressIndicator indicator, Exception trace) {
                started.countDown();
                try {
                    smart.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        assertThat(started.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        return smart;
    }

    /**
     * What waited for the smart mode is run in the order it was added: when this one is run, the ones before were run as well.
     */
    private static void awaitSmartQueue(Project project) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        DumbService.getInstance(project).runWhenSmart(done::countDown);
        assertThat(done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
    }
}
