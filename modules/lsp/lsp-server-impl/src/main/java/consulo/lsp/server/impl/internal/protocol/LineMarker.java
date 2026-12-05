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

import org.jspecify.annotations.Nullable;

/**
 * {@code consulo/lineMarkers}: a gutter icon of Consulo - the line it is on, the key of its icon, what it tells.
 */
public final class LineMarker {
    public int line;
    // where the element the marker belongs to starts on its line, usually the name of a declaration
    public int character;
    public String icon = "";
    public @Nullable String tooltip;
    // the marker navigates somewhere when clicked - {@code consulo/lineMarkers/navigate} does it
    public boolean navigable;
}
