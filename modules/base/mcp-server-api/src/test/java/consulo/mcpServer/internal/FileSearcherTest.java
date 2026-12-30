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
package consulo.mcpServer.internal;

import consulo.mcp.tool.McpToolCallResult;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/**
 * @author UNV
 * @since 2026-12-30
 */
public class FileSearcherTest {
    private static final class SearcherFixture implements AutoCloseable {
        private final VirtualFile myBaseDir;
        private final Project myProject;
        private final MockedStatic<VirtualFileUtil> myUtil;
        private final FileSearcher mySearcher;
        private boolean walkAborted = true;

        SearcherFixture(@Nullable String text, int limit) {
            this(text, limit, "TODO");
        }

        SearcherFixture(@Nullable String text, int limit, String query) {
            myBaseDir = mock(VirtualFile.class);
            when(myBaseDir.getName()).thenReturn("src");
            when(myBaseDir.getPath()).thenReturn("src");

            myProject = mock(Project.class);
            when(myProject.getBaseDir()).thenReturn(myBaseDir);

            myUtil = mockStatic(VirtualFileUtil.class);
            if (text != null) {
                myUtil.when(() -> VirtualFileUtil.loadText(any())).thenReturn(text);
            }
            myUtil.when(() -> VirtualFileUtil.getRelativePath(any(), any())).thenReturn(PATH);

            mySearcher = new FileSearcher(myProject, SearchMatcher.compile(query, true, true), limit);
        }

        McpToolCallResult run() {
            walkAborted = !process(file());
            return toResult();
        }

        boolean process(VirtualFile file) {
            boolean proceed = mySearcher.process(file);
            walkAborted &= !proceed;
            return proceed;
        }

        McpToolCallResult toResult() {
            return mySearcher.toResult();
        }

        VirtualFile file() {
            VirtualFile file = mock(VirtualFile.class);
            when(file.getParent()).thenReturn(myBaseDir);
            when(file.getName()).thenReturn("Main.java");
            when(file.getPath()).thenReturn("/project/" + PATH);

            FileType type = mock(FileType.class);
            when(type.isBinary()).thenReturn(false);
            when(file.getFileType()).thenReturn(type);
            return file;
        }

        @Override
        public void close() {
            myUtil.close();
        }
    }

    private static final String PATH = "src/Main.java";

    @Test
    public void reportsEveryMatchAsPathLineText() throws Exception {
        try (SearcherFixture fixture = new SearcherFixture("first line\n// TODO: fix this\nlast line", 100)) {
            McpToolCallResult result = fixture.run();

            assertThat(result.getContent()).containsExactly(PATH + ":2: // TODO: fix this\n");
        }
    }

    @Test
    public void noMatchProducesAnEmptyResult() throws Exception {
        try (SearcherFixture fixture = new SearcherFixture("nothing here", 100)) {
            assertThat(fixture.run().getContent()).containsExactly("");
        }
    }

    @Test
    public void crlfAndCrLineBreaksKeepLineNumbers() throws Exception {
        try (SearcherFixture fixture = new SearcherFixture("\n TODO one\r\n\r\tTODO two\r\n", 100, "^\\s+TODO")) {
            assertThat(fixture.run().getContent()).containsExactly(
                PATH + ":2:  TODO one\n" +
                    PATH + ":4: \tTODO two\n"
            );
        }
    }

    @Test
    public void limitStopsTheWalk() throws Exception {
        try (SearcherFixture fixture = new SearcherFixture("TODO one\nTODO two\nTODO three", 2)) {
            McpToolCallResult result = fixture.run();

            // the searcher reports the walk must abort - the third match never lands in the result
            assertThat(fixture.walkAborted).isTrue();
            assertThat(result.getContent()).containsExactly(
                PATH + ":1: TODO one\n" +
                    PATH + ":2: TODO two\n" +
                    "[search stopped after 2 matches: limit reached]\n"
            );
        }
    }

    @Test
    public void resultBudgetStopsTheWalk() throws Exception {
        String text = ("TODO " + "x".repeat(1000) + "\n").repeat(1000);
        try (SearcherFixture fixture = new SearcherFixture(text, 1000)) {
            String content = fixture.run().getContent().getFirst();
            assertThat(fixture.walkAborted).isTrue();
            assertThat(content)
                .hasSizeLessThan(100_000)
                .endsWith(" matches: result size limit reached]\n");
        }
    }

    @Test
    public void hugeFilesAreSkippedWithoutBeingRead() throws Exception {
        try (SearcherFixture fixture = new SearcherFixture(null, 10)) {
            VirtualFile file = fixture.file();
            when(file.getLength()).thenReturn(2 * 1024 * 1024L);

            assertThat(fixture.process(file)).isTrue();
            assertThat(fixture.toResult().getContent()).containsExactly("");
            fixture.myUtil.verify(() -> VirtualFileUtil.loadText(any()), never());
        }
    }

    @Test
    public void binaryFilesAreSkipped() throws Exception {
        try (SearcherFixture fixture = new SearcherFixture(null, 10)) {
            VirtualFile file = fixture.file();
            when(file.getFileType().isBinary()).thenReturn(true);

            assertThat(fixture.process(file)).isTrue();
            assertThat(fixture.toResult().getContent()).containsExactly("");
            fixture.myUtil.verify(() -> VirtualFileUtil.loadText(any()), never());
        }
    }

    @Test
    public void unreadableFilesAreSkipped() throws Exception {
        try (SearcherFixture fixture = new SearcherFixture(null, 10)) {
            fixture.myUtil.when(() -> VirtualFileUtil.loadText(any())).thenThrow(new IOException("broken"));

            assertThat(fixture.process(fixture.file())).isTrue();
            assertThat(fixture.toResult().getContent()).containsExactly("");
        }
    }

    private static final Pattern LINE_FORMAT = Pattern.compile("([^:]++):(\\d++): ([^\\n]*+)\\n?");

    @Test
    public void matchedLinesAreClippedAroundTheMatch() throws Exception {
        String longLine = "x".repeat(1000) + " TODO " + "y".repeat(1000);
        try (SearcherFixture fixture = new SearcherFixture(longLine, 10)) {
            String line = fixture.run().getContent().getFirst();

            assertThat(line).matches(LINE_FORMAT);

            Matcher matcher = LINE_FORMAT.matcher(line);
            matcher.matches();

            assertThat(matcher.group(1)).isEqualTo(PATH);
            assertThat(matcher.group(2)).isEqualTo("1");
            assertThat(matcher.group(3))
                .contains("TODO")
                .hasSizeLessThanOrEqualTo(SearchMatcher.MAX_LINE_LENGTH + 2);
        }
    }
}
