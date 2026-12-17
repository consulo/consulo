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

import consulo.it.HeadlessApplicationExtension;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileWithId;
import consulo.virtualFileSystem.impl.internal.PersistentFSImpl;
import consulo.virtualFileSystem.internal.PersistentFS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@code PersistentFSImpl.contentsToByteArray} reads the file from disk outside of its lock, then caches the bytes and
 * clears {@code MUST_RELOAD_CONTENT}. A refresh which applies a change of the file in between must not be lost: the bytes
 * read before the change may not end up in the cache as the up to date content of the file.
 * <p>
 * The reader is caught in its disk read by its stack, then the lock is held while the file is changed on disk and
 * refreshed, so the reader can only cache its bytes after the refresh. When the reader is not caught in time the test
 * is skipped, not passed.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class RefreshDuringContentLoadTest {
    // big enough for the disk read to take a while, so the reader can be caught in it - below the 20MB content load limit
    private static final int SIZE = 16 * 1024 * 1024;

    @Test
    @Timeout(120)
    public void refreshDuringLoadIsNotLost() throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-refresh-during-load");
        Path path = directory.resolve("content.txt");
        byte[] oldContent = content('a', SIZE);
        byte[] newContent = content('b', SIZE + 1);
        Files.write(path, oldContent);

        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
        assertThat(file).isNotNull();

        Object inputLock = inputLock();

        // finding the file may have cached its content (file type detection) - the reader has to load it from disk
        ((PersistentFSImpl) PersistentFS.getInstance()).cleanPersistedContent(((VirtualFileWithId) file).getId());

        AtomicReference<Throwable> readerError = new AtomicReference<>();
        Thread reader = new Thread(() -> {
            try {
                file.contentsToByteArray();
            }
            catch (Throwable e) {
                readerError.set(e);
            }
        }, "content reader");
        reader.start();

        boolean caught = false;
        String lastStack = "";
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (reader.isAlive() && System.nanoTime() < deadline) {
            if (isReadingFromDisk(reader)) {
                synchronized (inputLock) {
                    replace(directory, path, newContent, file.getTimeStamp() + 10_000);
                    file.refresh(false, false);

                    // the reader is still before caching its bytes - it waits for the lock
                    caught = waitBlocked(reader);
                }
                break;
            }
            lastStack = Arrays.toString(reader.getStackTrace());
            Thread.onSpinWait();
        }
        reader.join(30_000);

        String stack = lastStack;
        assumeTrue(caught, () -> "the reader was not caught in its disk read, last seen at " + stack);
        assertThat(readerError.get()).isNull();

        byte[] actual = file.contentsToByteArray();
        assertThat(actual.length).as("length of the content after the refresh").isEqualTo(newContent.length);
        assertThat(Arrays.equals(actual, newContent)).as("the content after the refresh is the new one").isTrue();
    }

    /**
     * Replaces the file by a new inode, so a reader of the old one keeps reading the old content to its end
     */
    private static void replace(Path directory, Path path, byte[] content, long lastModified) throws Exception {
        Path changed = directory.resolve(path.getFileName() + ".new");
        Files.write(changed, content);
        Files.setLastModifiedTime(changed, FileTime.fromMillis(lastModified));
        Files.move(changed, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static boolean isReadingFromDisk(Thread reader) {
        boolean inPersistentFs = false;
        boolean inDelegate = false;
        for (StackTraceElement element : reader.getStackTrace()) {
            String className = element.getClassName();
            if (className.endsWith(".PersistentFSImpl") && element.getMethodName().equals("contentsToByteArray")) {
                inPersistentFs = true;
            }
            if (className.startsWith("java.nio.") || className.startsWith("sun.nio.") || className.startsWith("java.io.")) {
                inDelegate = true;
            }
        }
        return inPersistentFs && inDelegate;
    }

    private static boolean waitBlocked(Thread reader) throws InterruptedException {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (System.nanoTime() < deadline) {
            if (!reader.isAlive()) {
                return false;
            }
            if (reader.getState() == Thread.State.BLOCKED) {
                return true;
            }
            Thread.sleep(1);
        }
        return false;
    }

    private static Object inputLock() throws ReflectiveOperationException {
        PersistentFS persistentFS = PersistentFS.getInstance();
        Field field = persistentFS.getClass().getDeclaredField("myInputLock");
        field.setAccessible(true);
        return field.get(persistentFS);
    }

    private static byte[] content(char c, int size) {
        byte[] bytes = new byte[size];
        Arrays.fill(bytes, (byte) c);
        return bytes;
    }
}
