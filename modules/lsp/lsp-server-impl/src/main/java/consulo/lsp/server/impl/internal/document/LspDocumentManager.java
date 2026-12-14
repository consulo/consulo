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
import consulo.codeEditor.EditorFactory;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspTextDiff;
import consulo.lsp.server.impl.internal.LspClient;
import consulo.lsp.server.impl.internal.protocol.ApplyWorkspaceEditParams;
import consulo.lsp.server.impl.internal.protocol.DidChangeTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidCloseTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidOpenTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.DidSaveTextDocumentParams;
import consulo.lsp.server.impl.internal.protocol.FileMovedParams;
import consulo.lsp.server.impl.internal.protocol.TextDocumentContentChangeEvent;
import consulo.lsp.server.impl.internal.protocol.TextDocumentItem;
import consulo.lsp.server.protocol.ChangeAnnotation;
import consulo.lsp.server.protocol.Range;
import consulo.lsp.server.protocol.TextDocumentEdit;
import consulo.lsp.server.protocol.TextEdit;
import consulo.lsp.server.protocol.WorkspaceEdit;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.project.ProjectManager;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the documents of the server equal to what the client has in its editors. What the server changes in them on its
 * own, a quick fix or a refactoring, is pushed to the client, which applies it and sends it back as its own change; a
 * document the client does not have open is saved instead. A refactoring the user confirms pushes all it changes, the
 * documents the client does not have open too, as edits the user confirms; once the client answers, the server takes its
 * text, so what the user rejected is undone on the server as well.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspDocumentManager {
    private static final Logger LOG = Logger.getInstance(LspDocumentManager.class);

    private static final String CONFIRMATION_ID = "consulo.refactoring";

    private final Application myApplication;
    private final UIAccess myUIAccess;
    private final LspClient myClient;
    private final boolean myClientWatch;
    private final Map<String, LspOpenDocument> myDocuments = new ConcurrentHashMap<>();
    private final LspEditorManager myEditorManager = new LspEditorManager();
    private final LspInplaceRenames myInplaceRenames;
    private final Set<Document> myUnsavedDocuments = new LinkedHashSet<>();

    private final Set<LspOpenDocument> myChangedDocuments = new LinkedHashSet<>();
    // documents open in the client at a place their file was moved from: they went to the new place once, and push no more
    private final Set<LspOpenDocument> myMovedDocuments = new HashSet<>();
    private final Map<Document, String> myConfirmedElsewhere = new LinkedHashMap<>();
    private @Nullable LocalizeValue myConfirmation;
    private boolean myPushScheduled;
    private boolean myPushing;
    private boolean myChangedWhilePushing;
    // who waits for the changes of the server to be applied by the client
    private final List<CompletableFuture<?>> myPushWaiters = new ArrayList<>();

    private boolean mySyncing;

    public LspDocumentManager(Application application, UIAccess uiAccess, LspClient client, boolean clientWatch, Disposable disposable) {
        myApplication = application;
        myUIAccess = uiAccess;
        myClient = client;
        myClientWatch = clientWatch;
        myInplaceRenames = new LspInplaceRenames(this, client, uiAccess, disposable);
        // the client owns the text of its documents and loads the changes of their files on disk itself - a server has
        // nobody to ask which text to keep
        application.getInstance(FileDocumentManager.class)
            .overrideConflictResolution(FileDocumentManager.ConflictResolution.KEEP_MEMORY_CHANGES, disposable);
        Disposer.register(disposable, this::releaseAll);
        application.getInstance(EditorFactory.class).getEventMulticaster().addDocumentListener(new DocumentListener() {
            @Override
            public void beforeDocumentChange(DocumentEvent event) {
                changingElsewhere(event.getDocument());
            }

            @Override
            public void documentChanged(DocumentEvent event) {
                changedElsewhere(event.getDocument());
            }
        }, disposable);
    }

    public @Nullable LspOpenDocument getDocument(VirtualFile file) {
        for (LspOpenDocument openDocument : myDocuments.values()) {
            if (openDocument.getFile().equals(file)) {
                return openDocument;
            }
        }
        return null;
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
        myInplaceRenames.follow(project);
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
        }).thenCompose(ignored -> LspActions.run(project, Coroutine.first(UIAction.<Object, CompletableFuture<Boolean>>apply(input -> {
            Document document = FileDocumentManager.getInstance().getDocument(file);
            if (document == null) {
                return CompletableFuture.completedFuture(Boolean.TRUE);
            }
            CompletableFuture<Boolean> opened = myEditorManager.open(openDocument, document);
            if (text != null) {
                document.putUserData(LspOpenDocument.KEY, openDocument);
                follow(openDocument, document);
            }
            return opened;
        })))).thenCompose(opened -> opened);
    }

    public CompletableFuture<?> didChange(DidChangeTextDocumentParams params) {
        LspOpenDocument openDocument = myDocuments.get(params.textDocument.uri);
        if (openDocument == null || !openDocument.getFile().isInLocalFileSystem()) {
            return CompletableFuture.completedFuture(null);
        }

        int version = params.textDocument.version;
        List<TextDocumentContentChangeEvent> changes = params.contentChanges;
        return LspActions.run(openDocument.getProject(), Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
            Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
            if (document == null) {
                return Boolean.TRUE;
            }

            String clientText = openDocument.getClientText();
            if (clientText == null) {
                clientText = document.getText();
            }
            for (TextDocumentContentChangeEvent change : changes) {
                String text = StringUtil.convertLineSeparators(change.text);
                Range range = change.range;
                if (range == null) {
                    clientText = text;
                }
                else {
                    int start = LspPositions.toOffset(clientText, range.start);
                    int end = LspPositions.toOffset(clientText, range.end);
                    clientText = clientText.substring(0, Math.min(start, end)) + text + clientText.substring(Math.max(start, end));
                }
            }
            openDocument.setClientText(clientText);
            openDocument.setVersion(version);

            // while the client applies what was pushed, its changes may not have it yet: they are taken once it answers
            if (!myPushing) {
                takeClientText(openDocument, document);
            }
            return Boolean.TRUE;
        })));
    }

    public CompletableFuture<?> didClose(DidCloseTextDocumentParams params) {
        LspOpenDocument openDocument = myDocuments.remove(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(null);
        }

        return LspActions.run(openDocument.getProject(), Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
            release(openDocument);
            return Boolean.TRUE;
        })));
    }

    /**
     * For a client which does not tell what changed on disk, and so does not load such a change into its own text either:
     * the files are right, and not the texts it sent.
     *
     * @return completes once the documents of the client have the texts of their files
     */
    public CompletableFuture<?> takeTextsOfFiles() {
        if (myDocuments.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(() -> {
            for (LspOpenDocument openDocument : myDocuments.values()) {
                takeTextOfFile(openDocument);
            }
        }, myUIAccess);
    }

    @RequiredUIAccess
    private void takeTextOfFile(LspOpenDocument openDocument) {
        VirtualFile file = openDocument.getFile();
        Document document = file.isValid() && file.isInLocalFileSystem() && !openDocument.getProject().isDisposed()
            ? FileDocumentManager.getInstance().getCachedDocument(file)
            : null;
        // without the text of the client the document is still being opened
        if (document == null || openDocument.getClientText() == null) {
            return;
        }

        String text;
        try {
            text = loadText(file);
        }
        catch (IOException e) {
            LOG.warn("Cannot read " + file.getPath(), e);
            return;
        }
        openDocument.setClientText(text);
        if (!StringUtil.equals(document.getCharsSequence(), text)) {
            takeClientText(openDocument, document);
            markSaved(openDocument);
        }
    }

    /**
     * The client is gone without closing its documents: they are released as if it had, so that the server saves and
     * reloads them again - the unsaved text of the client goes with the client.
     */
    private void releaseAll() {
        List<LspOpenDocument> documents = new ArrayList<>(myDocuments.values());
        myDocuments.clear();
        if (!documents.isEmpty()) {
            myUIAccess.give(() -> documents.forEach(this::release));
        }
    }

    @RequiredUIAccess
    private void release(LspOpenDocument openDocument) {
        Disposer.dispose(openDocument.getDisposable());
        myMovedDocuments.remove(openDocument);
        if (openDocument.getProject().isDisposed()) {
            return;
        }
        myEditorManager.close(openDocument);
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        if (document != null && LspOpenDocument.of(document) == openDocument) {
            document.putUserData(LspOpenDocument.KEY, null);
        }
        // a file moved by the server is open at its new place as well, with the text the client has there
        if (getDocument(openDocument.getFile()) == null) {
            reloadFromDisk(openDocument);
        }
    }

    /**
     * The client saved the document: what is on disk now is the text the server has, so the document of the server is saved
     * as well - without writing it, the client did that.
     */
    public CompletableFuture<?> didSave(DidSaveTextDocumentParams params) {
        LspOpenDocument openDocument = myDocuments.get(params.textDocument.uri);
        if (openDocument == null || !openDocument.getFile().isInLocalFileSystem()) {
            return CompletableFuture.completedFuture(null);
        }

        VirtualFile file = openDocument.getFile();
        CompletableFuture<Object> refreshed = new CompletableFuture<>();
        RefreshQueue.getInstance().refresh(true, false, () -> refreshed.complete(file), file);
        return refreshed.thenCompose(ignored -> LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, Boolean>apply(input -> {
                markSaved(openDocument);
                return Boolean.TRUE;
            }))
        ));
    }

    @RequiredUIAccess
    private void markSaved(LspOpenDocument openDocument) {
        if (!isOpen(openDocument)) {
            return;
        }

        VirtualFile file = openDocument.getFile();
        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        Document document = fileDocumentManager.getCachedDocument(file);
        if (document == null || !fileDocumentManager.isDocumentUnsaved(document)) {
            return;
        }

        String saved;
        try {
            saved = loadText(file);
        }
        catch (IOException e) {
            LOG.warn("Cannot read the saved " + file.getPath(), e);
            return;
        }

        // a change of the client which did not come yet: the document is saved once it did, with the next save
        if (!StringUtil.equals(document.getCharsSequence(), saved)) {
            return;
        }

        openDocument.setClientSaved(true);
        try {
            fileDocumentManager.saveDocument(document);
        }
        finally {
            openDocument.setClientSaved(false);
        }
    }

    private static String loadText(VirtualFile file) throws IOException {
        byte[] bytes = file.contentsToByteArray();
        byte[] bom = file.getBOM();
        int offset = bom != null && bytes.length >= bom.length ? bom.length : 0;
        Charset charset = file.getCharset();
        return StringUtil.convertLineSeparators(new String(bytes, offset, bytes.length - offset, charset));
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
                sync(project, () -> change.apply(document));
            }
            return Boolean.TRUE;
        })));
    }

    /**
     * Applies a change of the client, which is not pushed back to it.
     */
    @RequiredUIAccess
    private void sync(Project project, Runnable change) {
        mySyncing = true;
        try {
            CommandProcessor.getInstance().newCommand().project(project).inWriteAction().run(change);
        }
        finally {
            mySyncing = false;
        }
    }

    @RequiredUIAccess
    private void takeClientText(LspOpenDocument openDocument, Document document) {
        String clientText = openDocument.getClientText();
        LspTextDiff diff = clientText == null ? null : LspTextDiff.of(document.getText(), clientText);
        if (diff != null) {
            sync(openDocument.getProject(), () -> document.replaceString(diff.start(), diff.oldEnd(), diff.newFragment()));
        }
    }

    @RequiredUIAccess
    private void follow(LspOpenDocument openDocument, Document document) {
        openDocument.setClientText(document.getText());
        document.addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                if (mySyncing) {
                    return;
                }
                takeConfirmation();
                myChangedDocuments.add(openDocument);
                schedulePush();
            }
        }, openDocument.getDisposable());
    }

    /**
     * A refactoring the user confirms is running: what it changes is pushed for confirmation.
     */
    @RequiredUIAccess
    private void takeConfirmation() {
        LocalizeValue confirmation = myApplication.getUserData(LspRefactoringPreviewHandler.CONFIRMATION);
        if (confirmation != null) {
            myConfirmation = confirmation;
        }
    }

    @RequiredUIAccess
    private void schedulePush() {
        if (myPushing) {
            myChangedWhilePushing = true;
        }
        else if (!myPushScheduled) {
            myPushScheduled = true;
            myUIAccess.execute(this::push);
        }
    }

    /**
     * @return completed once what the server changed in the documents so far has been applied by the client, or saved
     * when the client does not have the document open
     */
    public CompletableFuture<?> whenPushed() {
        CompletableFuture<Void> result = new CompletableFuture<>();
        myUIAccess.execute(() -> {
            if (isPushed()) {
                result.complete(null);
            }
            else {
                myPushWaiters.add(result);
            }
        });
        return result;
    }

    private boolean isPushed() {
        synchronized (myUnsavedDocuments) {
            if (!myUnsavedDocuments.isEmpty()) {
                return false;
            }
        }
        return !myPushing && !myPushScheduled && myChangedDocuments.isEmpty() && myConfirmedElsewhere.isEmpty();
    }

    private void completePushWaiters() {
        if (!isPushed() || myPushWaiters.isEmpty()) {
            return;
        }
        List<CompletableFuture<?>> waiters = List.copyOf(myPushWaiters);
        myPushWaiters.clear();
        for (CompletableFuture<?> waiter : waiters) {
            waiter.complete(null);
        }
    }

    /**
     * Sends the client, in one edit, what the server changed in the documents since it last took their texts from the
     * client.
     */
    @RequiredUIAccess
    private void push() {
        myPushScheduled = false;
        if (myPushing) {
            myChangedWhilePushing = true;
            return;
        }

        LocalizeValue confirmation = myConfirmation;
        myConfirmation = null;
        List<LspOpenDocument> openDocuments = List.copyOf(myChangedDocuments);
        myChangedDocuments.clear();
        Map<Document, String> elsewhere = new LinkedHashMap<>(myConfirmedElsewhere);
        myConfirmedElsewhere.clear();

        Map<String, List<TextEdit>> edits = new LinkedHashMap<>();
        Map<String, String> moved = new LinkedHashMap<>();
        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        for (LspOpenDocument openDocument : openDocuments) {
            String movedUri = movedUri(openDocument);
            if (movedUri != null) {
                pushMoved(openDocument, movedUri, edits, moved);
                continue;
            }
            if (!myClientWatch) {
                // most likely the document was just loaded from its file again, and the client needs no edit for that
                takeTextOfFile(openDocument);
            }
            String clientText = openDocument.getClientText();
            Document document = fileDocumentManager.getCachedDocument(openDocument.getFile());
            if (clientText != null && document != null && isOpen(openDocument)) {
                List<TextEdit> documentEdits = LspTextDiff.edits(clientText, document.getText());
                if (!documentEdits.isEmpty()) {
                    edits.put(openDocument.getUri(), documentEdits);
                }
            }
        }
        for (Map.Entry<Document, String> entry : elsewhere.entrySet()) {
            VirtualFile file = fileDocumentManager.getFile(entry.getKey());
            if (file == null) {
                continue;
            }
            List<TextEdit> documentEdits = LspTextDiff.edits(entry.getValue(), entry.getKey().getText());
            if (!documentEdits.isEmpty()) {
                edits.put(file.toNioPath().toUri().toString(), documentEdits);
            }
        }
        if (edits.isEmpty()) {
            completePushWaiters();
            return;
        }

        ApplyWorkspaceEditParams params = new ApplyWorkspaceEditParams();
        if (confirmation == null) {
            params.edit.changes = edits;
        }
        else {
            params.label = confirmation.get();
            params.edit = confirmedEdit(confirmation, edits);
        }

        myPushing = true;
        myChangedWhilePushing = false;
        myClient.request("workspace/applyEdit", params)
            .whenCompleteAsync((result, error) -> pushed(openDocuments, elsewhere.keySet(), moved, error), myUIAccess);
    }

    /**
     * The uri of the place the file of a document open in the client was moved to by the server - renamed with its class,
     * say - while the client still has it open at the old one, which is gone.
     */
    private @Nullable String movedUri(LspOpenDocument openDocument) {
        VirtualFile file = openDocument.getFile();
        if (!file.isValid() || !file.isInLocalFileSystem() || !isOpen(openDocument)) {
            return null;
        }

        Path openPath;
        try {
            openPath = Path.of(URI.create(openDocument.getUri()));
        }
        catch (RuntimeException e) {
            return null;
        }
        Path path = file.toNioPath();
        return openPath.equals(path) ? null : path.toUri().toString();
    }

    /**
     * The document goes to the client at its new place, where the file still has the text it was saved with: the whole
     * text is replaced there. Once the client opened it there, the document at the old place has nothing more to push.
     */
    @RequiredUIAccess
    private void pushMoved(LspOpenDocument openDocument, String movedUri, Map<String, List<TextEdit>> edits, Map<String, String> moved) {
        VirtualFile file = openDocument.getFile();
        if (!myMovedDocuments.add(openDocument) || getDocument(movedUri) != null) {
            return;
        }

        Document document = FileDocumentManager.getInstance().getCachedDocument(file);
        if (document == null) {
            return;
        }

        String saved;
        try {
            saved = loadText(file);
        }
        catch (IOException e) {
            LOG.warn("Cannot read the moved " + file.getPath(), e);
            return;
        }
        List<TextEdit> documentEdits = LspTextDiff.edits(saved, document.getText());
        if (!documentEdits.isEmpty()) {
            edits.put(movedUri, documentEdits);
        }
        moved.put(openDocument.getUri(), movedUri);
    }

    private static WorkspaceEdit confirmedEdit(LocalizeValue confirmation, Map<String, List<TextEdit>> edits) {
        ChangeAnnotation annotation = new ChangeAnnotation();
        annotation.label = confirmation.get();
        annotation.needsConfirmation = true;

        WorkspaceEdit edit = new WorkspaceEdit();
        edit.changes = null;
        edit.changeAnnotations = Map.of(CONFIRMATION_ID, annotation);
        edit.documentChanges = new ArrayList<>();
        edits.forEach((uri, textEdits) -> {
            TextDocumentEdit documentEdit = new TextDocumentEdit();
            documentEdit.textDocument.uri = uri;
            for (TextEdit textEdit : textEdits) {
                textEdit.annotationId = CONFIRMATION_ID;
                documentEdit.edits.add(textEdit);
            }
            edit.documentChanges.add(documentEdit);
        });
        return edit;
    }

    /**
     * The client applied what was pushed, all of it or what the user kept: the server takes the texts of the client.
     */
    @RequiredUIAccess
    private void pushed(List<LspOpenDocument> openDocuments, Set<Document> elsewhere, Map<String, String> moved, @Nullable Throwable error) {
        myPushing = false;
        if (error != null) {
            LOG.warn("The client did not apply the changes", error);
        }

        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        for (LspOpenDocument openDocument : openDocuments) {
            if (myMovedDocuments.contains(openDocument)) {
                continue;
            }
            Document document = fileDocumentManager.getCachedDocument(openDocument.getFile());
            if (document != null && isOpen(openDocument) && !myChangedDocuments.contains(openDocument)) {
                takeClientText(openDocument, document);
            }
        }
        for (Document document : elsewhere) {
            VirtualFile file = fileDocumentManager.getFile(document);
            // a document the client took an edit for is open there now, and its text came with the open notification
            if (file != null && getDocument(file) == null && fileDocumentManager.isDocumentUnsaved(document)) {
                mySyncing = true;
                try {
                    fileDocumentManager.reloadFromDisk(document);
                }
                finally {
                    mySyncing = false;
                }
            }
        }

        moved.forEach((oldUri, newUri) -> {
            FileMovedParams params = new FileMovedParams();
            params.oldUri = oldUri;
            params.newUri = newUri;
            myClient.notify("consulo/fileMoved", params);
        });

        if (myChangedWhilePushing) {
            schedulePush();
        }
        completePushWaiters();
    }

    private boolean isOpen(LspOpenDocument openDocument) {
        return myDocuments.get(openDocument.getUri()) == openDocument;
    }

    @RequiredUIAccess
    private void changingElsewhere(Document document) {
        if (mySyncing || myApplication.getUserData(LspRefactoringPreviewHandler.CONFIRMATION) == null || !isElsewhere(document)) {
            return;
        }
        myConfirmedElsewhere.putIfAbsent(document, document.getText());
    }

    /**
     * A document the client does not have open is saved when the server changes it, so the client sees the change on disk;
     * unless the user confirms the change, in which case it goes to the client as an edit.
     */
    private void changedElsewhere(Document document) {
        if (mySyncing || !isElsewhere(document)) {
            return;
        }

        if (myConfirmedElsewhere.containsKey(document)) {
            takeConfirmation();
            schedulePush();
            return;
        }

        synchronized (myUnsavedDocuments) {
            if (myUnsavedDocuments.add(document) && myUnsavedDocuments.size() == 1) {
                myUIAccess.execute(this::saveChangedElsewhere);
            }
        }
    }

    private boolean isElsewhere(Document document) {
        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        return file != null && file.isInLocalFileSystem() && getDocument(file) == null;
    }

    @RequiredUIAccess
    private void saveChangedElsewhere() {
        List<Document> documents;
        synchronized (myUnsavedDocuments) {
            documents = List.copyOf(myUnsavedDocuments);
            myUnsavedDocuments.clear();
        }
        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        for (Document document : documents) {
            if (!myConfirmedElsewhere.containsKey(document) && fileDocumentManager.isDocumentUnsaved(document)) {
                fileDocumentManager.saveDocument(document);
            }
        }
        completePushWaiters();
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
