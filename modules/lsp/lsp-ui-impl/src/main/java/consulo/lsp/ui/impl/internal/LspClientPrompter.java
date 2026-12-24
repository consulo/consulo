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
package consulo.lsp.ui.impl.internal;

import consulo.ui.MessageSeverity;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The way a question reaches the user of the connected client.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public interface LspClientPrompter {
    /**
     * @param cancelAction the one of the actions which dismisses the question, or null when there is none
     * @return the chosen action, or null when the user dismissed the question
     */
    CompletableFuture<@Nullable String> showMessageRequest(
        MessageSeverity severity,
        String message,
        List<String> actions,
        @Nullable String cancelAction
    );

    /**
     * One row of a choice: a separator is a caption among the rows, it cannot be chosen.
     */
    record QuickPickItem(String label, @Nullable String description, @Nullable Image icon, boolean separator) {
    }

    /**
     * Asks to choose one of the rows, which the client filters as typed.
     *
     * @return the index of the chosen row, or null when the user dismissed the choice
     */
    CompletableFuture<@Nullable Integer> showQuickPick(@Nullable String title, List<QuickPickItem> items, int activeIndex);

    /**
     * Asks to choose files or folders with the open dialog of the client - the files of the machine of the client, which
     * is the machine of the server.
     *
     * @param defaultPath where the dialog starts, or null for where the client likes
     * @return the chosen paths, empty when the user dismissed the dialog
     */
    CompletableFuture<List<String>> showOpenDialog(
        @Nullable String title,
        boolean files,
        boolean folders,
        boolean many,
        @Nullable String defaultPath
    );

    /**
     * Shows a notification with buttons, which does not block the user: it stays until a button is clicked or it is
     * dismissed.
     *
     * @return the clicked button, or null when the notification was dismissed
     */
    CompletableFuture<@Nullable String> showNotification(MessageSeverity severity, String message, List<String> buttons);

    /**
     * Puts the window in an editor tab of the client, which draws its content and sends back what the user does.
     */
    void showWindow(LspWindow window);

    /**
     * The window was closed: its tab goes away.
     */
    void windowClosed(LspWindow window);

    /**
     * Tells the user something, without asking anything.
     */
    void showMessage(MessageSeverity severity, String message);
}
