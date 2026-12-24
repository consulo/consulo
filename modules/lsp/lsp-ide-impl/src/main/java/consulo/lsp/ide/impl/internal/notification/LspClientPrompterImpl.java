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
import consulo.lsp.ide.impl.internal.ui.LspUiWindows;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.LspSession;
import consulo.lsp.server.impl.internal.protocol.MessageActionItem;
import consulo.lsp.server.impl.internal.protocol.ShowMessageParams;
import consulo.lsp.server.impl.internal.protocol.ShowMessageRequestParams;
import consulo.lsp.ui.impl.internal.LspClientPrompter;
import consulo.lsp.ui.impl.internal.LspWindow;
import consulo.ui.MessageSeverity;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Asks and tells the user through the client, with the messages of the protocol.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
public final class LspClientPrompterImpl implements LspClientPrompter {
    private final LspSession myClient;
    private final LspImageExporter myImageExporter;

    public LspClientPrompterImpl(LspSession client, LspImageExporter imageExporter) {
        myClient = client;
        myImageExporter = imageExporter;
    }

    @Override
    public CompletableFuture<@Nullable String> showMessageRequest(
        MessageSeverity severity,
        String message,
        List<String> actions,
        @Nullable String cancelAction
    ) {
        ShowMessageRequestParams params = new ShowMessageRequestParams();
        params.type = type(severity);
        params.message = message;
        for (String action : actions) {
            MessageActionItem item = new MessageActionItem(action);
            if (action.equals(cancelAction)) {
                item.cancel = true;
            }
            params.actions.add(item);
        }
        return myClient.request("window/showMessageRequest", params).thenApply(LspClientPrompterImpl::chosenTitle);
    }

    /**
     * {@code consulo/notification}: unlike {@code window/showMessageRequest}, which asks and waits for the answer, the
     * client shows it the way it shows its own notifications.
     */
    @Override
    public CompletableFuture<@Nullable String> showNotification(MessageSeverity severity, String message, List<String> buttons) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("type", type(severity));
        params.put("message", message);
        params.put("buttons", buttons);
        return myClient.request("consulo/notification", params).thenApply(result ->
            result == null || !result.isJsonPrimitive() ? null : result.getAsString()
        );
    }

    /**
     * {@code consulo/quickPick}: the client offers the rows to filter and choose from, and answers the index of the
     * chosen one, null when dismissed.
     */
    @Override
    public CompletableFuture<@Nullable Integer> showQuickPick(@Nullable String title, List<QuickPickItem> items, int activeIndex) {
        List<Map<String, Object>> rows = new ArrayList<>(items.size());
        for (QuickPickItem item : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", item.label());
            if (item.description() != null) {
                row.put("description", item.description());
            }
            Image icon = item.icon();
            String key = icon == null ? null : myImageExporter.toKey(icon);
            if (key != null) {
                row.put("icon", key);
            }
            if (item.separator()) {
                row.put("separator", true);
            }
            rows.add(row);
        }

        Map<String, Object> params = new LinkedHashMap<>();
        if (title != null && !title.isBlank()) {
            params.put("title", title);
        }
        params.put("items", rows);
        params.put("activeIndex", activeIndex);
        return myClient.request("consulo/quickPick", params).thenApply(result ->
            result == null || !result.isJsonPrimitive() ? null : result.getAsInt()
        );
    }

    @Override
    public CompletableFuture<List<String>> showOpenDialog(
        @Nullable String title,
        boolean files,
        boolean folders,
        boolean many,
        @Nullable String defaultPath
    ) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (title != null && !title.isBlank()) {
            params.put("title", title);
        }
        params.put("canSelectFiles", files);
        params.put("canSelectFolders", folders);
        params.put("canSelectMany", many);
        if (defaultPath != null) {
            params.put("defaultPath", defaultPath);
        }
        return myClient.request("consulo/openDialog", params).thenApply(result -> {
            List<String> paths = new ArrayList<>();
            if (result != null && result.isJsonArray()) {
                for (JsonElement element : result.getAsJsonArray()) {
                    if (element.isJsonPrimitive()) {
                        paths.add(element.getAsString());
                    }
                }
            }
            return paths;
        });
    }

    @Override
    public void showWindow(LspWindow window) {
        LspUiWindows.of(myClient).show(window);
    }

    @Override
    public void windowClosed(LspWindow window) {
        LspUiWindows.of(myClient).closed(window);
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
