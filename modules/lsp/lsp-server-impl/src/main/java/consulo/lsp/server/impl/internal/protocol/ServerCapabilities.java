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
 * Every capability of a server the protocol (3.17) knows, in its order. What is not served yet is told as {@code false}
 * - or left out, where the protocol has no such value - so the client asks nothing of it.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class ServerCapabilities {
    public static final class RenameOptions {
        public boolean prepareProvider = true;
    }

    public String positionEncoding = "utf-16";
    public TextDocumentSyncOptions textDocumentSync = new TextDocumentSyncOptions();
    // notebooks are not served: notebookDocumentSync is left out
    public CompletionOptions completionProvider = new CompletionOptions();
    public boolean hoverProvider = true;
    public SignatureHelpOptions signatureHelpProvider = new SignatureHelpOptions();
    public boolean declarationProvider = true;
    public boolean definitionProvider = true;
    public boolean typeDefinitionProvider = true;
    public boolean implementationProvider = true;
    public boolean referencesProvider = true;
    public boolean documentHighlightProvider = true;
    public boolean documentSymbolProvider = true;
    public @Nullable CodeActionOptions codeActionProvider;
    public CodeLensOptions codeLensProvider = new CodeLensOptions();
    // documentLinkProvider: DocumentLinkOptions, no boolean - left out
    public boolean colorProvider = true;
    public boolean documentFormattingProvider = true;
    public boolean documentRangeFormattingProvider = true;
    // documentOnTypeFormattingProvider: DocumentOnTypeFormattingOptions, no boolean - left out
    public RenameOptions renameProvider = new RenameOptions();
    public boolean foldingRangeProvider = true;
    // executeCommandProvider: ExecuteCommandOptions with its commands - left out, the actions go through consulo/ methods
    public boolean selectionRangeProvider = true;
    public boolean linkedEditingRangeProvider = false;
    public boolean callHierarchyProvider = true;
    public SemanticTokensOptions semanticTokensProvider = new SemanticTokensOptions();
    public boolean monikerProvider = false;
    public boolean typeHierarchyProvider = true;
    public boolean inlineValueProvider = false;
    public boolean inlayHintProvider = true;
    // a client which does not pull the diagnostics gets them pushed
    public DiagnosticOptions diagnosticProvider = new DiagnosticOptions();
    public boolean workspaceSymbolProvider = true;
    public WorkspaceServerCapabilities workspace = new WorkspaceServerCapabilities();
    public @Nullable Map<String, Object> experimental;
}
