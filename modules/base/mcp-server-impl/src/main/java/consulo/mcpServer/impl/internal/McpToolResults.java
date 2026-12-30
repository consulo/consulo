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
package consulo.mcpServer.impl.internal;

import consulo.mcp.tool.McpToolCallResult;

/**
 * The last guard of a tool result on its way to the caller. A toolset which forgets to bound its own output - a
 * search over minified sources, a dump of a large file - must not be able to fill the whole context window of the
 * agent asking, whatever its limit says.
 *
 * @author UNV
 * @since 2026-08-04
 */
public final class McpToolResults {
    /**
     * Characters a single result block may carry - far below a context window of any client,
     * while leaving room for the results of several calls in one turn.
     */
    private static final int MAX_RESULT_LENGTH = 100_000;

    private McpToolResults() {
    }

    /**
     * Keeps the text within the bound, marking the cut - the caller then knows the result is not the whole truth.
     */
    public static String clip(String text) {
        if (text.length() <= MAX_RESULT_LENGTH) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(MAX_RESULT_LENGTH - 1)) ? MAX_RESULT_LENGTH - 1 : MAX_RESULT_LENGTH;
        return text.substring(0, end) + " [result truncated at " + end + " characters]";
    }

    /**
     * Bounds every block of a result on its own, so no single block can hand more than {@link #MAX_RESULT_LENGTH} characters to a client.
     */
    public static String join(McpToolCallResult result) {
        StringBuilder builder = new StringBuilder();
        for (String block : result.getContent()) {
            if (!builder.isEmpty()) {
                builder.append('\n');
            }
            builder.append(clip(block));
        }
        return builder.toString();
    }
}
