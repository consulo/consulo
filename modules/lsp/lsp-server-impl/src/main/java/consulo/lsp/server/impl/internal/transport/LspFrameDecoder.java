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

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.CorruptedFrameException;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Splits the byte stream into messages: a block of headers ended by an empty line, then exactly
 * {@code Content-Length} bytes of UTF-8 JSON.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspFrameDecoder extends ByteToMessageDecoder {
    private static final int HEADER_END_LENGTH = 4;
    private int myContentLength = LspFrames.NO_LENGTH;

    @Override
    protected void decode(ChannelHandlerContext context, ByteBuf in, List<Object> out) {
        while (true) {
            if (myContentLength == LspFrames.NO_LENGTH) {
                int headerEnd = findHeaderEnd(in);
                if (headerEnd < 0) {
                    return;
                }

                String headers = in.toString(in.readerIndex(), headerEnd - in.readerIndex(), StandardCharsets.US_ASCII);
                in.readerIndex(headerEnd + HEADER_END_LENGTH);
                myContentLength = LspFrames.parseContentLength(headers);
                if (myContentLength == LspFrames.NO_LENGTH) {
                    throw new CorruptedFrameException("Missing or invalid Content-Length: " + headers);
                }
            }

            if (in.readableBytes() < myContentLength) {
                return;
            }

            out.add(in.readCharSequence(myContentLength, StandardCharsets.UTF_8).toString());
            myContentLength = LspFrames.NO_LENGTH;
        }
    }

    private static int findHeaderEnd(ByteBuf in) {
        int last = in.writerIndex() - HEADER_END_LENGTH;
        for (int i = in.readerIndex(); i <= last; i++) {
            if (in.getByte(i) == '\r' && in.getByte(i + 1) == '\n' && in.getByte(i + 2) == '\r' && in.getByte(i + 3) == '\n') {
                return i;
            }
        }
        return -1;
    }
}
