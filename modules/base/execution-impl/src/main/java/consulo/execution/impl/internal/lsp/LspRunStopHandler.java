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
package consulo.execution.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;

import java.util.concurrent.CompletableFuture;

/**
 * Stops a process the client started.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl
public class LspRunStopHandler implements LspMethodHandler<RunStopParams> {
    @Override
    public String getMethod() {
        return "consulo/run/stop";
    }

    @Override
    public Class<RunStopParams> getParamsClass() {
        return RunStopParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, RunStopParams params) {
        return LspRuns.of(context).stop(params);
    }
}
