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
package consulo.lsp.server.internal;

import consulo.annotation.component.ServiceImpl;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

/**
 * Every frontend but the language server has no clients; the language server overrides this with its own.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@Singleton
@ServiceImpl
public class NoLspClients implements LspClients {
    @Override
    public @Nullable LspRequestContext find(@Nullable Project project) {
        return null;
    }
}
