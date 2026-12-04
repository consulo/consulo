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
     * @return the chosen action, or null when the user dismissed the question
     */
    CompletableFuture<@Nullable String> showMessageRequest(MessageSeverity severity, String message, List<String> actions);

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
     * Tells the user something, without asking anything.
     */
    void showMessage(MessageSeverity severity, String message);
}
