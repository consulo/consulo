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
package consulo.lsp.server.impl.internal.document;

import consulo.application.Application;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.logging.Logger;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.protocol.DidChangeTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidCloseTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidOpenTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.TextDocumentContentChangeEvent;
import consulo.lsp.server.impl.internal.protocol.TextDocumentItem;
import consulo.lsp.server.protocol.Range;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.project.ProjectManager;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the documents of the server equal to what the client has in its editors.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspDocumentManager {
    private static final Logger LOG = Logger.getInstance(LspDocumentManager.class);

    private final Application myApplication;
    private final Map<String, LspOpenDocument> myDocuments = new ConcurrentHashMap<>();
    private final LspEditorManager myEditorManager = new LspEditorManager();

    public LspDocumentManager(Application application) {
        myApplication = application;
    }

    public @Nullable LspOpenDocument getDocument(String uri) {
        return myDocuments.get(uri);
    }

    /**
     * Makes the document known as open before its text is applied, so whatever follows it can already find it.
     */
    public @Nullable LspOpenDocument register(DidOpenTextDocumentParams params) {
        TextDocumentItem item = params.textDocument;

        VirtualFile file = findFile(item.uri);
        if (file == null) {
            LOG.warn("No file for " + item.uri);
            return null;
        }

        Project project = ProjectLocator.getInstance().guessProjectForFile(file);
        if (project == null && !file.isInLocalFileSystem()) {
            // a file of a library belongs to no project by itself, it is looked at from one which is open
            Project[] openProjects = ProjectManager.getInstance().getOpenProjects();
            project = openProjects.length == 0 ? null : openProjects[0];
        }

        if (project == null) {
            LOG.warn("No project for " + item.uri);
            return null;
        }

        LspOpenDocument openDocument = new LspOpenDocument(item.uri, file, project, item.version);
        myDocuments.put(item.uri, openDocument);
        return openDocument;
    }

    public CompletableFuture<?> didOpen(DidOpenTextDocumentParams params) {
        TextDocumentItem item = params.textDocument;

        LspOpenDocument openDocument = myDocuments.get(item.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(null);
        }

        Project project = openDocument.getProject();
        VirtualFile file = openDocument.getFile();

        // the text of a file which is not on disk came from here, there is nothing of the client's to take over
        @Nullable String text = file.isInLocalFileSystem() ? StringUtil.convertLineSeparators(item.text) : null;
        return change(openDocument, document -> {
            if (text == null) {
                return;
            }

            if (!StringUtil.equals(document.getCharsSequence(), text)) {
                document.setText(text);
            }
        }).thenCompose(ignored -> LspActions.run(project, Coroutine.first(UIAction.<Object, Boolean>apply(input -> {
            Document document = FileDocumentManager.getInstance().getDocument(file);
            if (document != null) {
                myEditorManager.open(openDocument, document);
            }
            return Boolean.TRUE;
        }))));
    }

    public CompletableFuture<?> didChange(DidChangeTextDocumentParams params) {
        LspOpenDocument openDocument = myDocuments.get(params.textDocument.uri);
        if (openDocument == null || !openDocument.getFile().isInLocalFileSystem()) {
            return CompletableFuture.completedFuture(null);
        }

        int version = params.textDocument.version;
        List<TextDocumentContentChangeEvent> changes = params.contentChanges;
        return change(openDocument, document -> {
            for (TextDocumentContentChangeEvent change : changes) {
                String text = StringUtil.convertLineSeparators(change.text);
                Range range = change.range;
                if (range == null) {
                    document.setText(text);
                }
                else {
                    int start = LspPositions.toOffset(document, range.start);
                    int end = LspPositions.toOffset(document, range.end);
                    document.replaceString(Math.min(start, end), Math.max(start, end), text);
                }
            }
            openDocument.setVersion(version);
        });
    }

    public CompletableFuture<?> didClose(DidCloseTextDocumentParams params) {
        LspOpenDocument openDocument = myDocuments.remove(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(null);
        }

        return LspActions.run(openDocument.getProject(), Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
            myEditorManager.close(openDocument);
            reloadFromDisk(openDocument);
            return Boolean.TRUE;
        })));
    }

    @RequiredUIAccess
    private static void reloadFromDisk(LspOpenDocument openDocument) {
        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        Document document = fileDocumentManager.getCachedDocument(openDocument.getFile());
        if (document != null && fileDocumentManager.isDocumentUnsaved(document)) {
            fileDocumentManager.reloadFromDisk(document);
        }
    }

    private CompletableFuture<?> change(LspOpenDocument openDocument, DocumentChange change) {
        Project project = openDocument.getProject();
        return LspActions.run(project, Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
            Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
            if (document != null) {
                CommandProcessor.getInstance().newCommand().project(project).inWriteAction().run(() -> change.apply(document));
            }
            return Boolean.TRUE;
        })));
    }

    private @Nullable VirtualFile findFile(String uri) {
        if (uri.startsWith(LspLocations.SCHEME + ":")) {
            return LspLocations.findFile(uri);
        }

        Path path;
        try {
            path = Path.of(URI.create(uri));
        }
        catch (RuntimeException e) {
            return null;
        }

        LocalFileSystem fileSystem = LocalFileSystem.getInstance();
        VirtualFile file = fileSystem.findFileByNioFile(path);
        return file != null ? file : fileSystem.refreshAndFindFileByNioFile(path);
    }
}
