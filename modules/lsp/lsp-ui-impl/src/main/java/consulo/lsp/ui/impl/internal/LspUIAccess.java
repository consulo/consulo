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

import consulo.headless.ui.impl.HeadlessUIAccessBase;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicReference;

/**
 * The UI thread of the language server process, and the place the connected client is reachable for questions.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspUIAccess extends HeadlessUIAccessBase {
    public static final LspUIAccess INSTANCE = new LspUIAccess();

    private final AtomicReference<@Nullable LspClientPrompter> myPrompter = new AtomicReference<>();

    private LspUIAccess() {
        super("LSP UI Thread");
    }

    public void installPrompter(LspClientPrompter prompter) {
        myPrompter.set(prompter);
    }

    public void removePrompter(LspClientPrompter prompter) {
        myPrompter.compareAndSet(prompter, null);
    }

    public @Nullable LspClientPrompter getPrompter() {
        return myPrompter.get();
    }
}
