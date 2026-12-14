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
package consulo.lsp.test;

import com.google.gson.JsonObject;
import consulo.application.ReadAction;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.lsp.server.impl.internal.LspFrontendServices;
import consulo.lsp.server.impl.internal.LspServerOptions;
import consulo.lsp.server.impl.internal.transport.LspSocketServer;
import consulo.project.Project;
import consulo.project.internal.ProjectConfigurationTracker;
import consulo.undoRedo.CommandProcessor;
import org.eclipse.lsp4j.ApplyWorkspaceEditParams;
import org.eclipse.lsp4j.ApplyWorkspaceEditResponse;
import org.eclipse.lsp4j.ClientCapabilities;
import org.eclipse.lsp4j.Diagnostic;
import org.eclipse.lsp4j.DiagnosticCapabilities;
import org.eclipse.lsp4j.DiagnosticSeverity;
import org.eclipse.lsp4j.DiagnosticWorkspaceCapabilities;
import org.eclipse.lsp4j.DidChangeTextDocumentParams;
import org.eclipse.lsp4j.DidCloseTextDocumentParams;
import org.eclipse.lsp4j.DidOpenTextDocumentParams;
import org.eclipse.lsp4j.DocumentDiagnosticParams;
import org.eclipse.lsp4j.DocumentDiagnosticReport;
import org.eclipse.lsp4j.FoldingRange;
import org.eclipse.lsp4j.FoldingRangeRequestParams;
import org.eclipse.lsp4j.InitializeParams;
import org.eclipse.lsp4j.InitializeResult;
import org.eclipse.lsp4j.InitializedParams;
import org.eclipse.lsp4j.MessageActionItem;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.RelatedFullDocumentDiagnosticReport;
import org.eclipse.lsp4j.SemanticTokens;
import org.eclipse.lsp4j.SemanticTokensDelta;
import org.eclipse.lsp4j.SemanticTokensDeltaParams;
import org.eclipse.lsp4j.SemanticTokensEdit;
import org.eclipse.lsp4j.SemanticTokensParams;
import org.eclipse.lsp4j.ShowMessageRequestParams;
import org.eclipse.lsp4j.TextDocumentClientCapabilities;
import org.eclipse.lsp4j.TextDocumentContentChangeEvent;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.TextDocumentItem;
import org.eclipse.lsp4j.TextDocumentSyncKind;
import org.eclipse.lsp4j.TextEdit;
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier;
import org.eclipse.lsp4j.WorkspaceClientCapabilities;
import org.eclipse.lsp4j.jsonrpc.Launcher;
import org.eclipse.lsp4j.jsonrpc.ResponseErrorException;
import org.eclipse.lsp4j.jsonrpc.messages.Either;
import org.eclipse.lsp4j.jsonrpc.services.JsonRequest;
import org.eclipse.lsp4j.launch.LSPLauncher;
import org.eclipse.lsp4j.services.LanguageClient;
import org.eclipse.lsp4j.services.LanguageServer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.net.InetAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Drives the language server over a real socket with an independent client implementation: handshake, document
 * synchronisation, and a request answered from the synchronised text.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessProjectExtension.class)
public class LspServerTest {
    private static final long TIMEOUT_SECONDS = 65;

    private static final String ON_DISK = "class Item {}\n";
    private static final String OPENED = "class Item {\n  \"body\"\n}\n";

    @Test
    public void requestBeforeInitializeIsRejected(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);

