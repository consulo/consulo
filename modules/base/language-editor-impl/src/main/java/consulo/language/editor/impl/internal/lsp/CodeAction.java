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
package consulo.language.editor.impl.internal.lsp;

import consulo.lsp.server.protocol.Command;
import consulo.lsp.server.protocol.WorkspaceEdit;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-11-30
 */
public final class CodeAction {
    public static final String QUICK_FIX = "quickfix";
    public static final String REFACTOR = "refactor";

    public String title = "";
    public @Nullable String kind;
    public @Nullable CodeActionData data;
    public @Nullable WorkspaceEdit edit;
    public @Nullable Command command;
}
