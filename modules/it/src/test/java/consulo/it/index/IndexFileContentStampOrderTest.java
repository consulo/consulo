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
package consulo.it.index;

import consulo.it.HeadlessApplicationExtension;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.index.impl.internal.IndexFileContent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The indexer re-reads a file when {@code content.getTimeStamp() != file.getTimeStamp()}. That check only works if the
 * timestamp of {@link IndexFileContent} is the one the bytes were read at: a refresh landing right after the bytes are
 * read must leave the content with the old timestamp, or stale bytes get indexed and stamped as up to date.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class IndexFileContentStampOrderTest {
    private static final long OLD_TIMESTAMP = 1000;
    private static final long NEW_TIMESTAMP = 2000;

    @Test
    public void timestampIsTakenBeforeBytes() throws IOException {
        RefreshedAfterReadFile file = new RefreshedAfterReadFile();

        IndexFileContent content = new IndexFileContent(file);
        content.cache();

        assertThat(new String(content.getBytes(), StandardCharsets.UTF_8)).isEqualTo("old");
        assertThat(file.getTimeStamp()).as("the refresh landed after the read").isEqualTo(NEW_TIMESTAMP);
        assertThat(content.getTimeStamp())
            .as("the content must keep the timestamp of its bytes, so the indexer sees the file changed and re-reads it")
            .isEqualTo(OLD_TIMESTAMP);
    }

    /**
     * Returns the old bytes, and the file gets the new timestamp right after - as if a refresh applied a change on disk
     * while the indexer was holding the bytes it had just read
     */
    private static class RefreshedAfterReadFile extends LightVirtualFile {
        private long myTimeStamp = OLD_TIMESTAMP;

        RefreshedAfterReadFile() {
            super("Stamp.txt", "old");
        }

        @Override
        public byte[] contentsToByteArray() throws IOException {
            byte[] bytes = "old".getBytes(StandardCharsets.UTF_8);
            myTimeStamp = NEW_TIMESTAMP;
            return bytes;
        }

        @Override
        public long getTimeStamp() {
            return myTimeStamp;
        }
    }
}
