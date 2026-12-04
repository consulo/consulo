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
import consulo.annotation.component.ServiceAPI;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * The clients connected to the language server, for what is not a request of a client but has to reach one - a page
 * to show, a notification. Outside of the language server no client is ever connected.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface LspClients {
    /**
     * @return the session of the client which works in the project - any connected client when the project is null - or
     * null when none is connected
     */
    @Nullable LspRequestContext find(@Nullable Project project);
}
