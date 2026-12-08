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
package consulo.lsp.server;

import consulo.application.util.diff.Diff;
import consulo.application.util.diff.FilesTooBigForDiffException;
import consulo.document.Document;
import consulo.lsp.server.protocol.Range;
import consulo.lsp.server.protocol.TextEdit;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The one region two texts differ in: what is before it and what is after it are the same in both.
 *
 * @param start     where the region starts, the same in both texts
 * @param oldEnd    where the region ends in the old text
 * @param newEnd    where the region ends in the new text
 * @param oldText   the old text
 * @param newText   the new text
 * @author VISTALL
 * @since 2026-11-30
 */
public record LspTextDiff(int start, int oldEnd, int newEnd, String oldText, String newText) {
    /**
     * @return the region the texts differ in, or null when they are the same
     */
    public static @Nullable LspTextDiff of(String oldText, String newText) {
        if (oldText.equals(newText)) {
            return null;
        }

        int prefix = 0;
        int limit = Math.min(oldText.length(), newText.length());
        while (prefix < limit && oldText.charAt(prefix) == newText.charAt(prefix)) {
            prefix++;
        }

        int suffix = 0;
        while (suffix < limit - prefix
            && oldText.charAt(oldText.length() - 1 - suffix) == newText.charAt(newText.length() - 1 - suffix)) {
            suffix++;
        }

        return new LspTextDiff(prefix, oldText.length() - suffix, newText.length() - suffix, oldText, newText);
    }

    /**
     * The edits turning the old text into the new one, one for each place they differ in, so that changes far apart stay
     * apart. Both texts have {@code \n} as their only line separator.
     */
    public static List<TextEdit> edits(String oldText, String newText) {
        if (oldText.equals(newText)) {
            return List.of();
        }

        String[] oldLines = oldText.split("\n", -1);
        String[] newLines = newText.split("\n", -1);
        Diff.Change change;
        try {
            change = Diff.buildChanges(oldLines, newLines);
        }
        catch (FilesTooBigForDiffException e) {
            LspTextDiff diff = of(oldText, newText);
            return diff == null ? List.of() : List.of(diff.toEdit());
        }

        int[] oldStarts = lineStarts(oldLines, oldText);
        int[] newStarts = lineStarts(newLines, newText);
        List<TextEdit> result = new ArrayList<>();
        for (; change != null; change = change.link) {
            // lines changed one for one, a name renamed on each, are edits of their own
            if (change.deleted == change.inserted) {
                for (int i = 0; i < change.deleted; i++) {
                    addEdit(result, oldText, newText, oldStarts, newStarts, change.line0 + i, 1, change.line1 + i, 1);
                }
            }
            else {
                addEdit(result, oldText, newText, oldStarts, newStarts, change.line0, change.deleted, change.line1, change.inserted);
            }
        }
        return result;
    }

    private static void addEdit(
        List<TextEdit> result,
        String oldText,
        String newText,
        int[] oldStarts,
        int[] newStarts,
        int oldLine,
        int oldLines,
        int newLine,
        int newLines
    ) {
        int oldStart = oldStarts[oldLine];
        int newStart = newStarts[newLine];
        // lines added after the last one, or removed from there, go with the separator before them: the last line has none
        if (oldLines == 0 && oldLine > 0 && oldStart == oldText.length() && newLine + newLines == newStarts.length - 1) {
            newStart--;
        }
        else if (newLines == 0 && newLine > 0 && newStart == newText.length() && oldLine + oldLines == oldStarts.length - 1) {
            oldStart--;
        }
        LspTextDiff diff = of(
            oldText.substring(oldStart, oldStarts[oldLine + oldLines]),
            newText.substring(newStart, newStarts[newLine + newLines])
        );
        if (diff == null) {
            return;
        }
        Range range = new Range();
        range.start = LspPositions.toPosition(oldText, oldStart + diff.start());
        range.end = LspPositions.toPosition(oldText, oldStart + diff.oldEnd());
        result.add(new TextEdit(range, diff.newFragment()));
    }

    /**
     * @return where each line starts, and past the last one the length of the text
     */
    private static int[] lineStarts(String[] lines, String text) {
        int[] starts = new int[lines.length + 1];
        int offset = 0;
        for (int i = 0; i < lines.length; i++) {
            starts[i] = offset;
            offset += lines[i].length() + 1;
        }
        starts[lines.length] = text.length();
        return starts;
    }

    /**
     * @return what the region holds in the old text
     */
    public String oldFragment() {
        return oldText.substring(start, oldEnd);
    }

    /**
     * @return what the region holds in the new text
     */
    public String newFragment() {
        return newText.substring(start, newEnd);
    }

    /**
     * @param document what holds the old text
     * @return the edit turning the old text into the new one
     */
    public TextEdit toEdit(Document document) {
        Range range = new Range();
        range.start = LspPositions.toPosition(document, start);
        range.end = LspPositions.toPosition(document, oldEnd);
        return new TextEdit(range, newFragment());
    }

    /**
     * @return the edit turning the old text into the new one, both with {@code \n} as their only line separator
     */
    public TextEdit toEdit() {
        Range range = new Range();
        range.start = LspPositions.toPosition(oldText, start);
        range.end = LspPositions.toPosition(oldText, oldEnd);
        return new TextEdit(range, newFragment());
    }
}
