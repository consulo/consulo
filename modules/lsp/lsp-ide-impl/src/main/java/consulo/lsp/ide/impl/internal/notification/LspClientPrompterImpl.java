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
package consulo.lsp.ide.impl.internal.notification;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import consulo.lsp.server.impl.internal.LspClient;
import consulo.lsp.server.impl.internal.protocol.MessageActionItem;
import consulo.lsp.server.impl.internal.protocol.ShowMessageParams;
import consulo.lsp.server.impl.internal.protocol.ShowMessageRequestParams;
import consulo.lsp.ui.impl.internal.LspClientPrompter;
import consulo.ui.MessageSeverity;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Asks and tells the user through the client, with the messages of the protocol.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
public final class LspClientPrompterImpl implements LspClientPrompter {
    private final LspClient myClient;

    public LspClientPrompterImpl(LspClient client) {
        myClient = client;
    }

    @Override
    public CompletableFuture<@Nullable String> showMessageRequest(MessageSeverity severity, String message, List<String> actions) {
        ShowMessageRequestParams params = new ShowMessageRequestParams();
        params.type = type(severity);
        params.message = message;
        for (String action : actions) {
            params.actions.add(new MessageActionItem(action));
        }
        return myClient.request("window/showMessageRequest", params).thenApply(LspClientPrompterImpl::chosenTitle);
    }

    @Override
    public void showMessage(MessageSeverity severity, String message) {
        ShowMessageParams params = new ShowMessageParams();
        params.type = type(severity);
        params.message = message;
        myClient.notify("window/showMessage", params);
    }

    private static @Nullable String chosenTitle(@Nullable JsonElement result) {
        if (result == null || !result.isJsonObject()) {
            return null;
        }
        JsonObject item = result.getAsJsonObject();
        return item.has("title") ? item.get("title").getAsString() : null;
    }

    private static int type(MessageSeverity severity) {
        return switch (severity) {
            case ERROR -> 1;
            case WARNING -> 2;
            default -> 3;
        };
    }
}
