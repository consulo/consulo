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
import consulo.component.messagebus.MessageBusConnection;
import consulo.document.event.FileDocumentManagerListener;
import consulo.it.HeadlessApplicationExtension;
import consulo.it.internal.HeadlessUIAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every switch away from the window asks for "Save All". While one is running - held up by a busy write lock, for one - the
 * next switches must not start more of them side by side: they share one more run, which saves what changed meanwhile.
 *
 * @author VISTALL
 * @since 2026-12-12
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class SaveAllOneAtATimeTest {
    private static final long TIMEOUT_SECONDS = 30;

    @Test
    public void requestsDuringARunningSaveShareOneMoreRun(Application application) throws Exception {
        AtomicInteger saves = new AtomicInteger();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        MessageBusConnection connection = application.getMessageBus().connect();
        try {
            connection.subscribe(FileDocumentManagerListener.class, new FileDocumentManagerListener() {
                @Override
                public void beforeAllDocumentsSaving() {
                    // the first save is held where it starts, as if it waited for a write lock
                    if (saves.incrementAndGet() == 1) {
                        firstStarted.countDown();
                        await(releaseFirst);
                    }
                }
            });

            CompletableFuture<Void> first = application.saveAllWithProgress(HeadlessUIAccess.INSTANCE);
            List<CompletableFuture<Void>> whileRunning = new ArrayList<>();
            try {
                await(firstStarted);

                // the window is left and entered again and again
                for (int i = 0; i < 5; i++) {
                    whileRunning.add(application.saveAllWithProgress(HeadlessUIAccess.INSTANCE));
                }

                assertThat(first).isNotDone();
                assertThat(whileRunning).allSatisfy(save -> {
                    assertThat(save).isNotDone();
                    assertThat(save).isNotSameAs(first);
                    assertThat(save).isSameAs(whileRunning.get(0));
                });
                assertThat(saves).as("saves started while the first one is running").hasValue(1);
            }
            finally {
                releaseFirst.countDown();
            }

            assertThat(first).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(whileRunning.get(0)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(saves).as("the first save, and one more for all the requests made during it").hasValue(2);

            // nothing is running anymore: a request starts a save of its own
            CompletableFuture<Void> later = application.saveAllWithProgress(HeadlessUIAccess.INSTANCE);
            assertThat(later).isNotSameAs(whileRunning.get(0));
            assertThat(later).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(saves).hasValue(3);
        }
        finally {
            connection.disconnect();
        }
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
