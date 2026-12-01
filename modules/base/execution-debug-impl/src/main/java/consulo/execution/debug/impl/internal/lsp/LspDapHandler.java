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
package consulo.execution.debug.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;

import java.util.concurrent.CompletableFuture;

/**
 * Answers the requests of the Debug Adapter Protocol the client sends for its debug sessions: the debugger of Consulo
 * debugs, the client shows it.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
@ExtensionImpl
public class LspDapHandler implements LspMethodHandler<DapParams> {
    @Override
    public String getMethod() {
        return "consulo/dap";
    }

    @Override
    public Class<DapParams> getParamsClass() {
        return DapParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, DapParams params) {
        return LspDapSessions.of(context).get(params.session).handle(params.command, params.arguments);
    }
}
