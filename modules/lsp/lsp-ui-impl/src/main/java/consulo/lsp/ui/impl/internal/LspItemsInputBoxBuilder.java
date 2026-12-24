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

import consulo.ui.ComboBox;
import consulo.ui.DialogCancelledException;
import consulo.ui.Window;
import consulo.ui.impl.BaseInputBoxBuilder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * A choice among items, asked through the client: every item is a button of the question, labelled as the item
 * prints itself.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
public class LspItemsInputBoxBuilder<V> extends BaseInputBoxBuilder<V, ComboBox<V>> {
    private final List<V> myItems;

    public LspItemsInputBoxBuilder(Collection<? extends V> items) {
        myItems = new ArrayList<>(items);
    }

    @Override
    public CompletableFuture<V> showAsync(@Nullable Window owner) {
        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        if (prompter == null || myItems.isEmpty()) {
            return CompletableFuture.failedFuture(new DialogCancelledException());
        }

        List<String> labels = new ArrayList<>(myItems.size());
        for (V item : myItems) {
            labels.add(String.valueOf(item));
        }

        String title = myTitle.get();
        String text = myText.get();
        String message = title.isEmpty() ? text : text.isEmpty() ? title : title + "\n\n" + text;

        return prompter.showMessageRequest(mySeverity, message, labels, null).thenCompose(chosen -> {
            int index = chosen == null ? -1 : labels.indexOf(chosen);
            if (index < 0) {
                return CompletableFuture.failedFuture(new DialogCancelledException());
            }
            return CompletableFuture.completedFuture(myItems.get(index));
        });
    }
}
