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
package consulo.lsp.ide.impl.internal.startup;

import consulo.application.impl.internal.start.CommandLineArgs;
import consulo.application.impl.internal.start.ImportantFolderLocker;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * One server per system folder: two servers on the same caches corrupt them. The folder is held with a file lock for
 * the life of the process. A server started while the previous one is still leaving - the client restarts it - waits
 * for the lock a while; when another server keeps it, this one does not start.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspImportantFolderLocker implements ImportantFolderLocker {
    private static final String LOCK_FILE = ".lsp-server.lock";
    private static final long WAIT_MILLIS = TimeUnit.SECONDS.toMillis(30);
    private static final long RETRY_MILLIS = 200;

    private final Path mySystemPath;
    private @Nullable FileChannel myChannel;
    private @Nullable FileLock myLock;

    public LspImportantFolderLocker(String configPath, String systemPath) {
        mySystemPath = Path.of(systemPath);
    }

    @Override
    public ActivateStatus lock(String[] args) throws Exception {
        Files.createDirectories(mySystemPath);
        Path lockFile = mySystemPath.resolve(LOCK_FILE);
        FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);

        long deadline = System.currentTimeMillis() + WAIT_MILLIS;
        boolean waited = false;
        while (true) {
            FileLock lock = tryLock(channel);
            if (lock != null) {
                if (waited) {
                    System.err.println("The previous Consulo server left " + mySystemPath + ", starting");
                }
                myChannel = channel;
                myLock = lock;
                return ActivateStatus.NO_INSTANCE;
            }

            if (System.currentTimeMillis() >= deadline) {
                channel.close();
                System.err.println("Another Consulo server uses " + mySystemPath + " - two servers on one system folder"
                    + " would corrupt its caches. Stop it, or give this one another folder (-Dconsulo.system.path).");
                return ActivateStatus.CANNOT_ACTIVATE;
            }

            if (!waited) {
                waited = true;
                System.err.println("Another Consulo server uses " + mySystemPath + ", waiting for it to leave");
            }
            Thread.sleep(RETRY_MILLIS);
        }
    }

    private static @Nullable FileLock tryLock(FileChannel channel) throws IOException {
        try {
            return channel.tryLock();
        }
        catch (OverlappingFileLockException e) {
            // held by this process already
            return null;
        }
    }

    @Override
    public void setExternalInstanceListener(Consumer<CommandLineArgs> argsConsumer) {
    }

    @Override
    public void dispose() {
        try {
            FileLock lock = myLock;
            if (lock != null) {
                lock.release();
            }
            FileChannel channel = myChannel;
            if (channel != null) {
                channel.close();
            }
        }
        catch (IOException e) {
            // the lock goes with the process anyway; the logger may be gone at this point of the shutdown
            System.err.println("Cannot release the lock of " + mySystemPath + ": " + e);
        }
        myLock = null;
        myChannel = null;
    }
}
