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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import consulo.application.Application;
import consulo.application.dumb.IndexNotReadyException;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.language.editor.hierarchy.StandardHierarchyKinds;
import consulo.language.editor.hierarchy.StandardHierarchyViewTypes;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspFileWatcher;
import consulo.lsp.server.impl.internal.document.LspWatchedFilesHandler;
import consulo.lsp.server.impl.internal.feature.LspCodeLensHandler;
import consulo.lsp.server.impl.internal.feature.LspColorHandler;
import consulo.lsp.server.impl.internal.feature.LspHierarchyHandler;
import consulo.lsp.server.impl.internal.feature.LspRenameHandler;
import consulo.lsp.server.impl.internal.feature.LspSelectionRangeHandler;
import consulo.lsp.server.impl.internal.feature.LspCompletionHandler;
import consulo.lsp.server.impl.internal.feature.LspDocumentHighlightHandler;
import consulo.lsp.server.impl.internal.feature.LspFileContentHandler;
import consulo.lsp.server.impl.internal.feature.LspFileTypesHandler;
import consulo.lsp.server.impl.internal.feature.LspFoldingRangeHandler;
import consulo.lsp.server.impl.internal.feature.LspFormattingHandler;
import consulo.lsp.server.impl.internal.feature.LspHoverHandler;
import consulo.lsp.server.impl.internal.feature.LspIconKinds;
import consulo.lsp.server.impl.internal.feature.LspInlayHintHandler;
import consulo.lsp.server.impl.internal.feature.LspNavigationHandler;
import consulo.lsp.server.impl.internal.feature.LspNavigationKind;
import consulo.lsp.server.impl.internal.feature.LspReferencesHandler;
import consulo.lsp.server.impl.internal.feature.LspSemanticTokenTypes;
import consulo.lsp.server.impl.internal.feature.LspSemanticTokensHandler;
import consulo.lsp.server.impl.internal.feature.LspSignatureHelpHandler;
import consulo.lsp.server.impl.internal.feature.LspLineMarkersHandler;
import consulo.lsp.server.impl.internal.feature.LspStructureHandler;
import consulo.lsp.server.impl.internal.feature.LspWorkspaceSymbolHandler;
import consulo.lsp.server.impl.internal.highlight.LspHighlightManager;
import consulo.lsp.server.impl.internal.protocol.CodeLensParams;
import consulo.lsp.server.impl.internal.protocol.CompletionParams;
import consulo.lsp.server.impl.internal.protocol.DidChangeTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidChangeWatchedFilesParams;
import consulo.lsp.server.impl.internal.protocol.DidCloseTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidSaveTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidOpenTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DocumentDiagnosticParams;
import consulo.lsp.server.impl.internal.protocol.DocumentDiagnosticReport;
import consulo.lsp.server.impl.internal.protocol.DocumentFormattingParams;
import consulo.lsp.server.impl.internal.protocol.DocumentHighlightParams;
import consulo.lsp.server.impl.internal.protocol.DocumentationLinkParams;
import consulo.lsp.server.impl.internal.protocol.FileContentParams;
import consulo.lsp.server.impl.internal.protocol.FoldingRangeParams;
import consulo.lsp.server.impl.internal.protocol.IconsParams;
import consulo.lsp.server.impl.internal.protocol.InitializeParams;
import consulo.lsp.server.impl.internal.protocol.CodeActionOptions;
import consulo.lsp.server.impl.internal.protocol.InitializeResult;
import consulo.lsp.server.impl.internal.protocol.InlayHintParams;
import consulo.lsp.server.impl.internal.protocol.ReferenceParams;
import consulo.lsp.server.impl.internal.protocol.SemanticTokensDeltaParams;
import consulo.lsp.server.impl.internal.protocol.SemanticTokensParams;
import consulo.lsp.server.impl.internal.protocol.LineMarkersParams;
import consulo.lsp.server.impl.internal.protocol.ColorPresentationParams;
import consulo.lsp.server.impl.internal.protocol.HierarchyItemParams;
import consulo.lsp.server.impl.internal.protocol.RenameParams;
import consulo.lsp.server.impl.internal.protocol.SelectionRangeParams;
import consulo.lsp.server.impl.internal.protocol.StructureParams;
import consulo.lsp.server.impl.internal.protocol.WorkspaceSymbolParams;
import consulo.lsp.server.impl.internal.protocol.WorkspaceFolder;
import consulo.lsp.server.protocol.TextDocumentPositionParams;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.UIAccess;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.virtualFileSystem.VirtualFile;
import consulo.util.jsonRpc.JsonRpcError;
import consulo.util.jsonRpc.JsonRpcErrorCodes;
import consulo.util.jsonRpc.JsonRpcRequest;
import consulo.util.jsonRpc.JsonRpcResponse;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * One connected client. Notifications are applied strictly in the order they arrived; a request starts once every
 * notification received before it has been applied, and does not hold back the ones after it.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspSession extends UserDataHolderBase implements LspClient, LspRequestContext {
    private static final Logger LOG = Logger.getInstance(LspSession.class);

    private static final String CODE_ACTION = "textDocument/codeAction";
    private static final String CODE_ACTION_RESOLVE = "codeAction/resolve";

    private static final String INITIALIZE = "initialize";
    private static final String SHUTDOWN = "shutdown";
    private static final String EXIT = "exit";
    private static final String CONSULO_METHOD_PREFIX = "consulo/";
    private static final String CANCEL_REQUEST = "$/cancelRequest";
    private static final int MAX_ATTEMPTS = 40;
    private static final long RESTART_DELAY_MILLIS = 25;

    private final Gson myGson = new GsonBuilder().create();
    private final Gson myEnvelopeGson = new GsonBuilder().serializeNulls().create();
    private final Map<String, LspMethod> myHandlers = new HashMap<>();
    private final Consumer<String> myOutput;
    private final Runnable myCloser;
    private final LspDocumentManager myDocumentManager;
    private final Application myApplication;
    private final LspServerOptions myOptions;
    private final List<String> myContributedMethods = new ArrayList<>();
    private final Disposable myDisposable = Disposable.newDisposable("LspSession");
    private final LspWorkspaceManager myWorkspaceManager;
    private final LspHighlightManager myHighlightManager;
    private final LspCompletionHandler myCompletionHandler;
    private final Map<String, CompletableFuture<@Nullable JsonElement>> myPendingRequests = new ConcurrentHashMap<>();
    private final AtomicInteger myNextRequestId = new AtomicInteger();

    private final @Nullable LspProgressSource myProgressSource;
    private @Nullable Runnable myProgressRemover;

    private LspSessionState myState = LspSessionState.CREATED;
    private CompletableFuture<?> myTail = CompletableFuture.completedFuture(null);
    // the requests being answered, by their id, so the client can cancel them
    private final Map<String, CompletableFuture<?>> myRunningRequests = new ConcurrentHashMap<>();

    public LspSession(
        Application application,
        UIAccess uiAccess,
        LspFrontendServices frontendServices,
        LspServerOptions options,
        Consumer<String> output,
        Runnable closer
    ) {
        myApplication = application;
        myOptions = options;
        myOutput = output;
        myCloser = closer;
        myProgressSource = frontendServices.progressSource();
        LspClientAttacher clientAttacher = frontendServices.clientAttacher();
        if (clientAttacher != null) {
            Disposer.register(myDisposable, clientAttacher.attach(this)::run);
        }
        LspImageExporter imageExporter = frontendServices.imageExporter();
        LspFileWatcher fileWatcher = LspFileWatcher.getInstance(application);
        myWorkspaceManager = new LspWorkspaceManager(application, uiAccess, fileWatcher);
        myDocumentManager = new LspDocumentManager(application, uiAccess, this, options.clientWatch(), myDisposable);
        if (!options.clientWatch()) {
            fileWatcher.addRefreshListener(myDocumentManager::takeTextsOfFiles, myDisposable);
        }
        myHighlightManager = new LspHighlightManager(this, options.dumbWait());

        if (application.getInstance(LspClients.class) instanceof LspClientsImpl clients) {
            clients.add(this);
            Disposer.register(myDisposable, () -> clients.remove(this));
        }

        LspFoldingRangeHandler foldingRangeHandler = new LspFoldingRangeHandler(myDocumentManager);

        LspSemanticTokensHandler semanticTokensHandler = new LspSemanticTokensHandler(myDocumentManager, myHighlightManager);

        LspFormattingHandler formattingHandler = new LspFormattingHandler(myDocumentManager);
        LspCompletionHandler completionHandler = new LspCompletionHandler(myDocumentManager, imageExporter, this);
        myCompletionHandler = completionHandler;

        LspFileTypesHandler fileTypesHandler = new LspFileTypesHandler(imageExporter);
        LspStructureHandler structureHandler = new LspStructureHandler(myDocumentManager, imageExporter);

        myHandlers.put(INITIALIZE, params -> initialize(parse(params, InitializeParams.class)));
        myHandlers.put("initialized", params -> CompletableFuture.completedFuture(null));
        myHandlers.put(SHUTDOWN, params -> CompletableFuture.completedFuture(shutdown()));
        myHandlers.put(
            "textDocument/didOpen",
            params -> didOpen(parse(params, DidOpenTextDocumentParams.class))
        );
        myHandlers.put(
            "textDocument/didChange",
            params -> didChange(parse(params, DidChangeTextDocumentParams.class))
        );
        LspWatchedFilesHandler watchedFilesHandler = new LspWatchedFilesHandler(fileWatcher);
        myHandlers.put(
            "workspace/didChangeWatchedFiles",
            params -> watchedFilesHandler.handle(parse(params, DidChangeWatchedFilesParams.class))
        );
        myHandlers.put(
            "textDocument/didSave",
            params -> myDocumentManager.didSave(parse(params, DidSaveTextDocumentParams.class))
        );
        myHandlers.put(
            "textDocument/didClose",
            params -> {
                DidCloseTextDocumentParams closeParams = parse(params, DidCloseTextDocumentParams.class);
                semanticTokensHandler.forget(closeParams.textDocument.uri);
                return didClose(closeParams);
            }
        );
        myHandlers.put(
            "textDocument/semanticTokens/full",
            params -> semanticTokensHandler.handle(parse(params, SemanticTokensParams.class))
        );
        myHandlers.put(
            "textDocument/semanticTokens/full/delta",
            params -> semanticTokensHandler.handleDelta(parse(params, SemanticTokensDeltaParams.class))
        );
        myHandlers.put("consulo/fileTypes", params -> fileTypesHandler.handle());
        myHandlers.put("textDocument/documentSymbol", params -> structureHandler.documentSymbols(parse(params, StructureParams.class)));
        LspLineMarkersHandler lineMarkersHandler = new LspLineMarkersHandler(myDocumentManager, imageExporter);
        myHandlers.put("consulo/lineMarkers", params -> lineMarkersHandler.handle(parse(params, LineMarkersParams.class)));
        myHandlers.put("consulo/lineMarkers/navigate", params -> lineMarkersHandler.navigate(parse(params, LineMarkersParams.class)));
        LspWorkspaceSymbolHandler workspaceSymbolHandler = new LspWorkspaceSymbolHandler(() -> findProject(null), imageExporter);
        myHandlers.put(
            "workspace/symbol",
            params -> workspaceSymbolHandler.handle(parse(params, WorkspaceSymbolParams.class))
        );
        myHandlers.put("consulo/iconKeys", params -> fileTypesHandler.iconKeys());
        myHandlers.put("consulo/iconsFingerprint", params -> fileTypesHandler.iconsFingerprint());
        myHandlers.put("consulo/symbolIcons", params -> CompletableFuture.completedFuture(LspIconKinds.getSymbolIcons()));
        myHandlers.put("consulo/icons", params -> fileTypesHandler.icons(parse(params, IconsParams.class)));
        myHandlers.put(
            "textDocument/formatting",
            params -> formattingHandler.handle(parse(params, DocumentFormattingParams.class))
        );
        myHandlers.put(
            "textDocument/rangeFormatting",
            params -> formattingHandler.handle(parse(params, DocumentFormattingParams.class))
        );
        myHandlers.put(
            "textDocument/completion",
            params -> completionHandler.handle(parse(params, CompletionParams.class))
        );
        LspDocumentHighlightHandler documentHighlightHandler = new LspDocumentHighlightHandler(myDocumentManager, frontendServices.usageHighlighter());
        LspInlayHintHandler inlayHintHandler = new LspInlayHintHandler(myDocumentManager);
        myHandlers.put(
            "textDocument/documentHighlight",
            params -> documentHighlightHandler.handle(parse(params, DocumentHighlightParams.class))
        );
        LspCodeLensHandler codeLensHandler = new LspCodeLensHandler(application, myDocumentManager);
        LspReferencesHandler referencesHandler = new LspReferencesHandler(myDocumentManager);
        myHandlers.put(
            "textDocument/references",
            params -> referencesHandler.handle(parse(params, ReferenceParams.class))
        );
        LspNavigationHandler navigationHandler = new LspNavigationHandler(application, myDocumentManager);
        myHandlers.put(
            "textDocument/definition",
            params -> navigationHandler.handle(parse(params, TextDocumentPositionParams.class), LspNavigationKind.DEFINITION)
        );
        // Consulo goes to the declaration of what is referred to: it is the definition
        myHandlers.put(
            "textDocument/declaration",
            params -> navigationHandler.handle(parse(params, TextDocumentPositionParams.class), LspNavigationKind.DEFINITION)
        );
        myHandlers.put(
            "textDocument/typeDefinition",
            params -> navigationHandler.handle(parse(params, TextDocumentPositionParams.class), LspNavigationKind.TYPE_DEFINITION)
        );
        myHandlers.put(
            "textDocument/implementation",
            params -> navigationHandler.handle(parse(params, TextDocumentPositionParams.class), LspNavigationKind.IMPLEMENTATION)
        );
        LspHoverHandler hoverHandler = new LspHoverHandler(myDocumentManager);
        myHandlers.put(
            "textDocument/hover",
            params -> hoverHandler.handle(parse(params, TextDocumentPositionParams.class)).thenApply(hover -> hover.orElse(null))
        );
        LspSignatureHelpHandler signatureHelpHandler = new LspSignatureHelpHandler(myDocumentManager, frontendServices.signatureHelper());
        myHandlers.put(
            "textDocument/signatureHelp",
            params -> signatureHelpHandler.handle(parse(params, TextDocumentPositionParams.class)).thenApply(help -> help.orElse(null))
        );
        myHandlers.put(
            "consulo/documentationLink",
            params -> hoverHandler.resolveLink(parse(params, DocumentationLinkParams.class))
        );
        LspFileContentHandler fileContentHandler = new LspFileContentHandler();
        myHandlers.put("consulo/fileContent", params -> fileContentHandler.handle(parse(params, FileContentParams.class)));
        myHandlers.put(
            "textDocument/codeLens",
            params -> codeLensHandler.handle(parse(params, CodeLensParams.class))
        );
        myHandlers.put(
            "textDocument/inlayHint",
            params -> inlayHintHandler.handle(parse(params, InlayHintParams.class))
        );
        LspHierarchyHandler hierarchyHandler = new LspHierarchyHandler(myDocumentManager, imageExporter);
        myHandlers.put(
            "textDocument/prepareTypeHierarchy",
            params -> hierarchyHandler.prepare(StandardHierarchyKinds.TYPE, parse(params, TextDocumentPositionParams.class))
        );
        myHandlers.put(
            "typeHierarchy/supertypes",
            params -> hierarchyHandler.children(
                StandardHierarchyKinds.TYPE,
                StandardHierarchyViewTypes.SUPERTYPES,
                parse(params, HierarchyItemParams.class).item
            )
        );
        myHandlers.put(
            "typeHierarchy/subtypes",
            params -> hierarchyHandler.children(
                StandardHierarchyKinds.TYPE,
                StandardHierarchyViewTypes.SUBTYPES,
                parse(params, HierarchyItemParams.class).item
            )
        );
        myHandlers.put(
            "textDocument/prepareCallHierarchy",
            params -> hierarchyHandler.prepare(StandardHierarchyKinds.CALL, parse(params, TextDocumentPositionParams.class))
        );
        myHandlers.put(
            "callHierarchy/incomingCalls",
            params -> hierarchyHandler.calls(
                StandardHierarchyKinds.CALL,
                StandardHierarchyViewTypes.CALLER,
                parse(params, HierarchyItemParams.class).item,
                true
            )
        );
        myHandlers.put(
            "callHierarchy/outgoingCalls",
            params -> hierarchyHandler.calls(
                StandardHierarchyKinds.CALL,
                StandardHierarchyViewTypes.CALLEE,
                parse(params, HierarchyItemParams.class).item,
                false
            )
        );
        LspColorHandler colorHandler = new LspColorHandler(myDocumentManager);
        myHandlers.put("textDocument/documentColor", params -> colorHandler.documentColors(parse(params, StructureParams.class)));
        myHandlers.put(
            "textDocument/colorPresentation",
            params -> colorHandler.presentations(parse(params, ColorPresentationParams.class))
        );
        LspRenameHandler renameHandler = new LspRenameHandler(myDocumentManager);
        myHandlers.put(
            "textDocument/prepareRename",
            params -> renameHandler.prepare(parse(params, TextDocumentPositionParams.class)).thenApply(result -> result.orElse(null))
        );
        myHandlers.put("textDocument/rename", params -> renameHandler.rename(parse(params, RenameParams.class)));
        LspSelectionRangeHandler selectionRangeHandler = new LspSelectionRangeHandler(myDocumentManager);
        myHandlers.put(
            "textDocument/selectionRange",
            params -> selectionRangeHandler.handle(parse(params, SelectionRangeParams.class))
        );
        myHandlers.put(
            "textDocument/diagnostic",
            params -> {
                DocumentDiagnosticParams diagnosticParams = parse(params, DocumentDiagnosticParams.class);
                LspOpenDocument openDocument = myDocumentManager.getDocument(diagnosticParams.textDocument.uri);
                return openDocument == null
                    ? CompletableFuture.completedFuture(DocumentDiagnosticReport.full(null, List.of()))
                    : myHighlightManager.pull(openDocument, diagnosticParams.previousResultId);
            }
        );
        myHandlers.put(
            "textDocument/foldingRange",
            params -> foldingRangeHandler.handle(parse(params, FoldingRangeParams.class))
        );

        application.getExtensionPoint(LspMethodHandler.class).forEach(this::register);
    }

    private <P> void register(LspMethodHandler<P> handler) {
        String method = handler.getMethod();
        if (myHandlers.containsKey(method)) {
            LOG.error("The method " + method + " of " + handler.getClass().getName() + " is answered by the server itself");
            return;
        }
        myHandlers.put(method, params -> handler.handle(this, parse(params, handler.getParamsClass())));
        myContributedMethods.add(method);
    }

    public synchronized void handle(String message) {
        JsonRpcRequest request;
        try {
            JsonElement element = JsonParser.parseString(message);
            if (element.isJsonObject() && !element.getAsJsonObject().has("method")) {
                handleResponse(element.getAsJsonObject());
                return;
            }
            request = myGson.fromJson(element, JsonRpcRequest.class);
        }
        catch (JsonSyntaxException e) {
            send(JsonRpcResponse.error(null, JsonRpcErrorCodes.PARSE_ERROR, String.valueOf(e.getMessage())));
            return;
        }

        if (request == null) {
            send(JsonRpcResponse.error(null, JsonRpcErrorCodes.INVALID_REQUEST, "Empty message"));
            return;
        }

        String method = request.method;
        if (method == null) {
            return;
        }

        boolean notification = request.isNotification();
        JsonElement id = request.id;

        if (EXIT.equals(method)) {
            myCloser.run();
            return;
        }

        if (myState != LspSessionState.INITIALIZED && !INITIALIZE.equals(method)) {
            if (!notification) {
                int code = myState == LspSessionState.CREATED ? LspErrorCodes.SERVER_NOT_INITIALIZED : JsonRpcErrorCodes.INVALID_REQUEST;
                send(JsonRpcResponse.error(id, code, "Server is not initialized"));
            }
            return;
        }

        if (CANCEL_REQUEST.equals(method)) {
            cancel(request.params);
            return;
        }

        LspMethod handler = myHandlers.get(method);
        if (handler == null) {
            if (!notification) {
                send(JsonRpcResponse.error(id, JsonRpcErrorCodes.METHOD_NOT_FOUND, "Method not found: " + method));
            }
            return;
        }

        JsonElement params = request.params;
        CompletableFuture<CompletableFuture<@Nullable Object>> started =
            myTail.handle((value, error) -> !notification && isProjectRequired(method)
                // the changes which follow are not held back meanwhile: it is answered for the text there is by then
                ? LspProjects.prepare(myApplication, myOptions).thenCompose(ignored -> invokeRestartable(handler, params, 1))
                : invokeRestartable(handler, params, notification ? MAX_ATTEMPTS : 1));
        CompletableFuture<?> result = started.thenCompose(Function.identity());

        if (notification) {
            myTail = result.whenComplete((value, error) -> {
                if (error != null) {
                    LOG.error("LSP notification failed: " + method, unwrap(error));
                }
            });
        }
        else {
            // what comes after a request waits for it to start, not to finish: a request sees the text it was sent with
            myTail = INITIALIZE.equals(method) ? result : started;

            String key = String.valueOf(id);
            myRunningRequests.put(key, result);
            result.whenComplete((value, error) -> {
                myRunningRequests.remove(key, result);
                if (error == null) {
                    send(JsonRpcResponse.success(id, value));
                }
                else {
                    send(toErrorResponse(id, method, unwrap(error)));
                }
            });
        }
    }

    @Override
    public void notify(String method, Object params) {
        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", JsonRpcResponse.VERSION);
        message.addProperty("method", method);
        message.add("params", myGson.toJsonTree(params));
        myOutput.accept(myGson.toJson(message));
    }

    @Override
    public CompletableFuture<@Nullable JsonElement> request(String method, @Nullable Object params) {
        String id = "consulo-" + myNextRequestId.incrementAndGet();
        CompletableFuture<@Nullable JsonElement> future = new CompletableFuture<>();
        myPendingRequests.put(id, future);

        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", JsonRpcResponse.VERSION);
        message.addProperty("id", id);
        message.addProperty("method", method);
        if (params != null) {
            message.add("params", myGson.toJsonTree(params));
        }
        myOutput.accept(myGson.toJson(message));
        return future;
    }

    private void handleResponse(JsonObject response) {
        JsonElement id = response.get("id");
        if (id == null || !id.isJsonPrimitive()) {
            return;
        }

        CompletableFuture<@Nullable JsonElement> future = myPendingRequests.remove(id.getAsString());
        if (future == null) {
            return;
        }

        JsonElement error = response.get("error");
        if (error != null && error.isJsonObject()) {
            JsonRpcError rpcError = myGson.fromJson(error, JsonRpcError.class);
            future.completeExceptionally(new LspResponseException(rpcError.code, rpcError.message));
        }
        else {
            future.complete(response.get("result"));
        }
    }

    private CompletableFuture<?> didOpen(DidOpenTextDocumentParams params) {
        LspOpenDocument registered = myDocumentManager.register(params);
        if (registered != null) {
            myHighlightManager.watch(registered);
        }
        return myDocumentManager.didOpen(params);
    }

    private CompletableFuture<?> didChange(DidChangeTextDocumentParams params) {
        return myDocumentManager.didChange(params);
    }

    private CompletableFuture<?> didClose(DidCloseTextDocumentParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument != null) {
            myHighlightManager.forget(openDocument);
        }
        return myDocumentManager.didClose(params);
    }

    private CompletableFuture<InitializeResult> initialize(InitializeParams params) {
        myState = LspSessionState.INITIALIZED;

        Set<String> folderUris = new LinkedHashSet<>();
        List<WorkspaceFolder> workspaceFolders = params.workspaceFolders;
        if (workspaceFolders != null) {
            for (WorkspaceFolder workspaceFolder : workspaceFolders) {
                folderUris.add(workspaceFolder.uri);
            }
        }

        String rootUri = params.rootUri;
        if (folderUris.isEmpty() && rootUri != null) {
            folderUris.add(rootUri);
        }

        LspProgressSource progressSource = myProgressSource;
        if (progressSource != null && myProgressRemover == null) {
            myProgressRemover = progressSource.addListener(new LspProgressReporter(this));
        }

        myHighlightManager.setClientCapabilities(params.capabilities);
        myCompletionHandler.setAsync(params.capabilities != null && params.capabilities.completesAsync());

        InitializeResult result = new InitializeResult();
        result.capabilities.semanticTokensProvider.legend.tokenTypes = LspSemanticTokenTypes.getTypes();
        if (myContributedMethods.contains(CODE_ACTION)) {
            CodeActionOptions codeActionOptions = new CodeActionOptions();
            codeActionOptions.resolveProvider = myContributedMethods.contains(CODE_ACTION_RESOLVE);
            result.capabilities.codeActionProvider = codeActionOptions;
        }
        List<String> customMethods = myContributedMethods.stream().filter(method -> method.startsWith("consulo/")).toList();
        result.capabilities.experimental = Map.of("consulo", Map.of("methods", customMethods));

        return myWorkspaceManager.open(folderUris).thenApply(ignored -> result);
    }

    @Override
    public CompletableFuture<?> whenEditsApplied() {
        return myDocumentManager.whenPushed();
    }

    /**
     * {@code $/cancelRequest}: the client no longer waits for the request - it is answered with the cancelled error at
     * once, whatever its handler still does.
     */
    private void cancel(@Nullable JsonElement params) {
        if (params == null || !params.isJsonObject() || !params.getAsJsonObject().has("id")) {
            return;
        }
        CompletableFuture<?> running = myRunningRequests.remove(String.valueOf(params.getAsJsonObject().get("id")));
        if (running != null) {
            running.completeExceptionally(new LspResponseException(LspErrorCodes.REQUEST_CANCELLED, "The request was cancelled"));
        }
    }

    /**
     * The connection is gone, nothing can be told to the client anymore.
     */
    public synchronized void dispose() {
        Disposer.dispose(myDisposable);
        Runnable remover = myProgressRemover;
        myProgressRemover = null;
        if (remover != null) {
            remover.run();
        }
    }

    @Override
    public @Nullable LspDocument findDocument(String uri) {
        return myDocumentManager.getDocument(uri);
    }

    @Override
    public @Nullable LspDocument findDocument(VirtualFile file) {
        return myDocumentManager.getDocument(file);
    }

    @Override
    public @Nullable Project findProject(@Nullable String uri) {
        LspOpenDocument openDocument = uri == null ? null : myDocumentManager.getDocument(uri);
        if (openDocument != null) {
            return openDocument.getProject();
        }
        Project[] projects = myApplication.getInstance(ProjectManager.class).getOpenProjects();
        return projects.length == 0 ? null : projects[0];
    }

    @Override
    public Disposable getDisposable() {
        return myDisposable;
    }

    private @Nullable Object shutdown() {
        myState = LspSessionState.SHUTDOWN;
        return null;
    }

    private <T> T parse(@Nullable JsonElement params, Class<T> type) {
        T value;
        try {
            value = myGson.fromJson(params, type);
        }
        catch (JsonSyntaxException e) {
            throw new LspResponseException(JsonRpcErrorCodes.INVALID_PARAMS, String.valueOf(e.getMessage()));
        }

        if (value == null) {
            throw new LspResponseException(JsonRpcErrorCodes.INVALID_PARAMS, "Missing params");
        }
        return value;
    }

    /**
     * A request only reads, so when a write interrupts it, it is simply asked again once the write is through, and
     * when it needs indexes which are being built, once they are. A notification changes something and is never
     * repeated: it starts at its last attempt.
     */
    private CompletableFuture<@Nullable Object> invokeRestartable(
        LspMethod handler,
        @Nullable JsonElement params,
        int attempt
    ) {
        CompletableFuture<@Nullable Object> result = new CompletableFuture<>();
        invoke(handler, params).whenComplete((value, error) -> {
            if (error == null) {
                result.complete(value);
                return;
            }

            Throwable cause = unwrap(error);
            if (attempt >= MAX_ATTEMPTS || !(cause instanceof ProcessCanceledException || cause instanceof IndexNotReadyException)) {
                result.completeExceptionally(error);
                return;
            }

            CompletableFuture<?> ready = cause instanceof IndexNotReadyException
                ? whenSmart()
                : CompletableFuture.runAsync(() -> {
                }, CompletableFuture.delayedExecutor(RESTART_DELAY_MILLIS, TimeUnit.MILLISECONDS));
            ready.thenCompose(ignored -> invokeRestartable(handler, params, attempt + 1)).whenComplete((retried, retryError) -> {
                if (retryError == null) {
                    result.complete(retried);
                }
                else {
                    result.completeExceptionally(retryError);
                }
            });
        });
        return result;
    }

    /**
     * The requests of the protocol ask about the code, the ones of Consulo mostly drive the server.
     */
    private boolean isProjectRequired(String method) {
        return !INITIALIZE.equals(method)
            && !SHUTDOWN.equals(method)
            && !method.startsWith(CONSULO_METHOD_PREFIX);
    }

    /**
     * @return what completes once no open project is building its indexes
     */
    private CompletableFuture<?> whenSmart() {
        Project[] projects = myApplication.getInstance(ProjectManager.class).getOpenProjects();
        CompletableFuture<?>[] waits = new CompletableFuture<?>[projects.length];
        for (int i = 0; i < projects.length; i++) {
            CompletableFuture<Boolean> smart = new CompletableFuture<>();
            DumbService.getInstance(projects[i]).runWhenSmart(() -> smart.complete(Boolean.TRUE));
            waits[i] = smart;
        }
        return CompletableFuture.allOf(waits);
    }

    private static CompletableFuture<?> invoke(LspMethod handler, @Nullable JsonElement params) {
        try {
            return handler.handle(params);
        }
        catch (Throwable e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static JsonRpcResponse toErrorResponse(@Nullable JsonElement id, String method, Throwable error) {
        if (error instanceof LspResponseException responseException) {
            return JsonRpcResponse.error(id, responseException.getCode(), String.valueOf(responseException.getMessage()));
        }

        if (error instanceof ProcessCanceledException) {
            return JsonRpcResponse.error(id, LspErrorCodes.CONTENT_MODIFIED, "The request was interrupted by a change");
        }

        LOG.error("LSP request failed: " + method, error);
        return JsonRpcResponse.error(id, JsonRpcErrorCodes.INTERNAL_ERROR, String.valueOf(error.getMessage()));
    }

    private static Throwable unwrap(Throwable error) {
        Throwable cause = error.getCause();
        return error instanceof CompletionException && cause != null ? cause : error;
    }

    private void send(JsonRpcResponse response) {
        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", JsonRpcResponse.VERSION);

        JsonElement id = response.id;
        message.add("id", id == null ? JsonNull.INSTANCE : id);

        JsonRpcError error = response.error;
        if (error != null) {
            message.add("error", myGson.toJsonTree(error));
        }
        else {
            Object result = response.result;
            message.add("result", result == null ? JsonNull.INSTANCE : myGson.toJsonTree(result));
        }

        myOutput.accept(myEnvelopeGson.toJson(message));
    }
}
