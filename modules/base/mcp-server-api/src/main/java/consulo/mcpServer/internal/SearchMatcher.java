/*
 * Copyright 2026 consulo.io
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

import consulo.mcp.tool.McpToolException;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * The matching rules of the search tools, apart from the virtual file system they walk - the rules which bound the
 * result an agent gets, so a toolset cannot hand it more than it may carry.
 *
 * @author VISTALL
 * @author UNV
 * @since 2026-08-04
 */
public final class SearchMatcher {
    /**
     * How long one matched line may be in the results - minified or generated sources may carry megabytes on a single line.
     */
    public static final int MAX_LINE_LENGTH = 250;

    private SearchMatcher() {
    }

    /**
     * The pattern of a query - the plain text of a content search is quoted, the regular expression of a regex
     * search is compiled as it is.
     *
     * @throws McpToolException when the regular expression is invalid
     */
    public static Pattern compile(String query, boolean regex, boolean caseSensitive) {
        int flags = caseSensitive ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        try {
            return Pattern.compile(regex ? query : Pattern.quote(query), flags);
        }
        catch (PatternSyntaxException e) {
            throw new McpToolException("Invalid regular expression: " + e.getMessage());
        }
    }

    /**
     * Search result trimmed and cut up to maximum length containing matched region.
     */
    public static String clipped(String line, int matchStart, int matchEnd) {
        return clipped(line, matchStart, matchEnd, MAX_LINE_LENGTH);
    }

    static String clipped(String line, int matchStart, int matchEnd, int maxLength) {
        int from = 0, to = line.length();
        while (from < matchStart && Character.isWhitespace(line.charAt(from))) {
            from++;
        }
        while (matchEnd < to && Character.isWhitespace(line.charAt(to - 1))) {
            to--;
        }
        if (to - from <= maxLength) {
            return line.substring(from, to);
        }
        StringBuilder builder = new StringBuilder(maxLength + 2);
        if (matchEnd - from <= maxLength) {
            int clipEnd = from + maxLength;
            if (Character.isHighSurrogate(line.charAt(clipEnd - 1))) {
                clipEnd--;
            }
            return builder.append(line, from, clipEnd).append('…').toString();
        }
        int prefixLength = Math.max(0, (maxLength - matchEnd + matchStart) >> 1);
        int clipStart = Math.max(from, matchStart - prefixLength), clipEnd = Math.min(clipStart + maxLength, to);
        if (clipEnd - clipStart < maxLength) {
            clipStart = Math.max(from, clipEnd - maxLength);
        }
        if (Character.isLowSurrogate(line.charAt(clipStart))) {
            clipStart++;
        }
        if (Character.isHighSurrogate(line.charAt(clipEnd - 1))) {
            clipEnd--;
        }
        if (clipStart > from) {
            builder.append('…');
        }
        builder.append(line, clipStart, clipEnd);
        if (clipEnd < to) {
            builder.append('…');
        }
        return builder.toString();
    }
}
