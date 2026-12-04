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
package consulo.lsp.server.impl.internal.protocol;

import consulo.lsp.server.protocol.Range;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author VISTALL
 * @since 2026-12-04
 */
public final class DocumentSymbol {
    // SymbolKind.Variable of the protocol, when the icon of the node tells nothing
    public static final int DEFAULT_KIND = 13;

    public String name = "";
    public @Nullable String detail;
    public int kind = DEFAULT_KIND;
    public Range range = new Range();
    public Range selectionRange = new Range();
    public List<DocumentSymbol> children = new ArrayList<>();
}
