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
import consulo.mcpServer.McpProjectPaths;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;

import java.io.IOException;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author UNV
 * @since 2026-12-30
 */
public class FileSearcher implements Predicate<VirtualFile> {
    public static final int MAX_FILE_LENGTH = 10 * 1024 * 1024;
    private static final int MAX_RESULT_LENGTH = 90_000;

    private final Project myProject;
    private final Pattern myPattern;
    private final int myLimit;
    private final StringBuilder myBuilder = new StringBuilder();
    private int myFound = 0;

    public FileSearcher(Project project, Pattern pattern, int limit) {
        myProject = project;
        myPattern = pattern;
        myLimit = limit;
    }

    @Override
    public boolean test(VirtualFile file) {
        if (file.getLength() > MAX_FILE_LENGTH || file.getFileType().isBinary()) {
            return true;
        }

        String text;
        try {
            text = VirtualFileUtil.loadText(file);
        }
        catch (IOException e) {
            return true;
        }

        String path = McpProjectPaths.relativePath(myProject, file);
        String[] lines = text.split("\\r\\n?|\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            Matcher matcher = myPattern.matcher(line);
            if (matcher.find()) {
                myBuilder.append(path).append(':').append(i + 1).append(": ")
                    .append(SearchMatcher.clipped(line, matcher.start(), matcher.end())).append('\n');
                if (++myFound >= myLimit || myBuilder.length() >= MAX_RESULT_LENGTH) {
                    myBuilder.append("[search stopped after ").append(myFound).append(" matches: ")
                        .append(myFound >= myLimit ? "limit reached" : "result size limit reached").append("]\n");
                    return false;
                }
            }
        }
        return true;
    }

    public McpToolCallResult toResult() {
        return McpToolCallResult.text(myBuilder.toString());
    }
}
