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
package consulo.lsp.test;

import consulo.lsp.server.LspTextDiff;
import consulo.lsp.server.protocol.Position;
import consulo.lsp.server.protocol.Range;
import consulo.lsp.server.protocol.TextEdit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the server pushes is one edit for each place a text changed in, so that the user can keep each of them apart.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspTextDiffTest {
    @Test
    public void eachChangedLineIsAnEditOfItsOwn() {
        List<TextEdit> edits = LspTextDiff.edits(
            "// keep name\nlet name = 5;\nlet other = 1;\nuse(name);\n",
            "// keep _name\nlet _name = 5;\nlet other = 1;\nuse(_name);\n"
        );

        assertThat(edits).extracting(edit -> edit.range).usingRecursiveFieldByFieldElementComparator().containsExactly(
            range(0, 8, 0, 8),
            range(1, 4, 1, 4),
            range(3, 4, 3, 4)
        );
        assertThat(edits).extracting(edit -> edit.newText).containsOnly("_");
    }

    @Test
    public void linesAddedOrRemovedAreOneEditWithTheirNeighbours() {
        List<TextEdit> edits = LspTextDiff.edits("a\nb\nc", "a\nx\ny\nc");

        assertThat(edits).hasSize(1);
        assertThat(edits.get(0).range).usingRecursiveComparison().isEqualTo(range(1, 0, 1, 1));
        assertThat(edits.get(0).newText).isEqualTo("x\ny");
    }

    @Test
    public void theLastLineWithoutASeparatorIsEdited() {
        List<TextEdit> edits = LspTextDiff.edits("a\nb", "a\nbc");

        assertThat(edits).hasSize(1);
        assertThat(edits.get(0).range).usingRecursiveComparison().isEqualTo(range(1, 1, 1, 1));
        assertThat(edits.get(0).newText).isEqualTo("c");
    }

    @Test
    public void equalTextsHaveNoEdits() {
        assertThat(LspTextDiff.edits("same\n", "same\n")).isEmpty();
    }

    private static Range range(int startLine, int startCharacter, int endLine, int endCharacter) {
        Range range = new Range();
        range.start = new Position(startLine, startCharacter);
        range.end = new Position(endLine, endCharacter);
        return range;
    }
}
