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
package consulo.lsp.server;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;

import java.util.concurrent.CompletableFuture;

/**
 * Answers a method of the protocol the server does not answer itself. A method of the protocol with a capability, such as
 * {@code textDocument/codeAction}, is announced through that capability; any other is conventionally one under the
 * {@code consulo/} prefix, and the client learns of it from the {@code experimental.consulo.methods} capability.
 * <p>
 * A failure of the returned future with {@link LspResponseException} answers the request with its code.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface LspMethodHandler<P> {
    String getMethod();

    /**
     * @return the class the parameters of the method are read into
     */
    Class<P> getParamsClass();

    CompletableFuture<?> handle(LspRequestContext context, P params);
}
