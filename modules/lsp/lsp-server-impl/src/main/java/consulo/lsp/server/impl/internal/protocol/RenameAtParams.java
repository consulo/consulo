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

import consulo.lsp.server.protocol.Position;

/**
 * {@code consulo/renameAt}: the client renames, in place, the name at the position - a name a refactoring of the server
 * lets the user type, as its in-place rename or a variable it introduced.
 *
 * @author VISTALL
 * @since 2026-12-09
 */
public final class RenameAtParams {
    public String uri = "";
    public Position position = new Position();
}
