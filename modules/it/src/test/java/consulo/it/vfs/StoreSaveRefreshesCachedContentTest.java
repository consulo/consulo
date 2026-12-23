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

import consulo.application.Application;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.project.Project;
import consulo.project.impl.internal.store.IProjectStore;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileWithId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The settings store writes its files via NIO, past the VFS, and keeps the VFS in sync with a content change event which
 * carries the new length and timestamp. The content the VFS cached before the save must not be served afterwards:
 * it was served padded with zero bytes up to the new length, and since length and timestamp match the disk, no refresh
 * ever corrected it.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessProjectExtension.class)
public class StoreSaveRefreshesCachedContentTest {
    private static final long TIMEOUT_SECONDS = 30;
    private static final String STORAGE_FILE = "it-cached-content-test.xml";

    @Test
    public void contentCachedBeforeSaveIsNotServedAfterIt(Application application, HeadlessProjects projects) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-store-cached-content");
        Project project = projects.open(directory);

        IProjectStore store = project.getInstance(IProjectStore.class);
        ValueComponent component = new ValueComponent();
        assertThat(store.loadStateIfStorable(component)).isNotNull();

        component.myValue = "short";
        saveProject(project, application);

        Path storageFile = directory.resolve(Project.DIRECTORY_STORE_FOLDER).resolve(STORAGE_FILE);
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(storageFile);
        assertThat(file).isNotNull();

        // the VFS caches the content of the first save
        assertThat(file.contentsToByteArray()).isEqualTo(Files.readAllBytes(storageFile));

        component.myValue = "a value long enough to make the second save of the file longer than the first one";
        saveProject(project, application);

        byte[] onDisk = Files.readAllBytes(storageFile);
        assertThat(new String(onDisk)).contains(component.myValue);
        assertThat(file.getLength()).isEqualTo(onDisk.length);
        assertThat(file.contentsToByteArray()).as("content of the file after the second save").isEqualTo(onDisk);
    }

    @Test
    public void cachedContentNotMatchingRecordedLengthIsReloaded() throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-stale-cached-content");
        Path path = directory.resolve("content.txt");
        Files.writeString(path, "old");

        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
        assertThat(file).isNotNull();
        assertThat(file.contentsToByteArray()).isEqualTo("old".getBytes());

        // a change which missed the cache: the record follows the disk, the cached content stays the old one
        byte[] newContent = "new and longer content".getBytes();
        Files.write(path, newContent);
        long timestamp = file.getTimeStamp() + 10_000;
        Files.setLastModifiedTime(path, FileTime.fromMillis(timestamp));
        int id = ((VirtualFileWithId) file).getId();
        invokeRecords("setLength", id, (long) newContent.length);
        invokeRecords("setTimestamp", id, timestamp);

        assertThat(file.contentsToByteArray()).as("content of the file with a stale cache").isEqualTo(newContent);
    }

    private static void invokeRecords(String name, int id, long value) throws ReflectiveOperationException {
        Class<?> records = Class.forName("consulo.virtualFileSystem.impl.internal.FSRecords");
        Method method = records.getDeclaredMethod(name, int.class, long.class);
        method.setAccessible(true);
        method.invoke(null, id, value);
    }

    private static void saveProject(Project project, Application application) throws Exception {
        project.saveAsync(application.getLastUIAccess())
            .runAsync(CoroutineScope.of(project.coroutineContext()), null)
            .toFuture()
            .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    public static class Bean {
        public String value = "default";
    }

    @State(name = "ItCachedContentTest", storages = @Storage(STORAGE_FILE))
    public static class ValueComponent implements PersistentStateComponent<Bean> {
        public volatile String myValue = "default";

        @Override
        public @Nullable Bean getState() {
            Bean bean = new Bean();
            bean.value = myValue;
            return bean;
        }

        @Override
        public void loadState(Bean state) {
            myValue = state.value;
        }
    }
}
