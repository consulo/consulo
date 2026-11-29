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
package consulo.lsp.server.impl.internal;

/**
 * Error codes the protocol adds on top of the JSON-RPC ones.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspErrorCodes {
    public static final int SERVER_NOT_INITIALIZED = -32002;
    public static final int REQUEST_FAILED = -32803;
    public static final int CONTENT_MODIFIED = -32801;
    public static final int REQUEST_CANCELLED = -32800;

    private LspErrorCodes() {
    }
}
