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

import consulo.application.Application;
import consulo.logging.Logger;
import consulo.lsp.server.impl.internal.LspFrontendServices;
import consulo.lsp.server.impl.internal.LspServerOptions;
import consulo.lsp.server.impl.internal.LspSession;
import consulo.ui.UIAccess;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One client talking over a pair of streams: the standard ones of the process, the way a client which starts the server
 * itself talks to it, or the ones of a connection. The streams belong to the protocol alone: whatever else the process
 * prints must not go to them.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspStreamServer {
    private static final Logger LOG = Logger.getInstance(LspStreamServer.class);

    private final Application myApplication;
    private final UIAccess myUIAccess;
    private final LspFrontendServices myFrontendServices;
    private final LspServerOptions myOptions;
    private final InputStream myInput;
    private final OutputStream myOutput;
    private final Runnable myExit;
    private final AtomicBoolean myClosed = new AtomicBoolean();

    /**
     * @param exit told once when the client says exit, or its end of the input is closed
     */
    public LspStreamServer(
        Application application,
        UIAccess uiAccess,
        LspFrontendServices frontendServices,
        LspServerOptions options,
        InputStream input,
        OutputStream output,
        Runnable exit
    ) {
        myApplication = application;
        myUIAccess = uiAccess;
        myFrontendServices = frontendServices;
        myOptions = options;
        myInput = input;
        myOutput = output;
        myExit = exit;
    }

    public void start() {
        LspSession session = new LspSession(myApplication, myUIAccess, myFrontendServices, myOptions, this::write, this::close);

        Thread reader = new Thread(() -> read(session), "LSP stream reader");
        reader.start();
    }

    private void read(LspSession session) {
        try {
            while (true) {
                String message = readMessage();
                session.handle(message);
            }
        }
        catch (EOFException e) {
            LOG.info("LSP client closed the input");
        }
        catch (IOException e) {
            LOG.warn("LSP input failed", e);
        }
        finally {
            session.dispose();
            close();
        }
    }

    private String readMessage() throws IOException {
        ByteArrayOutputStream headers = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int next = myInput.read();
            if (next < 0) {
                throw new EOFException();
            }

            headers.write(next);
            matched = next == (matched % 2 == 0 ? '\r' : '\n') ? matched + 1 : next == '\r' ? 1 : 0;
        }

        String headerText = headers.toString(StandardCharsets.US_ASCII);
        int length = LspFrames.parseContentLength(headerText.substring(0, headerText.length() - 4));
        if (length == LspFrames.NO_LENGTH) {
            throw new IOException("Missing or invalid Content-Length: " + headerText);
        }

        byte[] content = myInput.readNBytes(length);
        if (content.length < length) {
            throw new EOFException();
        }
        return new String(content, StandardCharsets.UTF_8);
    }

    private synchronized void write(String message) {
        byte[] content = message.getBytes(StandardCharsets.UTF_8);
        try {
            myOutput.write(LspFrames.header(content.length));
            myOutput.write(content);
            myOutput.flush();
        }
        catch (IOException e) {
            LOG.warn("LSP output failed", e);
        }
    }

    private void close() {
        if (myClosed.compareAndSet(false, true)) {
            myExit.run();
        }
    }
}