        try (Connection connection = Connection.open(fixture.getProject())) {
            FoldingRangeRequestParams params = new FoldingRangeRequestParams(new TextDocumentIdentifier(uri(fixture)));

            assertThatThrownBy(() -> get(connection.server().getTextDocumentService().foldingRange(params)))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(ResponseErrorException.class);
        }
    }

    @Test
    public void documentSyncFeedsRequests(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        try (Connection connection = Connection.open(fixture.getProject())) {
            LanguageServer server = connection.server();

            InitializeResult result = get(server.initialize(new InitializeParams()));
            assertThat(result.getCapabilities().getPositionEncoding()).isEqualTo("utf-16");
            assertThat(result.getCapabilities().getTextDocumentSync().getRight().getChange()).isEqualTo(TextDocumentSyncKind.Incremental);
            assertThat(result.getCapabilities().getFoldingRangeProvider().getLeft()).isTrue();
            assertThat(String.valueOf(result.getCapabilities().getExperimental()))
                .as("the methods contributed by extensions are announced")
                .contains("consulo/runFromContext", "consulo/run/input", "consulo/run/stop");
            server.initialized(new InitializedParams());

            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, OPENED)));

            List<FoldingRange> opened = foldingRanges(server, uri);
            assertThat(documentText(fixture)).as("the text of the client replaces what is on disk").isEqualTo(OPENED);
            assertThat(opened).hasSize(1);
            assertThat(opened.get(0).getStartLine()).isEqualTo(0);
            assertThat(opened.get(0).getEndLine()).isEqualTo(2);

            TextDocumentContentChangeEvent insertLines = new TextDocumentContentChangeEvent(
                new Range(new Position(1, 8), new Position(1, 8)),
                "\r\n  \"more\""
            );
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 2), List.of(insertLines)));

            List<FoldingRange> changed = foldingRanges(server, uri);
            assertThat(documentText(fixture))
                .as("an incremental change lands at its range, with line separators normalised")
                .isEqualTo("class Item {\n  \"body\"\n  \"more\"\n}\n");
            assertThat(changed).hasSize(1);
            assertThat(changed.get(0).getEndLine()).isEqualTo(3);

            TextDocumentContentChangeEvent joinLines = new TextDocumentContentChangeEvent(
                new Range(new Position(0, 12), new Position(3, 0)),
                ""
            );
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 3), List.of(joinLines)));

            assertThat(foldingRanges(server, uri)).as("a region on one line is not a folding range").isEmpty();
            assertThat(documentText(fixture)).isEqualTo("class Item {}\n");

            server.getTextDocumentService().didClose(new DidCloseTextDocumentParams(new TextDocumentIdentifier(uri)));
            assertThat(foldingRanges(server, uri)).as("a closed document is not served").isEmpty();

            get(server.shutdown());
            server.exit();
        }
    }

    @Test
    public void dumbWaitHoldsRequestsUntilProjectIsConfigured(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        CompletableFuture<Boolean> activity = new CompletableFuture<>();
        try (Connection connection = Connection.open(fixture.getProject(), new LspServerOptions(true, true))) {
            LanguageServer server = connection.server();
            get(server.initialize(new InitializeParams()));
            server.initialized(new InitializedParams());

            fixture.getProject().getInstance(ProjectConfigurationTracker.class).track(activity);
            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, OPENED)));

            CompletableFuture<List<FoldingRange>> ranges =
                server.getTextDocumentService().foldingRange(new FoldingRangeRequestParams(new TextDocumentIdentifier(uri)));
            assertThatThrownBy(() -> ranges.get(1, TimeUnit.SECONDS))
                .as("not answered while the project is being set up")
                .isInstanceOf(TimeoutException.class);

            activity.complete(Boolean.TRUE);
            assertThat(get(ranges)).hasSize(1);
        }
        finally {
            activity.complete(Boolean.TRUE);
        }
    }

    @Test
    public void semanticTokensComeFromTheLexer(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        try (Connection connection = Connection.open(fixture.getProject())) {
            LanguageServer server = connection.server();

            InitializeResult result = get(server.initialize(new InitializeParams()));
            List<String> tokenTypes = result.getCapabilities().getSemanticTokensProvider().getLegend().getTokenTypes();
            int keyword = tokenTypes.indexOf("keyword");
            int string = tokenTypes.indexOf("string");
            assertThat(keyword).isNotNegative();
            assertThat(string).isNotNegative();
            server.initialized(new InitializedParams());

            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, OPENED)));

            SemanticTokens tokens = semanticTokens(server, uri);
            assertThat(decode(tokens.getData()))
                .as("the keyword on the first line, then the string on the second")
                .contains(token(0, 0, 5, keyword), token(1, 2, 6, string));
        }
    }

    @Test
    public void analysisColoursSurviveAnEdit(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        try (Connection connection = Connection.open(fixture.getProject())) {
            LanguageServer server = connection.server();

            InitializeResult result = get(server.initialize(new InitializeParams()));
            int classType = result.getCapabilities().getSemanticTokensProvider().getLegend().getTokenTypes().indexOf("class");
            assertThat(classType).isNotNegative();
            server.initialized(new InitializedParams());

            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, OPENED)));
            connection.client().nextDiagnostics();

            assertThat(decode(semanticTokens(server, uri).getData()))
                .as("the name of the class is coloured by the analysis")
                .contains(token(0, 6, 4, classType));

            TextDocumentContentChangeEvent insertLine = new TextDocumentContentChangeEvent(
                new Range(new Position(0, 0), new Position(0, 0)),
                "\n"
            );
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 2), List.of(insertLine)));

            assertThat(decode(semanticTokens(server, uri).getData()))
                .as("the colour of the analysis moves with the edit and does not wait for the next round")
                .contains(token(1, 6, 4, classType));
        }
    }

    @Test
    public void semanticTokensAreAnsweredAsDelta(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        try (Connection connection = Connection.open(fixture.getProject())) {
            LanguageServer server = connection.server();

            InitializeResult result = get(server.initialize(new InitializeParams()));
            assertThat(result.getCapabilities().getSemanticTokensProvider().getFull().getRight().getDelta()).isTrue();
            server.initialized(new InitializedParams());

            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, OPENED)));
            connection.client().nextDiagnostics();

            SemanticTokens before = semanticTokens(server, uri);
            assertThat(before.getResultId()).isNotNull();

            TextDocumentContentChangeEvent extendString = new TextDocumentContentChangeEvent(
                new Range(new Position(1, 7), new Position(1, 7)),
                "y"
            );
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 2), List.of(extendString)));

            Either<SemanticTokens, SemanticTokensDelta> answer = get(server.getTextDocumentService()
                .semanticTokensFullDelta(new SemanticTokensDeltaParams(new TextDocumentIdentifier(uri), before.getResultId())));
            assertThat(answer.isRight()).as("the client has the tokens answered last, so only what changed comes").isTrue();
            SemanticTokensDelta delta = answer.getRight();
            assertThat(delta.getEdits()).hasSize(1);
            assertThat(delta.getEdits().get(0).getData()).as("only the token of the string changed").hasSize(5);

            List<Integer> applied = new ArrayList<>(before.getData());
            for (SemanticTokensEdit edit : delta.getEdits()) {
                List<Integer> range = applied.subList(edit.getStart(), edit.getStart() + edit.getDeleteCount());
                range.clear();
                range.addAll(edit.getData() == null ? List.of() : edit.getData());
            }
            assertThat(applied).isEqualTo(semanticTokens(server, uri).getData());

            Either<SemanticTokens, SemanticTokensDelta> unknown = get(server.getTextDocumentService()
                .semanticTokensFullDelta(new SemanticTokensDeltaParams(new TextDocumentIdentifier(uri), "unknown")));
            assertThat(unknown.isLeft()).as("tokens the server does not know are answered in full").isTrue();
        }
    }

    private static SemanticTokens semanticTokens(LanguageServer server, String uri) throws Exception {
        return get(server.getTextDocumentService().semanticTokensFull(new SemanticTokensParams(new TextDocumentIdentifier(uri))));
    }

    /**
     * @return the tokens at their lines and columns, as {@link #token}
     */
    private static List<String> decode(List<Integer> data) {
        List<String> tokens = new ArrayList<>();
        int line = 0;
        int character = 0;
        for (int i = 0; i + 4 < data.size(); i += 5) {
            line += data.get(i);
            character = data.get(i) == 0 ? character + data.get(i + 1) : data.get(i + 1);
            tokens.add(token(line, character, data.get(i + 2), data.get(i + 3)));
        }
        return tokens;
    }

    private static String token(int line, int character, int length, int type) {
        return line + ":" + character + " length " + length + " type " + type;
    }

    @Test
    public void analysisIsPublishedAsDiagnostics(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        try (Connection connection = Connection.open(fixture.getProject())) {
            LanguageServer server = connection.server();
            get(server.initialize(new InitializeParams()));
            server.initialized(new InitializedParams());

            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, "class Item {\n  class\n}\n")));

            PublishDiagnosticsParams published = connection.client().nextDiagnostics();
            assertThat(published.getUri()).isEqualTo(uri);
            assertThat(published.getVersion()).isEqualTo(1);
            assertThat(published.getDiagnostics())
                .extracting(diagnostic -> diagnostic.getMessage().getLeft())
                .containsExactly("Identifier expected");
            Diagnostic error = published.getDiagnostics().get(0);
            assertThat(error.getSeverity()).isEqualTo(DiagnosticSeverity.Error);
            assertThat(error.getRange().getStart().getLine()).as("the error sits after the keyword on the second line").isEqualTo(1);

            TextDocumentContentChangeEvent declareClass = new TextDocumentContentChangeEvent(
                new Range(new Position(1, 0), new Position(2, 0)),
                ""
            );
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 2), List.of(declareClass)));

            PublishDiagnosticsParams republished = connection.client().nextDiagnostics();
            assertThat(republished.getVersion()).isEqualTo(2);
            assertThat(republished.getDiagnostics()).as("the error goes with the broken line").isEmpty();
        }
    }

    @Test
    public void aClientWhichPullsDiagnosticsIsAnsweredAndNotPushed(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        try (Connection connection = Connection.open(fixture.getProject())) {
            LanguageServer server = connection.server();
            InitializeResult initialized = get(server.initialize(pullingDiagnostics()));
            server.initialized(new InitializedParams());
            assertThat(initialized.getCapabilities().getDiagnosticProvider()).isNotNull();
            assertThat(initialized.getCapabilities().getDiagnosticProvider().isInterFileDependencies()).isTrue();

            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, "class Item {\n  class\n}\n")));

            RelatedFullDocumentDiagnosticReport broken = pullDiagnostics(server, uri, null).getRelatedFullDocumentDiagnosticReport();
            assertThat(broken).as("the first pull gets all the problems").isNotNull();
            assertThat(broken.getItems())
                .extracting(diagnostic -> diagnostic.getMessage().getLeft())
                .containsExactly("Identifier expected");
            assertThat(broken.getResultId()).isNotEmpty();

            DocumentDiagnosticReport again = pullDiagnostics(server, uri, broken.getResultId());
            assertThat(again.isRelatedUnchangedDocumentDiagnosticReport()).as("nothing changed since the result the client has").isTrue();
            assertThat(again.getRelatedUnchangedDocumentDiagnosticReport().getResultId()).isEqualTo(broken.getResultId());

            TextDocumentContentChangeEvent declareClass = new TextDocumentContentChangeEvent(
                new Range(new Position(1, 0), new Position(2, 0)),
                ""
            );
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 2), List.of(declareClass)));

            RelatedFullDocumentDiagnosticReport fixed = pullDiagnostics(server, uri, broken.getResultId()).getRelatedFullDocumentDiagnosticReport();
            assertThat(fixed).as("the edit changed the problems").isNotNull();
            assertThat(fixed.getItems()).as("the problems of the version after the edit").isEmpty();
            assertThat(fixed.getResultId()).isNotEqualTo(broken.getResultId());

            DocumentDiagnosticReport stillFixed = pullDiagnostics(server, uri, fixed.getResultId());
            assertThat(stillFixed.isRelatedUnchangedDocumentDiagnosticReport()).isTrue();

            connection.client().forgetRefreshes();
            TextDocumentContentChangeEvent breakAgain = new TextDocumentContentChangeEvent(
                new Range(new Position(1, 0), new Position(1, 0)),
                "  class\n"
            );
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 3), List.of(breakAgain)));
            connection.client().awaitDiagnosticsRefresh();

            assertThat(connection.client().publishedDiagnostics()).as("a client which pulls gets nothing pushed").isEmpty();
        }
    }

    @Test
    public void serverChangesArePushedToTheClient(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);
        Project project = fixture.getProject();

        try (Connection connection = Connection.open(project)) {
            LanguageServer server = connection.server();
            get(server.initialize(new InitializeParams()));
            server.initialized(new InitializedParams());

            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, OPENED)));
            foldingRanges(server, uri);

            Document document = fixture.getDocument();
            get(CompletableFuture.runAsync(
                () -> CommandProcessor.getInstance()
                    .newCommand()
                    .project(project)
                    .inWriteAction()
                    .run(() -> document.insertString(0, "\"head\"\n")),
                project.getUIAccess()
            ));

            ApplyWorkspaceEditParams pushed = connection.client().nextEdit();
            List<TextEdit> edits = pushed.getEdit().getChanges().get(uri);
            assertThat(edits).as("the change of the server goes to the client as an edit of its text").hasSize(1);
            TextEdit edit = edits.get(0);
            assertThat(edit.getRange()).isEqualTo(new Range(new Position(0, 0), new Position(0, 0)));
            assertThat(edit.getNewText()).isEqualTo("\"head\"\n");

            TextDocumentContentChangeEvent echo = new TextDocumentContentChangeEvent(edit.getRange(), edit.getNewText());
            server.getTextDocumentService()
                .didChange(new DidChangeTextDocumentParams(new VersionedTextDocumentIdentifier(uri, 2), List.of(echo)));
            foldingRanges(server, uri);

            assertThat(documentText(fixture))
                .as("the client sending the pushed edit back as its change does not apply it twice")
                .isEqualTo("\"head\"\n" + OPENED);
        }
    }

    @Test
    public void aTemplateIsExpandedToASnippetWhichFollowsTheValuesOfTheUser(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("some.sand", ON_DISK);
        String uri = uri(fixture);

        try (Connection connection = Connection.open(fixture.getProject())) {
            LanguageServer server = connection.server();
            get(server.initialize(pullingDiagnostics()));
            server.initialized(new InitializedParams());
            String text = "class Item {}\npick\n";
            server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(new TextDocumentItem(uri, "sand", 1, text)));

            Range key = new Range(new Position(1, 0), new Position(1, 4));
            JsonObject expansion = expandTemplate(connection, uri, key, Map.of());
            assertThat(expansion.get("snippet").getAsString())
                .as("the variables have their values, the order is the one of the template, the variants are the choices")
                .isEqualTo("${2:One} = ${1|one,two|};${0}");
            assertThat(expansion.getAsJsonArray("stops"))
                .extracting(stop -> stop.getAsJsonObject().get("name").getAsString())
                .containsExactly("VALUE", "NAME");

            JsonObject followed = expandTemplate(connection, uri, key, Map.of("VALUE", "two"));
            assertThat(followed.get("snippet").getAsString())
                .as("the name follows the value the user gave")
                .isEqualTo("${1:Two} = two;${0}");

            // answered once the analysis finished, so that it does not run while the document is closed
            pullDiagnostics(server, uri, null);
            assertThat(documentText(fixture)).as("the client inserts the snippet, not the server").isEqualTo(text);
        }
    }

    private static InitializeParams pullingDiagnostics() {
        TextDocumentClientCapabilities textDocument = new TextDocumentClientCapabilities();
        textDocument.setDiagnostic(new DiagnosticCapabilities());
        WorkspaceClientCapabilities workspace = new WorkspaceClientCapabilities();
        workspace.setDiagnostics(new DiagnosticWorkspaceCapabilities(true));
        InitializeParams params = new InitializeParams();
        params.setCapabilities(new ClientCapabilities(workspace, textDocument, null));
        return params;
    }

    private static JsonObject expandTemplate(Connection connection, String uri, Range range, Map<String, String> values)
        throws Exception {
        Map<String, Object> params = Map.of("uri", uri, "range", range, "key", "pick", "group", "Sand", "values", values);
        return get(connection.server().expandTemplate(params));
    }

    private static List<FoldingRange> foldingRanges(LanguageServer server, String uri) throws Exception {
        return get(server.getTextDocumentService().foldingRange(new FoldingRangeRequestParams(new TextDocumentIdentifier(uri))));
    }

    private static DocumentDiagnosticReport pullDiagnostics(LanguageServer server, String uri, @Nullable String previousResultId)
        throws Exception {
        DocumentDiagnosticParams params = new DocumentDiagnosticParams(new TextDocumentIdentifier(uri));
        params.setPreviousResultId(previousResultId);
        return get(server.getTextDocumentService().diagnostic(params));
    }

    private static String documentText(CodeInsightTestFixture fixture) {
        return ReadAction.compute(() -> fixture.getDocument().getText());
    }

    private static String uri(CodeInsightTestFixture fixture) {
        return fixture.getFile().getVirtualFile().toNioPath().toUri().toString();
    }

    private static <T> T get(CompletableFuture<T> future) throws Exception {
        return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private interface ConsuloServer extends LanguageServer {
        @JsonRequest("consulo/template/expand")
        CompletableFuture<JsonObject> expandTemplate(Map<String, Object> params);
    }

    private record Connection(
        LspSocketServer socketServer,
        Socket socket,
        Future<Void> listening,
        ConsuloServer server,
        RecordingClient client
    )
        implements AutoCloseable {
        static Connection open(Project project) throws Exception {
            return open(project, LspServerOptions.DEFAULT);
        }

        static Connection open(Project project, LspServerOptions options) throws Exception {
            LspSocketServer socketServer =
                new LspSocketServer(project.getApplication(), project.getUIAccess(), LspFrontendServices.NONE, options);
            int port = socketServer.start(0);

            Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
            RecordingClient client = new RecordingClient();
            Launcher<ConsuloServer> launcher = new LSPLauncher.Builder<ConsuloServer>()
                .setLocalService(client)
                .setRemoteInterface(ConsuloServer.class)
                .setInput(socket.getInputStream())
                .setOutput(socket.getOutputStream())
                .create();
            return new Connection(socketServer, socket, launcher.startListening(), launcher.getRemoteProxy(), client);
        }

        @Override
        public void close() throws Exception {
            socket.close();
            listening.cancel(true);

            // the server notices later that the client is gone, and only then lets go of the unsaved text of its documents:
            // a project with such a document does not close
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
            while (FileDocumentManager.getInstance().getUnsavedDocuments().length > 0) {
                assertThat(System.nanoTime()).as("the server released the documents of the client").isLessThan(deadline);
                Thread.sleep(20);
            }
            socketServer.stop();
        }
    }

    private static class RecordingClient implements LanguageClient {
        private final BlockingQueue<PublishDiagnosticsParams> myDiagnostics = new LinkedBlockingQueue<>();
        private final BlockingQueue<ApplyWorkspaceEditParams> myEdits = new LinkedBlockingQueue<>();
        private final BlockingQueue<Boolean> myRefreshes = new LinkedBlockingQueue<>();

        ApplyWorkspaceEditParams nextEdit() throws InterruptedException {
            ApplyWorkspaceEditParams params = myEdits.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(params).as("an edit was pushed").isNotNull();
            return params;
        }

        @Override
        public CompletableFuture<ApplyWorkspaceEditResponse> applyEdit(ApplyWorkspaceEditParams params) {
            myEdits.add(params);
            return CompletableFuture.completedFuture(new ApplyWorkspaceEditResponse(true));
        }

        void forgetRefreshes() {
            myRefreshes.clear();
        }

        void awaitDiagnosticsRefresh() throws InterruptedException {
            assertThat(myRefreshes.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .as("the client is told to pull problems which changed with no pull waiting for them")
                .isNotNull();
        }

        @Override
        public CompletableFuture<Void> refreshDiagnostics() {
            myRefreshes.add(Boolean.TRUE);
            return CompletableFuture.completedFuture(null);
        }

        List<PublishDiagnosticsParams> publishedDiagnostics() {
            return List.copyOf(myDiagnostics);
        }

        PublishDiagnosticsParams nextDiagnostics() throws InterruptedException {
            PublishDiagnosticsParams params = myDiagnostics.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(params).as("diagnostics were published").isNotNull();
            return params;
        }

        @Override
        public CompletableFuture<Void> refreshSemanticTokens() {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void telemetryEvent(Object object) {
        }

        @Override
        public void publishDiagnostics(PublishDiagnosticsParams diagnostics) {
            myDiagnostics.add(diagnostics);
        }

        @Override
        public void showMessage(MessageParams messageParams) {
        }

        @Override
        public CompletableFuture<MessageActionItem> showMessageRequest(ShowMessageRequestParams requestParams) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void logMessage(MessageParams message) {
        }
    }
}
