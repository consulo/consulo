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

import consulo.lsp.server.protocol.Position;
import consulo.lsp.server.protocol.TextEdit;

import java.util.List;

/**
 * What a key which starts a new line does: the edits of the text it was pressed in, and where the caret is in the text with
 * the edits.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
public final class EnterResult {
    public List<TextEdit> edits = List.of();
    public Position caret = new Position();
}
