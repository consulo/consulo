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
package consulo.execution.debug.impl.internal.lsp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.concurrent.coroutine.WriteLock;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.disposer.Disposer;
import consulo.execution.ProgramRunnerUtil;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.debug.DefaultDebugExecutor;
import consulo.execution.executor.Executor;
import consulo.execution.executor.DefaultRunExecutor;
import consulo.execution.debug.XBreakpointManager;
import consulo.execution.debug.XDebugProcess;
import consulo.execution.debug.XDebugSession;
import consulo.execution.debug.XDebuggerManager;
import consulo.execution.debug.XDebuggerUtil;
import consulo.execution.debug.breakpoint.XExpression;
import consulo.execution.debug.evaluation.EvaluationMode;
import consulo.execution.debug.evaluation.XDebuggerEvaluator;
import consulo.execution.debug.frame.XValueModifier;
import consulo.language.file.LanguageFileType;
import consulo.execution.debug.XSourcePosition;
import consulo.execution.debug.breakpoint.XBreakpoint;
import consulo.execution.debug.breakpoint.XBreakpointProperties;
import consulo.execution.debug.breakpoint.XLineBreakpoint;
import consulo.execution.debug.breakpoint.XLineBreakpointType;
import consulo.execution.debug.breakpoint.XLineBreakpointTypeResolver;
import consulo.execution.debug.event.XDebugSessionListener;
import consulo.execution.debug.event.XDebuggerManagerListener;
import consulo.execution.debug.frame.XExecutionStack;
import consulo.execution.debug.frame.XStackFrame;
import consulo.execution.debug.frame.XSuspendContext;
import consulo.execution.debug.frame.XValue;
import consulo.util.lang.ThreeState;
import consulo.execution.debug.frame.XInlineDebuggerDataCallback;
import consulo.execution.debug.frame.XValueContainer;
import consulo.execution.debug.frame.XValuePlace;
import consulo.execution.impl.internal.lsp.LspLaunchEntries;
import consulo.execution.impl.internal.lsp.LspRunConfigurations;
import consulo.logging.Logger;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.server.protocol.Position;
import consulo.execution.ui.console.ConsoleViewContentType;
import consulo.execution.ui.console.ObservableConsoleView;
import consulo.process.ProcessHandler;
import consulo.process.ProcessOutputType;
import consulo.process.ProcessOutputTypes;
import consulo.process.event.ProcessEvent;
import consulo.process.event.ProcessListener;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.ex.ColoredStringBuilder;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;
import consulo.util.dataholder.Key;
import consulo.util.lang.Pair;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * One debug session of the client: a run configuration started with the debug executor, whose debug session answers
 * the requests of the Debug Adapter Protocol. Threads, frames and values get numbers the client refers to them by,
 * valid until the session resumes.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
public final class LspDapSession {
    private static final Logger LOG = Logger.getInstance(LspDapSession.class);

    private static final long TIMEOUT_SECONDS = 10;
    private static final long VALUE_TIMEOUT_SECONDS = 3;
    // the first stop of a native debugger loads the symbols of the program before it tells the frames
    private static final long STACK_TIMEOUT_SECONDS = 60;
    private static final int MAX_FRAMES = 200;
    private static final int MAX_LOCATION_LINES = 1000;

    private final String myId;
    private final LspRequestContext myContext;
    private final Runnable myOnDispose;
    private final Disposable myDisposable = Disposable.newDisposable("LspDapSession");

    private final AtomicInteger myNextReference = new AtomicInteger();
    private final Map<Integer, XExecutionStack> myThreads = new ConcurrentHashMap<>();
    private final Map<Integer, XStackFrame> myFrames = new ConcurrentHashMap<>();
    private final Map<Integer, XValueContainer> myContainers = new ConcurrentHashMap<>();
    private final Map<Integer, Map<String, XValue>> myChildren = new ConcurrentHashMap<>();
    private final AtomicBoolean myTerminated = new AtomicBoolean();
    private final AtomicBoolean myAttached = new AtomicBoolean();
    private final Set<String> myBreakpointFiles = ConcurrentHashMap.newKeySet();

    private volatile @Nullable Project myProject;
    private volatile @Nullable JsonObject myLaunch;
    private volatile @Nullable XDebugSession mySession;
    private volatile @Nullable ProcessHandler myProcessHandler;
    private volatile String myStopReason = "breakpoint";

    LspDapSession(String id, LspRequestContext context, Runnable onDispose) {
        myId = id;
        myContext = context;
        myOnDispose = onDispose;
    }

