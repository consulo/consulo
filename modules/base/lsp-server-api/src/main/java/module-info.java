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
import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-11-30
 */
@NullMarked
module consulo.lsp.server.api {
    requires transitive consulo.project.api;
    requires transitive consulo.document.api;
    requires transitive consulo.code.editor.api;
    requires transitive consulo.language.api;
    requires com.google.gson;

    exports consulo.lsp.server;
    exports consulo.lsp.server.protocol;

    opens consulo.lsp.server.protocol to com.google.gson;
}
