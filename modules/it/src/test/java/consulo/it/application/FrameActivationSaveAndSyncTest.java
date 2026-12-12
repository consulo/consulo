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
import consulo.application.SaveAndSyncHandler;
import consulo.application.WriteAction;
import consulo.application.progress.ProgressManager;
import consulo.component.messagebus.MessageBusConnection;
import consulo.document.FileDocumentManager;
import consulo.document.event.FileDocumentManagerListener;
import consulo.fileEditor.impl.internal.BaseSaveAndSyncHandler;
import consulo.it.HeadlessApplicationExtension;
import consulo.it.internal.HeadlessUIAccess;
import consulo.ui.UIAccess;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the IDE does when its window gets the focus and loses it: the files are synced with the disk, everything is saved.
 * Neither may hold the UI thread while a write action is busy elsewhere, and leaving the window again and again during a
 * save must not start a save for each time.
 *
 * @author VISTALL
 * @since 2026-12-12
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class FrameActivationSaveAndSyncTest {
    private static final long TIMEOUT_SECONDS = 30;

    @Test
    public void activationSyncsOffTheUIThreadWhileAWriteActionIsBusy(Application application, @TempDir Path tempDir)
        throws Exception {
        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertThat(root).isNotNull();
        Path path = Files.writeString(tempDir.resolve("open.txt"), "before");
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
        assertThat(file).isNotNull();
        assertThat(file.getLength()).isEqualTo(6);

        AtomicReference<Boolean> syncedOnUIThread = new AtomicReference<>();
        CountDownLatch syncStarted = new CountDownLatch(1);
        CountDownLatch syncFinished = new CountDownLatch(1);

        // the file is the one shown in the editor: it is synced right away, synchronously
        BaseSaveAndSyncHandler handler = new BaseSaveAndSyncHandler(
            application,
            ((BaseSaveAndSyncHandler) SaveAndSyncHandler.getInstance()).getSettings(),
            ProgressManager.getInstance(),
            FileDocumentManager.getInstance()
        ) {
            @Override
            public void refreshOpenFiles() {
                syncedOnUIThread.set(UIAccess.isUIThread());
                syncStarted.countDown();
                RefreshQueue.getInstance().refresh(false, false, null, List.of(file));
                syncFinished.countDown();
            }
        };

        CountDownLatch writeStarted = new CountDownLatch(1);
        CountDownLatch releaseWrite = new CountDownLatch(1);
        CompletableFuture<Void> write = CompletableFuture.runAsync(() -> WriteAction.run(() -> {
            writeStarted.countDown();
            await(releaseWrite);
        }));

        try {
            await(writeStarted);
            Files.writeString(path, "after, and longer");

            assertThat(HeadlessUIAccess.INSTANCE.giveAsync(() -> {
                handler.onFrameActivated();
                return true;
            })).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);

            await(syncStarted);
            assertThat(syncedOnUIThread.get()).as("open files are synced on the UI thread").isFalse();

            // the sync waits for the write action, the UI thread does not
            assertThat(syncFinished.await(500, TimeUnit.MILLISECONDS)).isFalse();
            assertThat(HeadlessUIAccess.INSTANCE.giveAsync(() -> true)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        finally {
            releaseWrite.countDown();
        }

        assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        await(syncFinished);
        assertThat(file.getLength()).isEqualTo(17);

        handler.dispose();
    }

    @Test
    public void leavingTheWindowDuringASaveDoesNotStartASaveEachTime(Application application) throws Exception {
        BaseSaveAndSyncHandler handler = (BaseSaveAndSyncHandler) SaveAndSyncHandler.getInstance();

        AtomicInteger saves = new AtomicInteger();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        MessageBusConnection connection = application.getMessageBus().connect();
        try {
            connection.subscribe(FileDocumentManagerListener.class, new FileDocumentManagerListener() {
                @Override
                public void beforeAllDocumentsSaving() {
                    // the first save is held where it starts, on the UI thread, as if it waited for a write lock
                    if (saves.incrementAndGet() == 1) {
                        firstStarted.countDown();
                        await(releaseFirst);
                    }
                }
            });

            List<CompletableFuture<Boolean>> left = new ArrayList<>();
            try {
                left.add(leave(handler));
                await(firstStarted);

                // the window is entered and left again and again: the UI thread is busy, the events wait in its queue
                for (int i = 0; i < 5; i++) {
                    left.add(leave(handler));
                }
            }
            finally {
                releaseFirst.countDown();
            }

            assertThat(left).allSatisfy(leave -> assertThat(leave).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS));

            // whatever is still running or queued is over when this one is
            assertThat(application.saveAllWithProgress(HeadlessUIAccess.INSTANCE)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);

            // the first save, one or two for the five times the window was left during it, and maybe the one asked here -
            // not one for each time, which would be seven
            assertThat(saves.get()).isBetween(2, 4);
        }
        finally {
            connection.disconnect();
        }
    }

    private static CompletableFuture<Boolean> leave(BaseSaveAndSyncHandler handler) {
        return HeadlessUIAccess.INSTANCE.giveAsync(() -> {
            handler.onFrameActivated();
            handler.onFrameDeactivated();
            return true;
        });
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
