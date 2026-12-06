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
import consulo.lsp.server.protocol.TextEdit;

import java.util.List;

/**
 * What a live template expands to: the snippet which replaces the range, and what it changes before that, as the imports it
 * adds. The range and the edits refer to the text as it was asked for, the stops to the one with the snippet in it but
 * without the edits.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
public final class TemplateExpansion {
    public Range range = new Range();
    public String snippet = "";
    public List<TextEdit> additionalEdits = List.of();
    public List<TemplateStop> stops = List.of();
}
