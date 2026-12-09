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
package consulo.lsp.ide.impl.internal.ui;

import consulo.annotation.component.ExtensionImpl;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;

import java.util.concurrent.CompletableFuture;

/**
 * Closes a window of the client: a settings page applies what was changed there or drops it, any other window is
 * closed the way its cross closes it.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
@ExtensionImpl
public class LspUiCloseHandler implements LspMethodHandler<UiCloseParams> {
    @Override
    public String getMethod() {
        return "consulo/ui/close";
    }

    @Override
    public Class<UiCloseParams> getParamsClass() {
        return UiCloseParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, UiCloseParams params) {
        return LspUiWindows.of(context).close(params);
    }
}
