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

import consulo.ui.DialogCancelledException;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.Window;
import consulo.ui.impl.BaseMessageBoxBuilder;
import consulo.ui.util.TextWithMnemonic;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * A message box asked through the connected client: its buttons become the actions of the question. With no client
 * to ask, or when the user dismisses it, the box answers as if it was closed.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspMessageBoxBuilder<V> extends BaseMessageBoxBuilder<V> {
    @Override
    public MessageBoxBuilder<V> id(String id) {
        return this;
    }

    @Override
    public CompletableFuture<V> showAsync(@Nullable Window owner) {
        prepare();

        V remembered = rememberedValue();
        if (remembered != null) {
            return CompletableFuture.completedFuture(remembered);
        }

        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        if (prompter == null) {
            return closed();
        }

        List<String> actions = new ArrayList<>(myButtons.size());
        String cancelAction = null;
        for (ButtonImpl<V> button : myButtons) {
            String title = title(button);
            actions.add(title);
            if (cancelAction == null && button.myRole == MessageButtonRole.CANCEL) {
                cancelAction = title;
            }
        }

        String detail = myDetail.get();
        String message = detail.isEmpty() ? myText.get() : myText.get() + "\n\n" + detail;

        return prompter.showMessageRequest(mySeverity, message, actions, cancelAction).thenCompose(action -> {
            if (action != null) {
                for (ButtonImpl<V> button : myButtons) {
                    if (action.equals(title(button))) {
                        V value = button.myValue.get();
                        storeRemembered(button, false, value);
                        return CompletableFuture.completedFuture(value);
                    }
                }
            }
            return closed();
        });
    }

    /**
     * The text of the button without its mnemonic: the client has no mnemonics.
     */
    private static String title(ButtonImpl<?> button) {
        return TextWithMnemonic.parse(button.label().get()).getText();
    }

    private CompletableFuture<V> closed() {
        Supplier<V> exitValue = myExitValue;
        if (exitValue != null) {
            return CompletableFuture.completedFuture(exitValue.get());
        }

        for (ButtonImpl<V> button : myButtons) {
            if (button.myExit || button.myRole == MessageButtonRole.CANCEL || button.myRole == MessageButtonRole.CLOSE) {
                return CompletableFuture.completedFuture(button.myValue.get());
            }
        }
        return CompletableFuture.failedFuture(new DialogCancelledException());
    }
}
