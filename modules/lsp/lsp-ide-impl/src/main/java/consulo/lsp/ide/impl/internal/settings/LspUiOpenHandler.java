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
package consulo.lsp.ide.impl.internal.settings;

import consulo.annotation.component.ExtensionImpl;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;

import java.util.concurrent.CompletableFuture;

/**
 * Opens a settings page - the application configurable of the id - in the client.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
@ExtensionImpl
public class LspUiOpenHandler implements LspMethodHandler<UiOpenParams> {
    @Override
    public String getMethod() {
        return "consulo/ui/open";
    }

    @Override
    public Class<UiOpenParams> getParamsClass() {
        return UiOpenParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, UiOpenParams params) {
        String page = params.page;
        if (page == null) {
            return CompletableFuture.completedFuture(null);
        }
        return LspUiWindows.of(context).open(page);
    }
}
