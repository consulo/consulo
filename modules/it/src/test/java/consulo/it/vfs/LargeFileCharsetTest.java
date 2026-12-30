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
import consulo.util.io.CharsetToolkit;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.RawFileLoader;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.BufferedOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Only the start of a file which is too large is loaded to tell its charset, through a stream which skips the byte order
 * mark. Without the mark UTF-16 looks like binary content, and the file got the default charset.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class LargeFileCharsetTest {
    private static final byte[] NO_BOM = {};

    @Test
    public void utf16LittleEndianIsToldByItsMark() throws Exception {
        assertCharset(CharsetToolkit.UTF16LE_BOM, StandardCharsets.UTF_16LE);
    }

    @Test
    public void utf16BigEndianIsToldByItsMark() throws Exception {
        assertCharset(CharsetToolkit.UTF16BE_BOM, StandardCharsets.UTF_16BE);
    }

    @Test
    public void utf8WithMarkIsToldByItsMark() throws Exception {
        assertCharset(CharsetToolkit.UTF8_BOM, StandardCharsets.UTF_8);
    }

    @Test
    public void fileWithoutMarkKeepsItsFirstBytes() throws Exception {
        assertCharset(NO_BOM, StandardCharsets.UTF_8);
    }

    private static void assertCharset(byte[] bom, Charset charset) throws Exception {
        String line = "\u0441\u0442\u0440\u043e\u043a\u0430 file\n";
        Path path = writeLargeFile(bom, line.getBytes(charset));
        try {
            VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
            assertThat(file).as("%s must be visible in the VFS", path).isNotNull();
            assertThat(RawFileLoader.getInstance().isTooLarge(file.getLength())).isTrue();

            byte[] start = VirtualFileUtil.loadBytes(file);
            assertThat(start).hasSize(RawFileLoader.getInstance().getLargeFilePreviewSize());
            assertThat(Arrays.copyOf(start, bom.length)).isEqualTo(bom);
            assertThat(CharsetToolkit.decodeString(start, charset)).startsWith(line);

            assertThat(file.getCharset()).isEqualTo(charset);

            try (InputStream stream = file.getInputStream()) {
                byte[] text = line.getBytes(charset);
                assertThat(stream.readNBytes(text.length)).as("the stream gives the text without the mark").isEqualTo(text);
            }
        }
        finally {
            Files.delete(path);
        }
    }

    private static Path writeLargeFile(byte[] bom, byte[] line) throws Exception {
        Path path = Files.createTempFile("consulo-it-large", ".txt");
        long size = RawFileLoader.getInstance().getFileLengthToCacheThreshold() + 1L;
        try (OutputStream stream = new BufferedOutputStream(Files.newOutputStream(path))) {
            stream.write(bom);
            for (long written = 0; written < size; written += line.length) {
                stream.write(line);
            }
        }
        return path;
    }
}
