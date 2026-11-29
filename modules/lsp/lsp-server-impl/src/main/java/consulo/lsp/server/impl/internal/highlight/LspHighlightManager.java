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
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.component.ProcessCanceledException;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.internal.DaemonCodeAnalyzerInternal;
import consulo.language.editor.internal.DaemonProgressIndicator;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.psi.PsiDocumentManager;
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
import consulo.ui.UIAction;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Analyses a document shortly after it was opened or changed, and tells the client what was found: problems as
 * diagnostics, and that the colours of the document are worth asking for again.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspHighlightManager {
    private static final Logger LOG = Logger.getInstance(LspHighlightManager.class);

    private static final long DELAY_MILLIS = 300;
    private static final int MAX_ATTEMPTS = 50;

    private final LspClient myClient;
    private final Map<String, LspHighlightResult> myResults = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> myScheduled = new ConcurrentHashMap<>();

    public LspHighlightManager(LspClient client) {
        myClient = client;
    }

    public @Nullable LspHighlightResult getResult(String uri) {
        return myResults.get(uri);
    }

    public void schedule(LspOpenDocument openDocument) {
        schedule(openDocument, 1);
    }

    public void forget(LspOpenDocument openDocument) {
        String uri = openDocument.getUri();
        ScheduledFuture<?> scheduled = myScheduled.remove(uri);
        if (scheduled != null) {
            scheduled.cancel(false);
        }
        myResults.remove(uri);

        PublishDiagnosticsParams params = new PublishDiagnosticsParams();
        params.uri = uri;
        params.version = openDocument.getVersion();
        myClient.notify("textDocument/publishDiagnostics", params);
    }

    private void schedule(LspOpenDocument openDocument, int attempt) {
        ScheduledFuture<?> scheduled = AppExecutorUtil.getAppScheduledExecutorService()
            .schedule(() -> analyze(openDocument, attempt), DELAY_MILLIS, TimeUnit.MILLISECONDS);

        ScheduledFuture<?> previous = myScheduled.put(openDocument.getUri(), scheduled);
        if (previous != null) {
            previous.cancel(false);
        }
    }

    private void analyze(LspOpenDocument openDocument, int attempt) {
        Project project = openDocument.getProject();
        if (project.isDisposed()) {
            return;
        }

        int version = openDocument.getVersion();
        LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> commit(openDocument)))
                .then(ReadLock.<Boolean, List<HighlightInfo>>apply(committed -> committed ? runPasses(openDocument) : List.of()))
        ).whenComplete((infos, error) -> {
            if (error != null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                if (cause instanceof ProcessCanceledException) {
                    if (attempt < MAX_ATTEMPTS) {
                        schedule(openDocument, attempt + 1);
                    }
                }
                else {
                    LOG.error("Analysis of " + openDocument.getUri() + " failed", cause);
                }
                return;
            }

            if (openDocument.getVersion() != version) {
                return;
            }

            myResults.put(openDocument.getUri(), new LspHighlightResult(version, infos));
            publish(openDocument, version, infos);
            myClient.request("workspace/semanticTokens/refresh", null);
        });
    }

    private static Boolean commit(LspOpenDocument openDocument) {
        Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
        if (document == null) {
            return Boolean.FALSE;
        }
        PsiDocumentManager.getInstance(openDocument.getProject()).commitDocument(document);
        return Boolean.TRUE;
    }

    @RequiredReadAction
    private static List<HighlightInfo> runPasses(LspOpenDocument openDocument) {
        Project project = openDocument.getProject();
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        PsiFile psiFile = PsiManager.getInstance(project).findFile(openDocument.getFile());
        if (document == null || psiFile == null) {
            return List.of();
        }

        DaemonProgressIndicator indicator = new DaemonProgressIndicator();
        return ProgressManager.getInstance()
            .runProcess(() -> DaemonCodeAnalyzerInternal.getInstanceEx(project).runMainPasses(psiFile, document, indicator), indicator);
    }

    private void publish(LspOpenDocument openDocument, int version, List<HighlightInfo> infos) {
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        if (document == null) {
            return;
        }

        PublishDiagnosticsParams params = new PublishDiagnosticsParams();
        params.uri = openDocument.getUri();
        params.version = version;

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
            params.diagnostics.add(diagnostic);
        }

        myClient.notify("textDocument/publishDiagnostics", params);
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
