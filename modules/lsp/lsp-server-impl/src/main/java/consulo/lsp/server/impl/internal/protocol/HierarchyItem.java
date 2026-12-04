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

import java.util.Map;

/**
 * {@code TypeHierarchyItem} and {@code CallHierarchyItem} of the protocol, which are the same: {@code data} is what
 * the server finds the element of the item by when the client asks the next level of it.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public final class HierarchyItem {
    public String name = "";
    public int kind;
    public @Nullable String detail;
    public String uri = "";
    public Range range = new Range();
    public Range selectionRange = new Range();
    public @Nullable Map<String, Object> data;
}
