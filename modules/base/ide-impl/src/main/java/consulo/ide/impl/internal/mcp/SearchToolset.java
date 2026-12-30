/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package consulo.ide.impl.internal.mcp;

import consulo.annotation.component.ExtensionImpl;
import consulo.mcp.tool.McpParameter;
import consulo.mcp.tool.McpToolCallResult;
import consulo.mcpServer.McpProjectPaths;
import consulo.mcpServer.McpToolActions;
import consulo.mcpServer.McpToolCallContext;
import consulo.mcpServer.McpToolGroup;
import consulo.mcpServer.McpToolRegistrar;
import consulo.mcpServer.McpToolset;
import consulo.mcpServer.internal.FileSearcher;
import consulo.mcpServer.internal.SearchMatcher;
import consulo.module.content.ProjectFileIndex;
import consulo.project.Project;
import consulo.util.lang.MathUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import jakarta.inject.Singleton;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * @author VISTALL
 * @since 2026-08-03
 */
@ExtensionImpl
@Singleton
public class SearchToolset implements McpToolset {
    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 500;

    @Override
    public McpToolGroup getGroup() {
        return McpToolGroup.SEARCH;
    }

    @Override
    public void registerTools(McpToolRegistrar registrar) {
        registrar.tool("search_file")
            .description(
                "Finds project files whose name contains the given substring, case insensitively. "
                    + "Walks project content through the IDE's virtual file system, skipping excluded and ignored directories; "
                    + "libraries are not searched."
            )
            .readOnly()
            .idempotent()
            .requiresProject()
            .param(McpParameter.string("nameSubstring", "Substring to look for in file names."))
            .param(
                McpParameter.integer("limit", "Maximum number of results, at most " + MAX_LIMIT + ".")
                    .defaultValue(DEFAULT_LIMIT)
            )
            .handler(SearchToolset::searchFile);

        registrar.tool("search_text")
            .description(
                "Finds project files containing the given text, reporting each match as path:line: text, "
                    + "with matched lines cut to " + SearchMatcher.MAX_LINE_LENGTH + " characters. "
                    + "Scans the content of project files directly rather than using an index, "
                    + "skipping excluded and ignored directories, binary files and files over 1 MB. "
                    + "Stops once limit matches are found."
            )
            .readOnly()
            .idempotent()
            .requiresProject()
            .param(McpParameter.string("text", "Text to look for."))
            .param(McpParameter.bool("caseSensitive", "Whether the match is case sensitive.").defaultValue(false))
            .param(
                McpParameter.integer("limit", "Maximum number of matching lines, at most " + MAX_LIMIT + ".")
                    .defaultValue(DEFAULT_LIMIT)
            )
            .handler(context -> searchContent(context, false));

        registrar.tool("search_regex")
            .description(
                "Finds project files whose lines match the given Java regular expression, reporting each match as path:line: text, "
                    + "with matched lines cut to " + SearchMatcher.MAX_LINE_LENGTH + " characters. "
                    + "The pattern is matched against one line at a time, so it cannot span lines. "
                    + "Scans the content of project files directly rather than using an index, "
                    + "skipping excluded and ignored directories, binary files and files over 1 MB. "
                    + "Stops once limit matches are found."
            )
            .readOnly()
            .idempotent()
            .requiresProject()
            .param(McpParameter.string("pattern", "Java regular expression to match against each line."))
            .param(McpParameter.bool("caseSensitive", "Whether the match is case sensitive.").defaultValue(false))
            .param(
                McpParameter.integer("limit", "Maximum number of matching lines, at most " + MAX_LIMIT + ".")
                    .defaultValue(DEFAULT_LIMIT)
            )
            .handler(context -> searchContent(context, true));
    }

    private static CompletableFuture<McpToolCallResult> searchFile(McpToolCallContext context) {
        Project project = context.getProject();
        String nameSubstring = context.getString("nameSubstring").toLowerCase(Locale.ROOT);
        int limit = MathUtil.clamp(context.getInt("limit"), 1, MAX_LIMIT);

        return McpToolActions.readAction(project, () -> {
            StringBuilder builder = new StringBuilder();
            int[] found = {0};

            visitContent(project, file -> {
                if (file.getName().toLowerCase(Locale.ROOT).contains(nameSubstring)) {
                    builder.append(McpProjectPaths.relativePath(project, file)).append('\n');
                    return ++found[0] < limit;
                }
                return true;
            });

            return McpToolCallResult.text(builder.toString());
        });
    }

    private static CompletableFuture<McpToolCallResult> searchContent(McpToolCallContext context, boolean regex) {
        Project project = context.getProject();
        boolean caseSensitive = context.getBoolean("caseSensitive");
        int limit = MathUtil.clamp(context.getInt("limit"), 1, MAX_LIMIT);

        String query = regex ? context.getString("pattern") : context.getString("text");
        Pattern pattern = SearchMatcher.compile(query, regex, caseSensitive);

        return McpToolActions.readAction(project, () -> {
            FileSearcher fileSearcher = new FileSearcher(project, pattern, limit);

            visitContent(project, fileSearcher);

            return fileSearcher.toResult();
        });
    }

    /**
     * Walks project content only, so libraries, excluded roots and ignored directories stay out of results.
     * A processor returning false aborts the whole walk, which is what makes the result limits real.
     */
    private static void visitContent(Project project, Predicate<VirtualFile> processor) {
        ProjectFileIndex fileIndex = ProjectFileIndex.getInstance(project);

        VirtualFileUtil.iterateChildrenRecursively(
            McpProjectPaths.baseDir(project),
            file -> !fileIndex.isExcluded(file) && !fileIndex.isUnderIgnored(file),
            file -> file.isDirectory() || processor.test(file)
        );
    }
}
