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
 * What of the capabilities of the client the server looks at; the rest of them is not read.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
public final class ClientCapabilities {
    public static final class TextDocument {
        // present when the client pulls the diagnostics of its documents
        public @Nullable Object diagnostic;
    }

    public static final class Workspace {
        public @Nullable Diagnostics diagnostics;
    }

    public static final class Diagnostics {
        public boolean refreshSupport;
    }

    public static final class Experimental {
        public @Nullable Consulo consulo;
    }

    /**
     * What the client of Consulo itself - its editor extension - handles beyond the protocol.
     */
    public static final class Consulo {
        // the client asks again for a completion the server tells it is ready - see LspCompletionHandler
        public boolean asyncCompletion;
    }

    public @Nullable TextDocument textDocument;
    public @Nullable Workspace workspace;
    public @Nullable Experimental experimental;

    public boolean pullsDiagnostics() {
        return textDocument != null && textDocument.diagnostic != null;
    }

    public boolean completesAsync() {
        return experimental != null && experimental.consulo != null && experimental.consulo.asyncCompletion;
    }

    public boolean refreshesDiagnostics() {
        return workspace != null && workspace.diagnostics != null && workspace.diagnostics.refreshSupport;
    }
}
