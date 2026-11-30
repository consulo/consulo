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
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.ApplicationEx;
import consulo.application.internal.TransferredWriteActionService;
import consulo.application.progress.ProgressManager;
import consulo.it.HeadlessApplicationExtension;
import consulo.it.internal.HeadlessUIAccess;
import consulo.localize.LocalizeValue;
import consulo.ui.UIAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A read action on the UI thread takes the read lock like on any other thread: it never runs in the middle of a write action
 * of a background thread. What code on the UI thread always could do inside its read action - start a write action, wait for
 * a modal task which writes - keeps working.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class UIThreadReadActionTest {
    private static final long TIMEOUT_SECONDS = 20;

    @Test
    public void readActionWaitsForBackgroundWriteAction() throws Exception {
        CountDownLatch writeStarted = new CountDownLatch(1);
        CountDownLatch releaseWrite = new CountDownLatch(1);
        // odd while the write action is half done
        AtomicInteger value = new AtomicInteger();
        Thread writer = new Thread(() -> WriteAction.run(() -> {
            value.set(1);
            writeStarted.countDown();
            await(releaseWrite);
            value.set(2);
        }), "Test Background Writer");
        writer.start();

        CompletableFuture<Integer> read;
        try {
            await(writeStarted);

            read = HeadlessUIAccess.INSTANCE.giveAsync(() -> ReadAction.compute(() -> value.get()));
            Thread.sleep(300);
            assertThat(read).as("the read action must wait for the write action").isNotDone();
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(read).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS).isEqualTo(2);
        writer.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
    }

    @Test
    public void readActionHoldsReadLock(Application application) {
        ApplicationEx applicationEx = (ApplicationEx) application;

        CompletableFuture<Boolean> insideRead = HeadlessUIAccess.INSTANCE.giveAsync(
            () -> ReadAction.compute(() -> applicationEx.holdsReadLock())
        );
        assertThat(insideRead).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS).isEqualTo(Boolean.TRUE);

        CompletableFuture<Boolean> outsideRead = HeadlessUIAccess.INSTANCE.giveAsync(applicationEx::holdsReadLock);
        assertThat(outsideRead).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS).isEqualTo(Boolean.FALSE);
    }

    @Test
    public void writeActionInsideReadAction(Application application) {
        ApplicationEx applicationEx = (ApplicationEx) application;
        AtomicBoolean written = new AtomicBoolean();

        CompletableFuture<Boolean> readLockAfterWrite = HeadlessUIAccess.INSTANCE.giveAsync(() -> ReadAction.compute(() -> {
            WriteAction.run(() -> written.set(applicationEx.isWriteAccessAllowed()));
            return applicationEx.holdsReadLock() && !applicationEx.isWriteAccessAllowed();
        }));

        assertThat(readLockAfterWrite).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS).isEqualTo(Boolean.TRUE);
        assertThat(written).isTrue();
    }

    @Test
    public void readActionWaitingForWriteActionRunsItsTransferredPart(Application application) throws Exception {
        TransferredWriteActionService transferService = application.getInstance(TransferredWriteActionService.class);

        CountDownLatch writeStarted = new CountDownLatch(1);
        CountDownLatch transfer = new CountDownLatch(1);
        AtomicBoolean ranOnUIThread = new AtomicBoolean();
        AtomicBoolean writeFinished = new AtomicBoolean();
        Thread writer = new Thread(() -> WriteAction.run(() -> {
            writeStarted.countDown();
            await(transfer);
            // the UI thread is inside the wait for its read lock: the part given to it has to run from there
            transferService.runOnEdtWithTransferredWriteActionAndWait(() -> ranOnUIThread.set(UIAccess.isUIThread()));
            writeFinished.set(true);
        }), "Test Background Writer");
        writer.start();

        CompletableFuture<Boolean> read;
        try {
            await(writeStarted);

            read = HeadlessUIAccess.INSTANCE.giveAsync(() -> ReadAction.compute(() -> writeFinished.get()));
            Thread.sleep(300);
            assertThat(read).isNotDone();
        }
        finally {
            transfer.countDown();
        }

        assertThat(read).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS).isEqualTo(Boolean.TRUE);
        assertThat(ranOnUIThread).isTrue();
        writer.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
    }

    @Test
    public void modalTaskStartedInsideReadActionWrites() {
        AtomicBoolean written = new AtomicBoolean();

        CompletableFuture<Boolean> result = HeadlessUIAccess.INSTANCE.giveAsync(
            () -> ReadAction.compute(() -> ProgressManager.getInstance().runProcessWithProgressSynchronously(
                () -> WriteAction.run(() -> written.set(true)),
                LocalizeValue.of("Write under modal progress inside a read action"),
                false,
                null
            ))
        );

        assertThat(result).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS).isEqualTo(Boolean.TRUE);
        assertThat(written).isTrue();
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }
        catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }
}
