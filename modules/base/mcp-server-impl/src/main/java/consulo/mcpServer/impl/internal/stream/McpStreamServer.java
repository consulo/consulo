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
package consulo.mcpServer.impl.internal.stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import consulo.application.json.JsonService;
import consulo.logging.Logger;
import consulo.mcp.protocol.model.McpProtocol;
import consulo.mcpServer.impl.internal.McpDispatcher;
import consulo.mcpServer.impl.internal.McpMessages;
import consulo.mcpServer.impl.internal.McpPrincipal;
import consulo.mcpServer.impl.internal.McpSession;
import consulo.util.jsonRpc.JsonRpcErrorCodes;
import consulo.util.jsonRpc.JsonRpcRequest;
import consulo.util.jsonRpc.JsonRpcResponse;
import org.jspecify.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * One client talking over a pair of streams, a message on each line. The one who started the server handed the streams
 * over, so the client is trusted without a token, and it asks the user itself before it calls a tool.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
public class McpStreamServer {
    private static final Logger LOG = Logger.getInstance(McpStreamServer.class);

    private final McpDispatcher myDispatcher;
    private final @Nullable Set<String> myTools;
    private final Supplier<CompletableFuture<?>> myBeforeCall;
    private final InputStream myInput;
    private final OutputStream myOutput;
    private final Runnable myExit;
    private final AtomicBoolean myClosed = new AtomicBoolean();

    private @Nullable McpSession mySession;

    /**
     * @param tools      the names of the tools the client is offered, or null for all of them
     * @param beforeCall what a call of a tool waits for
     * @param exit       told once when the client is gone
     */
    public McpStreamServer(
        McpDispatcher dispatcher,
        @Nullable Set<String> tools,
        Supplier<CompletableFuture<?>> beforeCall,
        InputStream input,
        OutputStream output,
        Runnable exit
    ) {
        myDispatcher = dispatcher;
        myTools = tools;
        myBeforeCall = beforeCall;
        myInput = input;
        myOutput = output;
        myExit = exit;
    }

    public void start() {
        Thread reader = new Thread(this::read, "MCP stream reader");
        reader.setDaemon(true);
        reader.start();
    }

    private void read() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(myInput, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    handle(line);
                }
            }
        }
        catch (IOException e) {
            LOG.info("MCP input failed", e);
        }
        finally {
            if (myClosed.compareAndSet(false, true)) {
                myExit.run();
            }
        }
    }

    private void handle(String message) {
        JsonRpcRequest request;
        try {
            JsonElement element = JsonParser.parseString(message);
            request = element.isJsonObject() ? JsonService.getInstance().fromJson(element.toString(), JsonRpcRequest.class) : null;
        }
        catch (RuntimeException e) {
            send(JsonRpcResponse.error(null, JsonRpcErrorCodes.PARSE_ERROR, "Malformed JSON: " + e.getMessage()));
            return;
        }
        if (request == null) {
            send(JsonRpcResponse.error(null, JsonRpcErrorCodes.INVALID_REQUEST, "A JSON-RPC request must be an object"));
            return;
        }
        if (request.method == null) {
            // an answer: the server asks this client nothing
            return;
        }

        JsonElement id = request.id;
        if (McpProtocol.METHOD_INITIALIZE.equals(request.method)) {
            mySession = myDispatcher.openSession(request, McpPrincipal.LAUNCHER, null, myTools);
        }
        else if (mySession == null && !request.isNotification()) {
            send(JsonRpcResponse.error(id, JsonRpcErrorCodes.INVALID_REQUEST, "The session is not initialized"));
            return;
        }

        McpSession session = mySession;
        CompletableFuture<?> ready = McpProtocol.METHOD_TOOLS_CALL.equals(request.method)
            ? myBeforeCall.get()
            : CompletableFuture.completedFuture(null);
        ready.thenCompose(ignored -> myDispatcher.dispatch(request, session, null)).whenComplete((response, error) -> {
            if (error != null) {
                LOG.error("MCP request has failed", error);
                send(JsonRpcResponse.error(id, JsonRpcErrorCodes.INTERNAL_ERROR, String.valueOf(error.getMessage())));
            }
            else if (response != null) {
                send(response);
            }
        });
    }

    private void send(JsonRpcResponse response) {
        // a message has no line break in it: the tree is printed on one line, and JSON escapes the breaks of its strings
        byte[] line = (McpMessages.toTree(response) + "\n").getBytes(StandardCharsets.UTF_8);
        synchronized (myOutput) {
            try {
                myOutput.write(line);
                myOutput.flush();
            }
            catch (IOException e) {
                LOG.info("MCP output failed", e);
            }
        }
    }
}
