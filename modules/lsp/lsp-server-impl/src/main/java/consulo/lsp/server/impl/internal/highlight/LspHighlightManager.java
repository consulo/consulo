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
import consulo.lsp.server.impl.internal.LspActions;
import consulo.lsp.server.impl.internal.LspClient;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.document.LspPositions;
import consulo.lsp.server.impl.internal.protocol.Diagnostic;
import consulo.lsp.server.impl.internal.protocol.PublishDiagnosticsParams;
import consulo.project.Project;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Follows the code analysis of the projects of the open documents. Whenever a round of it finishes, what it left on
 * a document is told to the client: problems as diagnostics, and that the colours are worth asking for again.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspHighlightManager {
    private static final Logger LOG = Logger.getInstance(LspHighlightManager.class);

    private final LspClient myClient;
    private final Map<String, LspHighlightResult> myResults = new ConcurrentHashMap<>();
    private final Map<String, LspOpenDocument> myDocuments = new ConcurrentHashMap<>();
    private final Set<Project> mySubscribed = ConcurrentHashMap.newKeySet();

    public LspHighlightManager(LspClient client) {
        myClient = client;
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

        PublishDiagnosticsParams params = new PublishDiagnosticsParams();
        params.uri = uri;
        params.version = openDocument.getVersion();
        myClient.notify("textDocument/publishDiagnostics", params);
    }

    private void collect(Project project) {
        if (project.isDisposed()) {
            return;
        }

        for (LspOpenDocument openDocument : myDocuments.values()) {
            if (openDocument.getProject() != project) {
                continue;
            }

            int version = openDocument.getVersion();
            LspHighlightResult previous = myResults.get(openDocument.getUri());
            LspActions.run(project, Coroutine.first(ReadLock.<Object, Optional<LspHighlightResult>>apply(ignored -> read(openDocument, version))))
                .whenComplete((infos, error) -> {
                    if (error != null) {
                        LOG.error("Reading the analysis of " + openDocument.getUri() + " failed", error);
                        return;
                    }

                    if (infos.isEmpty() || openDocument.getVersion() != version) {
                        return;
                    }

                    myClient.request("workspace/inlayHint/refresh", null);
                    myClient.request("workspace/codeLens/refresh", null);

                    LspHighlightResult found = infos.get();
                    if (previous != null && previous.getVersion() == version && previous.getInfos().equals(found.getInfos())) {
                        return;
                    }

                    myResults.put(openDocument.getUri(), found);

                    PublishDiagnosticsParams params = new PublishDiagnosticsParams();
                    params.uri = openDocument.getUri();
                    params.version = version;
                    params.diagnostics = found.getDiagnostics();
                    myClient.notify("textDocument/publishDiagnostics", params);

                    myClient.request("workspace/semanticTokens/refresh", null);
                });
        }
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
