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

/**
 * {@code consulo/fileMoved}: the server moved a file the client has open - renamed it with its class, say. The client
 * opens it at the new place, which already has the text, and closes the old one.
 *
 * @author VISTALL
 * @since 2026-12-09
 */
public final class FileMovedParams {
    public String oldUri = "";
    public String newUri = "";
}
