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
package consulo.lsp.server;

/**
 * An action of a {@link LspCodeActionProvider} at a place of a document.
 *
 * @param key   what the provider finds the action by when it is performed
 * @param title what the client shows
 * @param kind  the code action kind of the protocol - {@code refactor.extract.variable}, {@code source.organizeImports} -
 *              which places it in the menus of the client
 * @author VISTALL
 * @since 2026-12-04
 */
public record LspCodeAction(String key, String title, String kind) {
}
