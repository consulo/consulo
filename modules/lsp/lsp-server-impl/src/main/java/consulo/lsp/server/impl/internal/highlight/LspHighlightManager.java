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
package consulo.lsp.server.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.FileEditor;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.DaemonListener;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.internal.DaemonCodeAnalyzerInternal;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.logging.Logger;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.LspClient;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.ClientCapabilities;
import consulo.lsp.server.impl.internal.protocol.Diagnostic;
import consulo.lsp.server.impl.internal.protocol.DocumentDiagnosticReport;
import consulo.lsp.server.impl.internal.protocol.PublishDiagnosticsParams;
import consulo.project.Project;
import consulo.project.internal.ProjectConfigurationTracker;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Follows the code analysis of the projects of the open documents. Whenever a round of it finishes, what it left on
 * a document is told to the client: problems as diagnostics, and that the colours are worth asking for again.
 * <p>
 * A client which pulls the diagnostics ({@code textDocument/diagnostic}) is answered once the analysis of the version
 * it has finished, and is told to pull again when the problems change without an edit of its own. Any other client gets
 * them pushed ({@code textDocument/publishDiagnostics}).
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspHighlightManager {
    private static final Logger LOG = Logger.getInstance(LspHighlightManager.class);

    private record Remembered(LspHighlightResult result, boolean changed) {
    }

    private final LspClient myClient;
    private final boolean myDumbWait;
    private final Map<String, LspHighlightResult> myResults = new ConcurrentHashMap<>();
    private final Map<String, LspOpenDocument> myDocuments = new ConcurrentHashMap<>();
    private final Set<Project> mySubscribed = ConcurrentHashMap.newKeySet();
    // the pulls waiting for a round of the analysis of a document to finish, by its uri
    private final Map<String, CompletableFuture<LspHighlightResult>> myNextResults = new ConcurrentHashMap<>();
    // the id of the result a pull was answered with last, by the uri of the document
    private final Map<String, String> myReportedIds = new ConcurrentHashMap<>();
    private final AtomicLong myNextResultId = new AtomicLong();

    // the projects whose analysis is told once they are imported and indexed
    private final Set<Project> myHeldBack = ConcurrentHashMap.newKeySet();

    private volatile boolean myPulled;
    private volatile boolean myRefreshed;

    /**
     * @param dumbWait whether what is found before a project is imported and indexed is kept from the client
     */
    public LspHighlightManager(LspClient client, boolean dumbWait) {
        myClient = client;
        myDumbWait = dumbWait;
    }

    public void setClientCapabilities(@Nullable ClientCapabilities capabilities) {
        myPulled = capabilities != null && capabilities.pullsDiagnostics();
        myRefreshed = capabilities != null && capabilities.refreshesDiagnostics();
    }

    public @Nullable LspHighlightResult getResult(String uri) {
        return myResults.get(uri);
    }

    /**
     * Starts following the analysis of the project of the document. Called for every opened document; the project
     * is subscribed to once.
     */
    public void watch(LspOpenDocument openDocument) {
        myDocuments.put(openDocument.getUri(), openDocument);

        Project project = openDocument.getProject();
        if (mySubscribed.add(project)) {
            project.getMessageBus().connect().subscribe(DaemonListener.class, new DaemonListener() {
                @Override
                public void daemonFinished(Collection<FileEditor> fileEditors) {
                    collect(project);
                }
            });
        }
    }

    public void forget(LspOpenDocument openDocument) {
        String uri = openDocument.getUri();
        myDocuments.remove(uri);
        myResults.remove(uri);
        myReportedIds.remove(uri);

        CompletableFuture<LspHighlightResult> next = myNextResults.remove(uri);
        if (next != null) {
            next.complete(new LspHighlightResult(openDocument.getVersion(), List.of(), List.of()));
        }

        if (!myPulled) {
            PublishDiagnosticsParams params = new PublishDiagnosticsParams();
            params.uri = uri;
            params.version = openDocument.getVersion();
            myClient.notify("textDocument/publishDiagnostics", params);
        }
    }

    /**
     * {@code textDocument/diagnostic}: the problems of the version of the document the client has, once its analysis
     * finished.
     */
    public CompletableFuture<DocumentDiagnosticReport> pull(LspOpenDocument openDocument, @Nullable String previousResultId) {
        String uri = openDocument.getUri();
        int version = openDocument.getVersion();
        // waited for before the analysis is read, so a round finishing meanwhile is not missed
        CompletableFuture<LspHighlightResult> next = myNextResults.computeIfAbsent(uri, key -> new CompletableFuture<>());
        return LspActions.run(
                openDocument.getProject(),
                Coroutine.first(ReadLock.<Object, Optional<LspHighlightResult>>apply(ignored -> read(openDocument, version)))
            )
            .thenCompose(found -> found.isPresent() && openDocument.getVersion() == version
                ? CompletableFuture.completedFuture(remember(uri, found.get()).result())
                : next)
            .thenCompose(result -> result.getVersion() < version
                // a round of the version before was just being told
                ? pull(openDocument, previousResultId)
                : CompletableFuture.completedFuture(report(uri, result, previousResultId)));
    }

    private void collect(Project project) {
        if (project.isDisposed() || isHeldBack(project)) {
            return;
        }

        for (LspOpenDocument openDocument : myDocuments.values()) {
            if (openDocument.getProject() != project) {
                continue;
            }

            String uri = openDocument.getUri();
            int version = openDocument.getVersion();
            LspActions.run(project, Coroutine.first(ReadLock.<Object, Optional<LspHighlightResult>>apply(ignored -> read(openDocument, version))))
                .whenComplete((found, error) -> {
                    if (error != null) {
                        LOG.error("Reading the analysis of " + uri + " failed", error);
                        return;
                    }

                    if (found.isEmpty() || openDocument.getVersion() != version) {
                        return;
                    }

                    myClient.request("workspace/inlayHint/refresh", null);
                    myClient.request("workspace/codeLens/refresh", null);

                    Remembered remembered = remember(uri, found.get());
                    CompletableFuture<LspHighlightResult> next = myNextResults.remove(uri);
                    if (next != null) {
                        next.complete(remembered.result());
                    }

                    if (!remembered.changed()) {
                        return;
                    }

                    if (!myPulled) {
                        PublishDiagnosticsParams params = new PublishDiagnosticsParams();
                        params.uri = uri;
                        params.version = version;
                        params.diagnostics = remembered.result().getDiagnostics();
                        myClient.notify("textDocument/publishDiagnostics", params);
                    }
                    else if (myRefreshed && !remembered.result().getResultId().equals(myReportedIds.get(uri))) {
                        // the problems changed and no pull was waiting for them - after a change of another file, or
                        // once the indexes are built
                        myClient.request("workspace/diagnostic/refresh", null);
                    }
                });
        }
    }

    /**
     * An import or indexing which still runs makes the problems found so far false ones. The analysis may have finished
     * for good by the time the project is ready, so it is looked at again then.
     */
    private boolean isHeldBack(Project project) {
        if (!myDumbWait) {
            return false;
        }

        CompletableFuture<?> configured = project.getInstance(ProjectConfigurationTracker.class).whenConfigured();
        if (configured.isDone()) {
            return false;
        }

        if (myHeldBack.add(project)) {
            configured.whenComplete((value, error) -> {
                myHeldBack.remove(project);
                if (error == null) {
                    collect(project);
                }
            });
        }
        return true;
    }

    /**
     * Keeps what was found of the document, under a new result id unless the same was found for the same version.
     */
    private synchronized Remembered remember(String uri, LspHighlightResult found) {
        LspHighlightResult previous = myResults.get(uri);
        if (previous != null && previous.isSameAs(found)) {
            return new Remembered(previous, false);
        }

        LspHighlightResult result = found.withResultId(String.valueOf(myNextResultId.incrementAndGet()));
        if (myDocuments.containsKey(uri)) {
            myResults.put(uri, result);
            myClient.request("workspace/semanticTokens/refresh", null);
        }
        return new Remembered(result, true);
    }

    private DocumentDiagnosticReport report(String uri, LspHighlightResult result, @Nullable String previousResultId) {
        String resultId = result.getResultId();
        if (resultId.isEmpty()) {
            return DocumentDiagnosticReport.full(null, result.getDiagnostics());
        }

        myReportedIds.put(uri, resultId);
        if (resultId.equals(previousResultId)) {
            return DocumentDiagnosticReport.unchanged(resultId);
        }
        return DocumentDiagnosticReport.full(resultId, result.getDiagnostics());
    }

    @RequiredReadAction
    private static Optional<LspHighlightResult> read(LspOpenDocument openDocument, int version) {
        Project project = openDocument.getProject();
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        PsiFile psiFile = PsiManager.getInstance(project).findFile(openDocument.getFile());
        if (document == null || psiFile == null) {
            return Optional.empty();
        }

        DaemonCodeAnalyzerInternal daemon = DaemonCodeAnalyzerInternal.getInstanceEx(project);
        if (!daemon.isErrorAnalyzingFinished(psiFile)) {
            return Optional.empty();
        }

        List<HighlightInfo> infos = new ArrayList<>(daemon.getFileLevelHighlights(project, psiFile));
        DaemonCodeAnalyzer.processHighlights(document, project, null, 0, document.getTextLength(), info -> {
            infos.add(info);
            return true;
        });
        return Optional.of(new LspHighlightResult(version, infos, toDiagnostics(document, infos)));
    }

    @RequiredReadAction
    private static List<Diagnostic> toDiagnostics(Document document, List<HighlightInfo> infos) {
        List<Diagnostic> diagnostics = new ArrayList<>();

        int textLength = document.getTextLength();
        for (HighlightInfo info : infos) {
            int severity = toSeverity(info.getSeverity());
            String message = info.getDescription().get();
            if (severity == 0 || message.isEmpty()) {
                continue;
            }

            Diagnostic diagnostic = new Diagnostic();
            diagnostic.severity = severity;
            diagnostic.message = message;
            if (!info.isFileLevelAnnotation()) {
                diagnostic.range.start = LspPositions.toPosition(document, Math.min(info.getActualStartOffset(), textLength));
                diagnostic.range.end = LspPositions.toPosition(document, Math.min(info.getActualEndOffset(), textLength));
            }
            diagnostics.add(diagnostic);
        }
        return diagnostics;
    }

    private static int toSeverity(HighlightSeverity severity) {
        if (severity.compareTo(HighlightSeverity.ERROR) >= 0) {
            return Diagnostic.ERROR;
        }
        if (severity.compareTo(HighlightSeverity.WARNING) >= 0) {
            return Diagnostic.WARNING;
        }
        if (severity.compareTo(HighlightSeverity.WEAK_WARNING) >= 0) {
            return Diagnostic.INFORMATION;
        }
        return 0;
    }
}