    CompletableFuture<?> handle(String command, @Nullable JsonObject arguments) {
        JsonObject args = arguments == null ? new JsonObject() : arguments;
        try {
            return switch (command) {
                case "initialize" -> done(Map.of(
                    "supportsConfigurationDoneRequest", true,
                    "supportsTerminateRequest", true,
                    "supportsEvaluateForHovers", true,
                    "supportsConditionalBreakpoints", true,
                    "supportsSetVariable", true,
                    "supportsBreakpointLocationsRequest", true
                ));
                case "launch" -> launch(args);
                case "setBreakpoints" -> setBreakpoints(args);
                case "breakpointLocations" -> breakpointLocations(args);
                case "setExceptionBreakpoints", "setFunctionBreakpoints" -> done(Map.of("breakpoints", List.of()));
                case "configurationDone" -> start();
                case "threads" -> threads();
                case "stackTrace" -> stackTrace(args);
                case "scopes" -> scopes(args);
                case "variables" -> variables(args);
                case "evaluate" -> evaluate(args);
                case "setVariable" -> setVariable(args);
                case "inlineValues" -> inlineValues(args);
                case "continue" -> control(XDebugSession::resume, "breakpoint").thenApply(ignored -> Map.of("allThreadsContinued", true));
                case "next" -> control(session -> session.stepOver(false), "step");
                case "stepIn" -> control(XDebugSession::stepInto, "step");
                case "stepOut" -> control(XDebugSession::stepOut, "step");
                case "pause" -> control(XDebugSession::pause, "pause");
                case "disconnect", "terminate" -> terminate();
                default -> failed("The request " + command + " is not supported");
            };
        }
        catch (LspResponseException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private CompletableFuture<?> launch(JsonObject args) {
        String uri = string(args, "uri");
        Project project;
        if (uri != null) {
            LspDocument document = myContext.findDocument(uri);
            if (document == null) {
                return failed("The document is not open: " + uri);
            }
            project = document.getProject();
        }
        else {
            project = myContext.findProject(null);
        }
        if (project == null) {
            return failed("No project is open");
        }
        myProject = project;
        myLaunch = args;
        return done(Map.of());
    }

    private CompletableFuture<?> setBreakpoints(JsonObject args) {
        Project project = project();
        JsonObject source = args.getAsJsonObject("source");
        String path = source == null ? null : string(source, "path");
        List<RequestedBreakpoint> requested = new ArrayList<>();
        if (args.has("breakpoints")) {
            for (JsonElement element : args.getAsJsonArray("breakpoints")) {
                JsonObject breakpoint = element.getAsJsonObject();
                int line = breakpoint.get("line").getAsInt() - 1;
                int column = integer(breakpoint, "column");
                String condition = string(breakpoint, "condition");
                requested.add(new RequestedBreakpoint(
                    line,
                    column > 0 ? column : null,
                    condition == null || condition.isBlank() ? null : condition
                ));
            }
        }

        VirtualFile file = path == null ? null : LocalFileSystem.getInstance().refreshAndFindFileByPath(path);
        if (file != null) {
            myBreakpointFiles.add(file.getUrl());
        }
        if (file == null) {
            List<Map<String, Object>> unverified = new ArrayList<>();
            for (RequestedBreakpoint breakpoint : requested) {
                unverified.add(Map.of("verified", false, "line", breakpoint.line() + 1));
            }
            return done(Map.of("breakpoints", unverified));
        }
        return LspActions.run(
            project,
            Coroutine.first(WriteLock.<Object, List<Map<String, Object>>>apply(
                ignored -> syncBreakpoints(project, file, requested)
            ))
        ).thenApply(breakpoints -> Map.of("breakpoints", breakpoints));
    }

    /**
     * A breakpoint of the client: with a column it is an inline one - a lambda of the line, say.
     */
    private record RequestedBreakpoint(int line, @Nullable Integer column, @Nullable String condition) {
    }

    /**
     * The line breakpoints of the file become the ones the client has: the others of the file are removed. A
     * breakpoint is told apart by its line and the column its variant starts at - none for one of the whole line.
     */
    private static List<Map<String, Object>> syncBreakpoints(Project project, VirtualFile file, List<RequestedBreakpoint> requested) {
        Document document = FileDocumentManager.getInstance().getDocument(file);

        List<@Nullable Integer> columns = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (RequestedBreakpoint breakpoint : requested) {
            Integer column = null;
            if (breakpoint.column() != null && document != null && breakpoint.line() < document.getLineCount()) {
                XLineBreakpointType<?> type = XLineBreakpointTypeResolver.forFile(project, file, breakpoint.line());
                if (type != null) {
                    column = resolveColumn(project, type, file, document, breakpoint.line(), breakpoint.column());
                }
            }
            columns.add(column);
            keys.add(key(breakpoint.line(), column));
        }

        XBreakpointManager manager = XDebuggerManager.getInstance(project).getBreakpointManager();
        Map<String, XLineBreakpoint<?>> existing = new HashMap<>();
        for (XBreakpoint<?> breakpoint : manager.getAllBreakpoints()) {
            if (breakpoint instanceof XLineBreakpoint<?> lineBreakpoint && file.getUrl().equals(lineBreakpoint.getFileUrl())) {
                String key = key(lineBreakpoint.getLine(), document == null ? null : columnOf(lineBreakpoint, document));
                if (keys.contains(key) && !existing.containsKey(key)) {
                    existing.put(key, lineBreakpoint);
                }
                else {
                    manager.removeBreakpoint(lineBreakpoint);
                }
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < requested.size(); i++) {
            RequestedBreakpoint request = requested.get(i);
            int line = request.line();
            Integer column = columns.get(i);
            String key = key(line, column);
            XLineBreakpoint<?> breakpoint = existing.get(key);
            if (breakpoint == null) {
                XLineBreakpointType<?> type = XLineBreakpointTypeResolver.forFile(project, file, line);
                if (type != null) {
                    breakpoint = add(project, manager, type, file, document, line, column);
                    existing.put(key, breakpoint);
                }
            }
            if (breakpoint != null) {
                String condition = request.condition();
                breakpoint.setConditionExpression(condition == null ? null : expression(condition, file));
            }

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("verified", breakpoint != null);
            response.put("line", line + 1);
            if (column != null) {
                response.put("column", column);
            }
            result.add(response);
        }
        return result;
    }

    /**
     * {@code breakpointLocations}: where on the lines a breakpoint can stand - the line, and each lambda of it the
     * breakpoint can stop in alone. The client marks them on the line of a breakpoint, an inline breakpoint goes there.
     */
    private CompletableFuture<?> breakpointLocations(JsonObject args) {
        Project project = project();
        JsonObject source = args.getAsJsonObject("source");
        String path = source == null ? null : string(source, "path");
        VirtualFile file = path == null ? null : LocalFileSystem.getInstance().findFileByPath(path);
        int line = integer(args, "line") - 1;
        int endLine = args.has("endLine") ? integer(args, "endLine") - 1 : line;
        if (file == null || line < 0) {
            return done(Map.of("breakpoints", List.of()));
        }
        int lastLine = Math.min(endLine, line + MAX_LOCATION_LINES);
        return LspActions.run(
            project,
            Coroutine.first(ReadLock.<Object, List<Map<String, Object>>>apply(
                ignored -> locations(project, file, line, lastLine)
            ))
        ).thenApply(breakpoints -> Map.of("breakpoints", breakpoints));
    }

    @RequiredReadAction
    private static List<Map<String, Object>> locations(Project project, VirtualFile file, int firstLine, int lastLine) {
        Document document = FileDocumentManager.getInstance().getDocument(file);
        if (document == null || project.isDisposed()) {
            return List.of();
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (int line = firstLine; line <= lastLine && line < document.getLineCount(); line++) {
            XLineBreakpointType<?> type = XLineBreakpointTypeResolver.forFile(project, file, line);
            if (type == null) {
                continue;
            }

            Set<Integer> columns = new TreeSet<>();
            for (XLineBreakpointType<?>.XLineBreakpointVariant variant : variants(project, type, file, line)) {
                Integer column = variant.isMultiVariant() ? null : column(document, line, variant.getHighlightRange());
                if (column != null) {
                    columns.add(column);
                }
            }
            if (columns.isEmpty()) {
                result.add(Map.of("line", line + 1));
            }
            for (int column : columns) {
                result.add(Map.of("line", line + 1, "column", column));
            }
        }
        return result;
    }

    private static <P extends XBreakpointProperties> List<? extends XLineBreakpointType<P>.XLineBreakpointVariant> variants(
        Project project,
        XLineBreakpointType<P> type,
        VirtualFile file,
        int line
    ) {
        XSourcePosition position = XDebuggerUtil.getInstance().createPosition(file, line);
        return position == null ? List.of() : type.computeVariants(project, position);
    }

    /**
     * @return the column of the variant the client asked a breakpoint at, null when the line has no such - the
     * breakpoint is then one of the whole line
     */
    private static <P extends XBreakpointProperties> @Nullable Integer resolveColumn(
        Project project,
        XLineBreakpointType<P> type,
        VirtualFile file,
        Document document,
        int line,
        int column
    ) {
        XLineBreakpointType<P>.XLineBreakpointVariant variant = variantAt(project, type, file, document, line, column);
        return variant == null ? null : column(document, line, variant.getHighlightRange());
    }

    /**
     * The variant which starts at the column, else the smallest one around it.
     */
    private static <P extends XBreakpointProperties> XLineBreakpointType<P>.@Nullable XLineBreakpointVariant variantAt(
        Project project,
        XLineBreakpointType<P> type,
        VirtualFile file,
        Document document,
        int line,
        int column
    ) {
        int offset = Math.min(document.getLineStartOffset(line) + column - 1, document.getLineEndOffset(line));
        XLineBreakpointType<P>.XLineBreakpointVariant around = null;
        int aroundLength = Integer.MAX_VALUE;
        for (XLineBreakpointType<P>.XLineBreakpointVariant variant : variants(project, type, file, line)) {
            TextRange range = variant.isMultiVariant() ? null : variant.getHighlightRange();
            if (range == null) {
                continue;
            }
            Integer start = column(document, line, range);
            if (start != null && start == column) {
                return variant;
            }
            if (range.containsOffset(offset) && range.getLength() < aroundLength) {
                around = variant;
                aroundLength = range.getLength();
            }
        }
        return around;
    }

    /**
     * @return the column the range starts at on the line, past the indent; null when the range is not on the line
     */
    private static @Nullable Integer column(Document document, int line, @Nullable TextRange range) {
        if (range == null) {
            return null;
        }
        int lineStart = document.getLineStartOffset(line);
        int lineEnd = document.getLineEndOffset(line);
        if (range.getEndOffset() < lineStart || range.getStartOffset() > lineEnd) {
            return null;
        }
        CharSequence text = document.getCharsSequence();
        int start = Math.max(range.getStartOffset(), lineStart);
        while (start < lineEnd && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        return start - lineStart + 1;
    }

    /**
     * @return the column of the variant the breakpoint was made of, null for one of the whole line
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static @Nullable Integer columnOf(XLineBreakpoint<?> breakpoint, Document document) {
        if (breakpoint.getLine() >= document.getLineCount()) {
            return null;
        }
        TextRange range = ((XLineBreakpointType) breakpoint.getType()).getHighlightRange((XLineBreakpoint) breakpoint);
        return column(document, breakpoint.getLine(), range);
    }

    private static String key(int line, @Nullable Integer column) {
        return column == null ? String.valueOf(line) : line + ":" + column;
    }

    /**
     * The breakpoints are the ones of the client: it reports only the files which have some, so the line breakpoints of
     * the other files go.
     */
    private static Boolean removeOtherBreakpoints(Project project, Set<String> reportedFiles) {
        XBreakpointManager manager = XDebuggerManager.getInstance(project).getBreakpointManager();
        for (XBreakpoint<?> breakpoint : manager.getAllBreakpoints()) {
            if (breakpoint instanceof XLineBreakpoint<?> lineBreakpoint && !reportedFiles.contains(lineBreakpoint.getFileUrl())) {
                manager.removeBreakpoint(lineBreakpoint);
            }
        }
        return Boolean.TRUE;
    }

    /**
     * @return an expression in the language of the file the breakpoint is in
     */
    private static XExpression expression(String text, VirtualFile file) {
        String languageId = file.getFileType() instanceof LanguageFileType languageFileType
            ? languageFileType.getLanguage().getID()
            : "";
        return XDebuggerUtil.getInstance().createExpression(text, languageId, "", EvaluationMode.EXPRESSION);
    }

    private static <P extends XBreakpointProperties> XLineBreakpoint<P> add(
        Project project,
        XBreakpointManager manager,
        XLineBreakpointType<P> type,
        VirtualFile file,
        @Nullable Document document,
        int line,
        @Nullable Integer column
    ) {
        XLineBreakpointType<P>.XLineBreakpointVariant variant =
            column == null || document == null ? null : variantAt(project, type, file, document, line, column);
        P properties = variant != null ? variant.createProperties() : type.createBreakpointProperties(file, line);
        return manager.addLineBreakpoint(type, file.getUrl(), line, properties);
    }

    /**
     * The client set its breakpoints: the configuration starts with the debug executor.
     */
    private CompletableFuture<?> start() {
        Project project = project();
        JsonObject launch = myLaunch == null ? new JsonObject() : myLaunch;

        // the launches of the client are its runs: an entry of launch.json describes what it runs, or the client asks to run
        // what is at a place of a document, which is then kept among the launches
        CompletableFuture<RunnerAndConfigurationSettings> settings;
        JsonObject place = LspLaunchEntries.isEntry(launch) ? LspLaunchEntries.findPlace(launch) : launch;
        String uri = place == null ? null : string(place, "uri");
        if (uri != null) {
            LspDocument document = myContext.findDocument(uri);
            if (document == null) {
                return failed("The document is not open: " + uri);
            }
            Position position = new Position(integer(place, "line"), integer(place, "character"));
            boolean remember = !LspLaunchEntries.isEntry(launch);
            settings = LspRunConfigurations.fromContext(document, position).thenCompose(found -> LspActions.run(
                project,
                Coroutine.first(UIAction.<Object, RunnerAndConfigurationSettings>apply(ignored -> {
                    if (remember) {
                        LspLaunchEntries.remember(myContext, project, found, uri, position);
                    }
                    return found;
                }))
            ));
        }
        else if (LspLaunchEntries.isEntry(launch)) {
            String name = string(launch, "name");
            settings = LspActions.run(project, Coroutine.first(UIAction.<Object, RunnerAndConfigurationSettings>apply(ignored -> {
                try {
                    return LspLaunchEntries.fromEntry(project, name == null ? "Launch" : name, launch);
                }
                catch (IOException e) {
                    throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The launch can not be run: " + e.getMessage());
                }
            })));
        }
        else {
            return failed("The launch names nothing to run: it needs a runType, or a place of a document");
        }

        project.getMessageBus().connect(myDisposable).subscribe(XDebuggerManagerListener.class, new XDebuggerManagerListener() {
            @Override
            public void processStarted(XDebugProcess debugProcess) {
                ProcessHandler processHandler = myProcessHandler;
                if (processHandler != null && debugProcess.getProcessHandler() == processHandler) {
                    attach(debugProcess.getSession());
                }
            }

            @Override
            public void processStopped(XDebugProcess debugProcess) {
            }
        });

        // "Run Without Debugging" of the client: the same configuration, run instead of debugged
        Executor executor = launch.has("noDebug") && launch.get("noDebug").getAsBoolean()
            ? DefaultRunExecutor.getRunExecutorInstance()
            : DefaultDebugExecutor.getDebugExecutorInstance();

        Set<String> breakpointFiles = Set.copyOf(myBreakpointFiles);
        CompletableFuture<?> breakpoints = LspActions.run(
            project,
            Coroutine.first(WriteLock.<Object, Boolean>apply(ignored -> removeOtherBreakpoints(project, breakpointFiles)))
        );
        return breakpoints.thenCompose(ignored -> settings).thenCompose(configuration -> LspActions.run(
                project,
                Coroutine.first(UIAction.<Object, CompletableFuture<ProcessHandler>>apply(ignored ->
                        ProgramRunnerUtil.startProcess(project, configuration, executor)
                            .whenComplete((processHandler, error) -> project.getUIAccess().give(() -> LspLaunchEntries.forget(project, configuration)))
                    ))
                    .then(CompletableFutureStep.<CompletableFuture<ProcessHandler>, ProcessHandler>await(started -> started))
            ))
            .thenApply(processHandler -> {
                follow(processHandler);
                for (XDebugSession session : XDebuggerManager.getInstance(project).getDebugSessions()) {
                    if (session.getDebugProcess().getProcessHandler() == processHandler) {
                        attach(session);
                    }
                }
                return Map.of();
            });
    }

    private void follow(ProcessHandler processHandler) {
        myProcessHandler = processHandler;

        // what the console prints, the way it shows it; without a console, the process as it prints
        ObservableConsoleView console = processHandler.getUserData(ObservableConsoleView.PROCESS_CONSOLE);
        if (console != null) {
            console.addChangeListener(new ObservableConsoleView.ChangeListener() {
                @Override
                public void textAdded(String text, ConsoleViewContentType contentType) {
                    event("output", Map.of("category", category(contentType), "output", text));
                }
            }, myDisposable);
        }

        processHandler.addProcessListener(new ProcessListener() {
            @Override
            public void onTextAvailable(ProcessEvent event, Key outputType) {
                if (console == null) {
                    event("output", Map.of("category", category(outputType), "output", event.getText()));
                }
            }

            @Override
            public void processTerminated(ProcessEvent event) {
                event("exited", Map.of("exitCode", event.getExitCode()));
                terminated();
            }
        });
    }

    private void attach(XDebugSession session) {
        if (!myAttached.compareAndSet(false, true)) {
            return;
        }
        mySession = session;
        session.addSessionListener(new XDebugSessionListener() {
            @Override
            public void sessionPaused() {
                paused();
            }

            @Override
            public void sessionResumed() {
                clear();
                event("continued", Map.of("threadId", 1, "allThreadsContinued", true));
            }

            @Override
            public void sessionStopped() {
                terminated();
            }
        }, myDisposable);
        if (session.isSuspended()) {
            paused();
        }
    }

    private void paused() {
        clear();
        XDebugSession session = mySession;
        XSuspendContext suspendContext = session == null ? null : session.getSuspendContext();
        XExecutionStack active = suspendContext == null ? null : suspendContext.getActiveExecutionStack();
        String reason = myStopReason;
        myStopReason = "breakpoint";
        computeThreads().whenComplete((threads, error) -> {
            int threadId = 1;
            if (threads != null && !threads.isEmpty()) {
                threadId = threads.keySet().iterator().next();
                for (Map.Entry<Integer, XExecutionStack> entry : threads.entrySet()) {
                    if (entry.getValue().equals(active)) {
                        threadId = entry.getKey();
                        break;
                    }
                }
            }
            event("stopped", Map.of("reason", reason, "threadId", threadId, "allThreadsStopped", true));
        });
    }

    private CompletableFuture<?> threads() {
        XDebugSession session = mySession;
        if (session == null || !session.isSuspended()) {
            return done(Map.of("threads", List.of(Map.of("id", 1, "name", "main"))));
        }
        return computeThreads().thenApply(threads -> {
            List<Map<String, Object>> result = new ArrayList<>();
            threads.forEach((id, stack) -> result.add(Map.of("id", id, "name", stack.getDisplayName())));
            return Map.of("threads", result);
        });
    }

    /**
     * @return the threads of the suspended session by their numbers, which stay while it is suspended
     */
    private CompletableFuture<Map<Integer, XExecutionStack>> computeThreads() {
        XDebugSession session = mySession;
        XSuspendContext suspendContext = session == null ? null : session.getSuspendContext();
        if (suspendContext == null) {
            return CompletableFuture.completedFuture(Map.of());
        }
        DapStackContainer container = new DapStackContainer();
        return onUI(() -> {
            suspendContext.computeExecutionStacks(container);
            return container.myResult;
        }).thenCompose(result -> result.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)).thenApply(stacks -> {
            Map<Integer, XExecutionStack> threads = new LinkedHashMap<>();
            for (XExecutionStack stack : stacks) {
                // each computation gives new stack objects - a thread keeps its number by being equal to the one before
                Integer id = null;
                for (Map.Entry<Integer, XExecutionStack> known : myThreads.entrySet()) {
                    if (known.getValue().equals(stack)) {
                        id = known.getKey();
                    }
                }
                if (id == null) {
                    id = myNextReference.incrementAndGet();
                }
                myThreads.put(id, stack);
                threads.put(id, stack);
            }
            return threads;
        });
    }

    private CompletableFuture<?> stackTrace(JsonObject args) {
        XExecutionStack stack = myThreads.get(integer(args, "threadId"));
        if (stack == null) {
            return done(Map.of("stackFrames", List.of(), "totalFrames", 0));
        }
        DapFrameContainer container = new DapFrameContainer(MAX_FRAMES);
        return onUI(() -> {
            stack.computeStackFrames(container);
            return container.myResult;
        }).thenCompose(result -> result.orTimeout(STACK_TIMEOUT_SECONDS, TimeUnit.SECONDS)).thenCompose(frames -> onUI(() -> {
            List<Map<String, Object>> result = new ArrayList<>();
            for (XStackFrame frame : frames) {
                int id = myNextReference.incrementAndGet();
                myFrames.put(id, frame);
                result.add(frame(id, frame));
            }
            return Map.of("stackFrames", result, "totalFrames", result.size());
        }));
    }

    private static Map<String, Object> frame(int id, XStackFrame frame) {
        ColoredStringBuilder name = new ColoredStringBuilder();
        frame.customizeTextPresentation(name);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("name", name.toString().strip());
        XSourcePosition position = frame.getSourcePosition();
        VirtualFile file = position == null ? null : position.getFile();
        if (file != null && file.isInLocalFileSystem()) {
            result.put("source", Map.of("name", file.getName(), "path", file.getPath()));
            result.put("line", position.getLine() + 1);
            result.put("column", 1);
        }
        else {
            result.put("line", 0);
            result.put("column", 0);
            result.put("presentationHint", "subtle");
        }
        return result;
    }

    private CompletableFuture<?> scopes(JsonObject args) {
        XStackFrame frame = myFrames.get(integer(args, "frameId"));
        if (frame == null) {
            return done(Map.of("scopes", List.of()));
        }
        return done(Map.of("scopes", List.of(Map.of("name", "Locals", "variablesReference", register(frame), "expensive", false))));
    }

    private CompletableFuture<?> variables(JsonObject args) {
        int reference = integer(args, "variablesReference");
        XValueContainer container = myContainers.get(reference);
        if (container == null) {
            return done(Map.of("variables", List.of()));
        }
        DapCompositeNode node = new DapCompositeNode();
        return onUI(() -> {
            container.computeChildren(node);
            return node.myResult;
        }).thenCompose(result -> result.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)).thenCompose(children -> {
            Map<String, XValue> byName = new LinkedHashMap<>();
            List<CompletableFuture<Map<String, Object>>> variables = new ArrayList<>();
            for (Pair<String, XValue> child : children) {
                byName.put(child.getFirst(), child.getSecond());
                variables.add(present(child.getFirst(), child.getSecond()).thenApply(presented -> {
                    Map<String, Object> variable = new LinkedHashMap<>();
                    variable.put("name", child.getFirst());
                    variable.put("value", presented.get("result"));
                    if (presented.containsKey("type")) {
                        variable.put("type", presented.get("type"));
                    }
                    variable.put("variablesReference", presented.get("variablesReference"));
                    if (child.getSecond().getModifier() == null) {
                        variable.put("presentationHint", Map.of("attributes", List.of("readOnly")));
                    }
                    return variable;
                }));
            }
            myChildren.put(reference, byName);
            return CompletableFuture.allOf(variables.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> Map.of("variables", variables.stream().map(CompletableFuture::join).toList()));
        });
    }

    /**
     * The values of the variables of a frame to show in the editor next to the code, as the debugger of the IDE shows
     * them: each on the line its variable tells - where it is declared - when that is in the file of the frame.
     */
    private CompletableFuture<?> inlineValues(JsonObject args) {
        XStackFrame frame = myFrames.get(integer(args, "frameId"));
        XSourcePosition framePosition = frame == null ? null : frame.getSourcePosition();
        if (frame == null || framePosition == null) {
            return done(Map.of("values", List.of()));
        }
        DapCompositeNode node = new DapCompositeNode();
        return onUI(() -> {
            frame.computeChildren(node);
            return node.myResult;
        }).thenCompose(result -> result.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)).thenCompose(children -> {
            List<CompletableFuture<@Nullable Map<String, Object>>> values = new ArrayList<>();
            for (Pair<String, XValue> child : children) {
                String name = child.getFirst();
                XValue value = child.getSecond();
                values.add(inlinePosition(value).thenCombine(present(name, value), (position, presented) -> {
                    if (position == null || !position.getFile().equals(framePosition.getFile())) {
                        return null;
                    }
                    Map<String, Object> inline = new LinkedHashMap<>();
                    inline.put("line", position.getLine());
                    inline.put("name", name);
                    inline.put("value", presented.get("result"));
                    return inline;
                }));
            }
            return CompletableFuture.allOf(values.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> Map.of("values", values.stream().map(CompletableFuture::join).filter(Objects::nonNull).toList()));
        });
    }

    /**
     * @return where a value is to be shown inline, as its value tells - else where it comes from - or null
     */
    private CompletableFuture<@Nullable XSourcePosition> inlinePosition(XValue value) {
        CompletableFuture<@Nullable XSourcePosition> position = new CompletableFuture<>();
        onUI(() -> {
            XInlineDebuggerDataCallback callback = new XInlineDebuggerDataCallback() {
                @Override
                public void computed(XSourcePosition computed) {
                    position.complete(computed);
                }
            };
            if (value.computeInlineDebuggerData(callback) == ThreeState.UNSURE) {
                value.computeSourcePosition(position::complete);
            }
            return null;
        });
        return position.completeOnTimeout(null, VALUE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Evaluates for a watch, the debug console or a hover, in the selected frame, else in the current one.
     */
    private CompletableFuture<?> evaluate(JsonObject args) {
        String expression = string(args, "expression");
        XDebugSession session = mySession;
        if (expression == null || session == null) {
            return failed("Nothing to evaluate in");
        }
        XStackFrame selected = myFrames.get(integer(args, "frameId"));
        XStackFrame frame = selected != null ? selected : session.getCurrentStackFrame();
        XDebuggerEvaluator evaluator = frame == null ? null : frame.getEvaluator();
        if (frame == null || evaluator == null) {
            return failed("The debugger can not evaluate here");
        }
        DapEvaluationCallback callback = new DapEvaluationCallback();
        return onUI(() -> {
            evaluator.evaluate(expression, callback, frame.getSourcePosition());
            return callback.myResult;
        }).thenCompose(result -> result.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            .thenCompose(value -> present(expression, value));
    }

    /**
     * Changes a value the client listed, and answers what it is now.
     */
    private CompletableFuture<?> setVariable(JsonObject args) {
        Map<String, XValue> children = myChildren.get(integer(args, "variablesReference"));
        String name = string(args, "name");
        String newValue = string(args, "value");
        XValue value = children == null || name == null ? null : children.get(name);
        XValueModifier modifier = value == null ? null : value.getModifier();
        if (value == null || modifier == null || newValue == null) {
            return failed("The debugger can not change this value");
        }
        DapModificationCallback callback = new DapModificationCallback();
        return onUI(() -> {
            modifier.setValue(newValue, callback);
            return callback.myResult;
        }).thenCompose(result -> result.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            .thenCompose(ignored -> present(name, value))
            .thenApply(presented -> {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("value", presented.get("result"));
                if (presented.containsKey("type")) {
                    body.put("type", presented.get("type"));
                }
                body.put("variablesReference", presented.get("variablesReference"));
                return body;
            });
    }

    /**
     * @return how a value is shown: its text as "result", its type, and a reference to its children when it has some
     */
    private CompletableFuture<Map<String, Object>> present(String name, XValue value) {
        DapValueNode node = new DapValueNode(name, value);
        return onUI(() -> {
            value.computePresentation(node, XValuePlace.TREE);
            return node.myResult;
        }).thenCompose(result -> result.completeOnTimeout(
            new DapValueNode.Presentation("…", null, false),
            VALUE_TIMEOUT_SECONDS,
            TimeUnit.SECONDS
        )).thenApply(presentation -> {
            Map<String, Object> presented = new LinkedHashMap<>();
            // an object has no text of its own - the tree of the IDE shows it by its type and id, as {Type@id}
            boolean bare = presentation.value().isBlank() && presentation.type() != null;
            presented.put("result", bare ? "{" + presentation.type() + "}" : presentation.value());
            if (presentation.type() != null) {
                presented.put("type", presentation.type());
            }
            presented.put("variablesReference", presentation.hasChildren() ? register(value) : 0);
            return presented;
        });
    }

    private CompletableFuture<?> control(Consumer<XDebugSession> action, String stopReason) {
        XDebugSession session = mySession;
        if (session == null) {
            return failed("The debug session has not started");
        }
        myStopReason = stopReason;
        return onUI(() -> {
            action.accept(session);
            return Map.of();
        });
    }

    private CompletableFuture<?> terminate() {
        XDebugSession session = mySession;
        ProcessHandler processHandler = myProcessHandler;
        CompletableFuture<?> stopped;
        if (session != null && myProject != null) {
            stopped = onUI(() -> {
                session.stop();
                return Boolean.TRUE;
            });
        }
        else {
            if (processHandler != null && !processHandler.isProcessTerminated()) {
                processHandler.destroyProcess();
            }
            stopped = CompletableFuture.completedFuture(Boolean.TRUE);
        }
        return stopped.whenComplete((result, error) -> {
            terminated();
            dispose();
        }).thenApply(ignored -> Map.of());
    }

    void dispose() {
        ProcessHandler processHandler = myProcessHandler;
        if (processHandler != null && !processHandler.isProcessTerminated()) {
            processHandler.destroyProcess();
        }
        Disposer.dispose(myDisposable);
        myOnDispose.run();
    }

    private void terminated() {
        if (myTerminated.compareAndSet(false, true)) {
            event("terminated", Map.of());
        }
    }

    private void clear() {
        myThreads.clear();
        myFrames.clear();
        myContainers.clear();
        myChildren.clear();
    }

    private int register(XValueContainer container) {
        int id = myNextReference.incrementAndGet();
        myContainers.put(id, container);
        return id;
    }

    private void event(String name, Object body) {
        DapEvent event = new DapEvent();
        event.session = myId;
        event.event = name;
        event.body = body;
        myContext.notify("consulo/dap/event", event);
    }

    private <T> CompletableFuture<T> onUI(Supplier<T> action) {
        return CompletableFuture.supplyAsync(action, project().getUIAccess());
    }

    private Project project() {
        Project project = myProject;
        if (project == null) {
            throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The debug session has not been launched");
        }
        return project;
    }

    private static String category(ConsoleViewContentType contentType) {
        if (contentType == ConsoleViewContentType.ERROR_OUTPUT) {
            return "stderr";
        }
        if (contentType == ConsoleViewContentType.SYSTEM_OUTPUT) {
            return "console";
        }
        return "stdout";
    }

    private static String category(@Nullable Key outputType) {
        ProcessOutputType type = outputType instanceof ProcessOutputType processOutputType ? processOutputType.getBaseOutputType() : null;
        if (type == ProcessOutputType.STDERR || outputType == ProcessOutputTypes.STDERR) {
            return "stderr";
        }
        if (type == ProcessOutputType.SYSTEM || outputType == ProcessOutputTypes.SYSTEM) {
            return "console";
        }
        return "stdout";
    }

    private static @Nullable String string(JsonObject object, String name) {
        JsonElement element = object.get(name);
        return element == null || element.isJsonNull() ? null : element.getAsString();
    }

    private static int integer(JsonObject object, String name) {
        JsonElement element = object.get(name);
        return element == null || element.isJsonNull() ? 0 : element.getAsInt();
    }

    private static <T> CompletableFuture<T> done(T body) {
        return CompletableFuture.completedFuture(body);
    }

    private static <T> CompletableFuture<T> failed(String message) {
        return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, message));
    }
}
