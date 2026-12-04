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

import consulo.lsp.server.protocol.Range;
import org.jspecify.annotations.Nullable;

/**
 * Where an action was offered, so that resolving it finds the same action again.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class CodeActionData {
    public String uri = "";
    public int version;
    public int index;
    // the range the caret and the selection were at
    public Range range = new Range();
    // the id of the LspCodeActionProvider of the action and the key it finds it by; absent for an intention
    public @Nullable String provider;
    public @Nullable String key;
}
