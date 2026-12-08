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

/**
 * {@code consulo/enter}: the key pressed with the selection of the range, or with the caret at it when it is empty.
 *
 * @author VISTALL
 * @since 2026-12-08
 */
public final class EnterParams {
    public String uri = "";
    // the version of the document the key is pressed in
    public int version;
    public Range range = new Range();
    public EnterKey key = EnterKey.enter;
}
