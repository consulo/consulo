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

import consulo.application.WriteAction;
import consulo.it.HeadlessApplicationExtension;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A write action which finds a file the file system does not know yet - opening a project finds the directory of every
 * module that way, and a module added since the last start is such a directory - refreshes synchronously. The scan of
 * that refresh takes read actions, which wait for the write action to end, so the write action scans itself instead of
 * waiting for the refresh queue.
 *
 * @author VISTALL
 * @since 2026-12-12
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class RefreshInWriteActionTest {
    private static final long TIMEOUT_SECONDS = 30;

    @Test
    public void writeActionFindsNewDirectory(@TempDir Path tempDir) throws Exception {
        Path root = tempDir.toRealPath();
        // the parent is known, the directory below it is created afterwards - as a module directory checked out since
        VirtualFile parent = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(root);
        assertThat(parent).isNotNull();
        parent.getChildren();

        Path module = Files.createDirectory(root.resolve("module"));

        CompletableFuture<VirtualFile> found = CompletableFuture.supplyAsync(
            () -> WriteAction.compute(() -> LocalFileSystem.getInstance().refreshAndFindFileByNioFile(module))
        );

        VirtualFile directory = found.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(directory).as("the new directory found from a write action").isNotNull();
        assertThat(directory.isDirectory()).isTrue();
    }
}
