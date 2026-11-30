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

import consulo.document.Document;
import consulo.lsp.server.protocol.Position;

/**
 * Converts between protocol positions and document offsets. A position counts UTF-16 code units, as a document does,
 * and one past the end of a line or of the document is clamped, as the protocol requires.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspPositions {
    public static int toOffset(Document document, Position position) {
        int lineCount = document.getLineCount();
        if (lineCount == 0 || position.line < 0) {
            return 0;
        }

        if (position.line >= lineCount) {
            return document.getTextLength();
        }

        int lineStart = document.getLineStartOffset(position.line);
        int lineEnd = document.getLineEndOffset(position.line);
        return Math.min(lineStart + Math.max(position.character, 0), lineEnd);
    }

    public static Position toPosition(Document document, int offset) {
        int line = document.getLineNumber(offset);
        return new Position(line, offset - document.getLineStartOffset(line));
    }

    /**
     * @param text a text with {@code \n} as its only line separator
     */
    public static int toOffset(CharSequence text, Position position) {
        if (position.line < 0) {
            return 0;
        }

        int lineStart = 0;
        for (int line = 0; line < position.line; line++) {
            int separator = indexOf(text, '\n', lineStart);
            if (separator < 0) {
                return text.length();
            }
            lineStart = separator + 1;
        }

        int lineEnd = indexOf(text, '\n', lineStart);
        if (lineEnd < 0) {
            lineEnd = text.length();
        }
        return Math.min(lineStart + Math.max(position.character, 0), lineEnd);
    }

    /**
     * @param text a text with {@code \n} as its only line separator
     */
    public static Position toPosition(CharSequence text, int offset) {
        int line = 0;
        int lineStart = 0;
        for (int i = 0; i < offset && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
                lineStart = i + 1;
            }
        }
        return new Position(line, offset - lineStart);
    }

    private static int indexOf(CharSequence text, char c, int from) {
        for (int i = from; i < text.length(); i++) {
            if (text.charAt(i) == c) {
                return i;
            }
        }
        return -1;
    }

    private LspPositions() {
    }
}
