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

import java.util.Map;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
public final class ServerCapabilities {
    public String positionEncoding = "utf-16";
    public TextDocumentSyncOptions textDocumentSync = new TextDocumentSyncOptions();
    public boolean foldingRangeProvider = true;
    public boolean documentFormattingProvider = true;
    public boolean documentHighlightProvider = true;
    public boolean inlayHintProvider = true;
    public boolean referencesProvider = true;
    public boolean hoverProvider = true;
    public SignatureHelpOptions signatureHelpProvider = new SignatureHelpOptions();
    public boolean definitionProvider = true;
    public boolean typeDefinitionProvider = true;
    public boolean implementationProvider = true;
    public boolean workspaceSymbolProvider = true;
    public CodeLensOptions codeLensProvider = new CodeLensOptions();
    public CompletionOptions completionProvider = new CompletionOptions();
    public SemanticTokensOptions semanticTokensProvider = new SemanticTokensOptions();
    public @Nullable CodeActionOptions codeActionProvider;
    public @Nullable Map<String, Object> experimental;
}
