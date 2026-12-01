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
package consulo.lsp.server.impl.internal.transport;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The framing of the base protocol: a header part ended by an empty line, of which only the length of the content is
 * read, then the content as UTF-8.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class LspFrames {
    public static final int NO_LENGTH = -1;

    private static final String CONTENT_LENGTH = "content-length";

    /**
     * @return the length of the content the headers announce, {@link #NO_LENGTH} when it is missing or not a number
     */
    public static int parseContentLength(String headers) {
        for (String header : headers.split("\r\n")) {
            int separator = header.indexOf(':');
            if (separator < 0) {
                continue;
            }

            if (CONTENT_LENGTH.equals(header.substring(0, separator).trim().toLowerCase(Locale.ROOT))) {
                try {
                    return Integer.parseInt(header.substring(separator + 1).trim());
                }
                catch (NumberFormatException e) {
                    return NO_LENGTH;
                }
            }
        }
        return NO_LENGTH;
    }

    public static byte[] header(int contentLength) {
        return ("Content-Length: " + contentLength + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
    }

    private LspFrames() {
    }
}
