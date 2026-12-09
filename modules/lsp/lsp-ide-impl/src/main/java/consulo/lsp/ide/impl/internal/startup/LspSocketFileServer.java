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
package consulo.lsp.ide.impl.internal.startup;

import consulo.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Listens for clients on socket files. Who may open the files may connect, so they belong into a directory of the user
 * alone. The process lives as long as it has a client: a while after the last one left, or when none came, it is done.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
public class LspSocketFileServer {
    /**
     * Talks to one client.
     */
    @FunctionalInterface
    public interface ClientHandler {
        /**
         * @param closer closes the connection, to be run when the client is gone or is to be let go
         */
        void connected(InputStream input, OutputStream output, Runnable closer);
    }

    private static final Logger LOG = Logger.getInstance(LspSocketFileServer.class);

    private static final long FIRST_CLIENT_SECONDS = 60;
    private static final long NEXT_CLIENT_SECONDS = 5;

    private final Runnable myExit;

    // guarded by this
    private int myClients;
    private long myConnections;

    /**
     * @param exit what ends the process
     */
    public LspSocketFileServer(Runnable exit) {
        myExit = exit;
        exitUnlessConnected(0, FIRST_CLIENT_SECONDS);
    }

    public void listen(Path file, ClientHandler handler) throws IOException {
        // left by a process which was killed
        Files.deleteIfExists(file);
        ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        server.bind(UnixDomainSocketAddress.of(file));
        file.toFile().deleteOnExit();

        Thread acceptor = new Thread(() -> accept(server, handler), "Clients of " + file.getFileName());
        acceptor.setDaemon(true);
        acceptor.start();
    }

    private void accept(ServerSocketChannel server, ClientHandler handler) {
        try (server) {
            while (true) {
                SocketChannel client = server.accept();
                synchronized (this) {
                    myClients++;
                    myConnections++;
                }
                AtomicBoolean closed = new AtomicBoolean();
                handler.connected(Channels.newInputStream(client), Channels.newOutputStream(client), () -> {
                    if (closed.compareAndSet(false, true)) {
                        disconnected(client);
                    }
                });
            }
        }
        catch (IOException e) {
            LOG.warn("No more clients are accepted", e);
        }
    }

    private void disconnected(SocketChannel client) {
        try {
            client.close();
        }
        catch (IOException e) {
            LOG.info(e);
        }

        long connections;
        synchronized (this) {
            if (--myClients > 0) {
                return;
            }
            connections = myConnections;
        }
        exitUnlessConnected(connections, NEXT_CLIENT_SECONDS);
    }

    /**
     * @param connections how many clients there have been so far: one more by then, and the process is needed
     */
    private void exitUnlessConnected(long connections, long seconds) {
        CompletableFuture.delayedExecutor(seconds, TimeUnit.SECONDS).execute(() -> {
            synchronized (this) {
                if (myConnections != connections) {
                    return;
                }
            }
            LOG.info("No client is connected");
            myExit.run();
        });
    }
}
