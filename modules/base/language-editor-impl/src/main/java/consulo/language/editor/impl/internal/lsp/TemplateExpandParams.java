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

import java.util.Map;

/**
 * {@code consulo/template/expand}: the live template which replaces the range - its key, or what it expanded to before the
 * user gave some of its variables another value.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
public final class TemplateExpandParams {
    public String uri = "";
    public Range range = new Range();
    public String key = "";
    public String group = "";
    // the values of the variables the user went over already, by their names
    public Map<String, String> values = Map.of();
}
