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
import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @author UNV
 * @since 2026-12-30
 */
public class SearchMatcherTest {
    @Test
    public void compilePlainText() {
        Pattern iPattern = SearchMatcher.compile("a.b[c", false, false);
        assertThat(iPattern).hasToString("\\Qa.b[c\\E");
        assertThat(iPattern.flags()).isEqualTo(Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

        Pattern sPattern = SearchMatcher.compile("a.b[c", false, true);
        assertThat(sPattern).hasToString("\\Qa.b[c\\E");
        assertThat(sPattern.flags()).isZero();
    }

    @Test
    public void compileRegex() {
        Pattern iPattern = SearchMatcher.compile("a.b", true, false);
        assertThat(iPattern).hasToString("a.b");
        assertThat(iPattern.flags()).isEqualTo(Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

        Pattern sPattern = SearchMatcher.compile("a.b", true, true);
        assertThat(sPattern).hasToString("a.b");
        assertThat(sPattern.flags()).isZero();
    }

    @Test
    public void compileInvalidRegex() {
        assertThatThrownBy(() -> SearchMatcher.compile("a[b", true, false))
            .isInstanceOf(McpToolException.class)
            .hasMessageStartingWith("Invalid regular expression: ");
    }

    @Test
    public void clippedFits() {
        assertThat(SearchMatcher.clipped("foo", 0, 3)).isEqualTo("foo");
        assertThat(SearchMatcher.clipped(" foo ", 1, 4)).isEqualTo("foo");
        assertThat(SearchMatcher.clipped(" foo ", 0, 5)).isEqualTo(" foo ");
    }

    @Test
    public void clippedEmptyMatch() {
        assertThat(SearchMatcher.clipped("foo", 0, 0)).isEqualTo("foo");
        assertThat(SearchMatcher.clipped(" foo ", 1, 1)).isEqualTo("foo");
        assertThat(SearchMatcher.clipped(" foo ", 0, 0)).isEqualTo(" foo");
    }

    @Test
    public void clippedMatchExactlyFits() {
        assertThat(SearchMatcher.clipped(" foobar ", 1, 4, 3)).isEqualTo("foo…");
        assertThat(SearchMatcher.clipped(" barfoo ", 4, 7, 3)).isEqualTo("…foo");
        assertThat(SearchMatcher.clipped(" barfoobar ", 4, 7, 3)).isEqualTo("…foo…");
    }

    @Test
    public void clippedMatchFits() {
        assertThat(SearchMatcher.clipped(" foobar ", 1, 4, 5)).isEqualTo("fooba…");
        assertThat(SearchMatcher.clipped(" barfoo ", 4, 7, 5)).isEqualTo("…arfoo");
        assertThat(SearchMatcher.clipped(" barfoobar ", 4, 7, 5)).isEqualTo("…rfoob…");
    }

    @Test
    public void clippedMatchDoesntFit() {
        assertThat(SearchMatcher.clipped(" foobar ", 1, 4, 2)).isEqualTo("fo…");
        assertThat(SearchMatcher.clipped(" barfoo ", 4, 7, 2)).isEqualTo("…fo…");
        assertThat(SearchMatcher.clipped(" barfoobar ", 4, 7, 2)).isEqualTo("…fo…");
    }

    @Test
    public void clippedDoesNotSplitSurrogatePair() {
        // the end cut would land between the two halves of the emoji
        assertThat(SearchMatcher.clipped("a\uD83D\uDE00bc", 0, 1, 2)).isEqualTo("a…");
        // the start cut would land between the two halves of the emoji
        assertThat(SearchMatcher.clipped("xx\uD83D\uDE00foo", 4, 7, 4)).isEqualTo("…foo");
    }
}
