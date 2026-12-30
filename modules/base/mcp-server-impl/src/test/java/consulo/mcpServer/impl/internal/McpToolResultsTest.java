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
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author UNV
 * @since 2026-12-30
 */
public class McpToolResultsTest {
    private static final int MAX_RESULT_LENGTH = 100_000;

    @Test
    public void clipShortText() {
        assertThat(McpToolResults.clip("one line")).isSameAs("one line");
        assertThat(McpToolResults.clip("")).isEmpty();
        String maxResult = "x".repeat(MAX_RESULT_LENGTH);
        assertThat(McpToolResults.clip(maxResult)).isSameAs(maxResult);
    }

    @Test
    public void clipLongText() {
        assertThat(McpToolResults.clip("x".repeat(MAX_RESULT_LENGTH + 5_000)))
            .isEqualTo("x".repeat(MAX_RESULT_LENGTH) + " [result truncated at 100000 characters]");
    }

    @Test
    public void clipDoesNotSplitSurrogatePair() {
        String text = "x".repeat(MAX_RESULT_LENGTH - 1) + "\uD83D\uDE00" + "y";
        assertThat(McpToolResults.clip(text))
            .isEqualTo("x".repeat(MAX_RESULT_LENGTH - 1) + " [result truncated at 99999 characters]");
    }

    @Test
    public void joinShortBlock() {
        assertThat(McpToolResults.join(McpToolCallResult.text("text"))).isEqualTo("text");

        assertThat(McpToolResults.join(McpToolCallResult.success())).isEqualTo("[success]");
    }

    @Test
    public void joinLongBlock() {
        assertThat(McpToolResults.join(McpToolCallResult.text("a".repeat(MAX_RESULT_LENGTH + 10))))
            .isEqualTo("a".repeat(MAX_RESULT_LENGTH) + " [result truncated at 100000 characters]");

        assertThat(McpToolResults.join(McpToolCallResult.error("boom".repeat(MAX_RESULT_LENGTH / 2))))
            .isEqualTo("boom".repeat(MAX_RESULT_LENGTH / 4) + " [result truncated at 100000 characters]");
    }
}
