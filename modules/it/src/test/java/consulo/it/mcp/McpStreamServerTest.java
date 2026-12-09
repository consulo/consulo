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
package consulo.it.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import consulo.application.Application;
import consulo.it.HeadlessApplicationExtension;
import consulo.mcpServer.impl.internal.McpDispatcher;
import consulo.mcpServer.impl.internal.stream.McpStreamServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
@ExtendWith(HeadlessApplicationExtension.class)
public class McpStreamServerTest {
    private static final String INITIALIZE = """
        {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{}}}""";

    @Test
    public void offersOnlyTheNamedToolsAndWaitsBeforeACall(Application application) throws Exception {
        CompletableFuture<Boolean> ready = new CompletableFuture<>();
        CompletableFuture<Boolean> gone = new CompletableFuture<>();
        PipedInputStream input = new PipedInputStream();
        PipedOutputStream client = new PipedOutputStream(input);
        PipedInputStream answers = new PipedInputStream(1 << 16);

        new McpStreamServer(
            application.getInstance(McpDispatcher.class),
            Set.of("it_echo"),
            () -> ready,
            input,
            new PipedOutputStream(answers),
            () -> gone.complete(Boolean.TRUE)
        ).start();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(answers, StandardCharsets.UTF_8))) {
            send(client, """
                {"jsonrpc":"2.0","id":0,"method":"tools/list"}""");
            assertThat(read(reader).has("error")).as("nothing is answered before initialize").isTrue();

            send(client, INITIALIZE);
            assertThat(read(reader).getAsJsonObject("result").get("protocolVersion").getAsString()).isEqualTo("2025-03-26");
            send(client, """
                {"jsonrpc":"2.0","method":"notifications/initialized"}""");

            send(client, """
                {"jsonrpc":"2.0","id":2,"method":"tools/list"}""");
            List<String> names = new ArrayList<>();
            for (JsonElement tool : read(reader).getAsJsonObject("result").getAsJsonArray("tools")) {
                names.add(tool.getAsJsonObject().get("name").getAsString());
            }
            assertThat(names).containsExactly("it_echo");

            send(client, """
                {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"it_echo","arguments":{"text":"two\\nlines"}}}""");
            send(client, """
                {"jsonrpc":"2.0","id":4,"method":"ping"}""");
            assertThat(read(reader).get("id").getAsInt()).as("the call waits, what follows does not").isEqualTo(4);

            ready.complete(Boolean.TRUE);
            JsonObject called = read(reader);
            assertThat(called.get("id").getAsInt()).isEqualTo(3);
            assertThat(called.toString()).contains("two\\nlines");

            client.close();
            assertThat(gone.get(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private static void send(PipedOutputStream client, String message) throws IOException {
        client.write((message + "\n").getBytes(StandardCharsets.UTF_8));
        client.flush();
    }

    private static JsonObject read(BufferedReader reader) throws IOException {
        return JsonParser.parseString(reader.readLine()).getAsJsonObject();
    }
}
