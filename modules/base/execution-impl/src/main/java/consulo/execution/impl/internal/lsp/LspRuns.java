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
package consulo.execution.impl.internal.lsp;

import consulo.logging.Logger;
import consulo.disposer.Disposer;
import consulo.lsp.server.LspRequestContext;
import consulo.process.ProcessHandler;
import consulo.process.ProcessOutputType;
import consulo.process.ProcessOutputTypes;
import consulo.process.event.ProcessEvent;
import consulo.process.event.ProcessListener;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The processes the client started, each under an id the client knows it by: what they print goes to the client as it
 * comes, what the client types goes to them.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspRuns {
    private static final Logger LOG = Logger.getInstance(LspRuns.class);

    private static final Key<LspRuns> KEY = Key.create(LspRuns.class);
    private static final Object LOCK = new Object();

    private final LspRequestContext myClient;
    private final Map<Integer, ProcessHandler> myProcesses = new ConcurrentHashMap<>();
    private final AtomicInteger myNextId = new AtomicInteger();

    private LspRuns(LspRequestContext client) {
        myClient = client;
    }

    /**
     * @return the processes the client of the session started, stopped when the client goes away
     */
    public static LspRuns of(LspRequestContext context) {
        LspRuns runs = context.getUserData(KEY);
        if (runs != null) {
            return runs;
        }
        synchronized (LOCK) {
            runs = context.getUserData(KEY);
            if (runs == null) {
                runs = new LspRuns(context);
                Disposer.register(context.getDisposable(), runs::dispose);
                context.putUserData(KEY, runs);
            }
            return runs;
        }
    }

    public RunStarted follow(String name, ProcessHandler processHandler) {
        int id = myNextId.incrementAndGet();
        myProcesses.put(id, processHandler);

        RunStarted started = new RunStarted();
        started.id = id;
        started.name = name;
        myClient.notify("consulo/run/started", started);

        processHandler.addProcessListener(new ProcessListener() {
            @Override
            public void onTextAvailable(ProcessEvent event, Key outputType) {
                RunOutput output = new RunOutput();
                output.id = id;
                output.text = event.getText();
                output.kind = kind(outputType);
                myClient.notify("consulo/run/output", output);
            }

            @Override
            public void processTerminated(ProcessEvent event) {
                terminated(id, event.getExitCode());
            }
        });

        if (processHandler.isProcessTerminated()) {
            Integer exitCode = processHandler.getExitCode();
            terminated(id, exitCode == null ? -1 : exitCode);
        }
        return started;
    }

    public CompletableFuture<?> input(RunInputParams params) {
        ProcessHandler processHandler = myProcesses.get(params.id);
        OutputStream input = processHandler == null ? null : processHandler.getProcessInput();
        if (input != null) {
            try {
                input.write(params.text.getBytes(StandardCharsets.UTF_8));
                input.flush();
            }
            catch (IOException e) {
                LOG.warn("Writing to the process " + params.id + " failed", e);
            }
        }
        return CompletableFuture.completedFuture(null);
    }

    public CompletableFuture<?> stop(RunStopParams params) {
        ProcessHandler processHandler = myProcesses.get(params.id);
        if (processHandler != null && !processHandler.isProcessTerminated()) {
            processHandler.destroyProcess();
        }
        return CompletableFuture.completedFuture(null);
    }

    /**
     * The client is gone: what it started is stopped.
     */
    private void dispose() {
        for (ProcessHandler processHandler : List.copyOf(myProcesses.values())) {
            if (!processHandler.isProcessTerminated()) {
                processHandler.destroyProcess();
            }
        }
        myProcesses.clear();
    }

    private void terminated(int id, int exitCode) {
        if (myProcesses.remove(id) == null) {
            return;
        }

        RunTerminated terminated = new RunTerminated();
        terminated.id = id;
        terminated.exitCode = exitCode;
        myClient.notify("consulo/run/terminated", terminated);
    }

    /**
     * Coloured output comes under types of its own, each of them standing for the stream it was printed to.
     */
    private static String kind(@Nullable Key outputType) {
        ProcessOutputType type = outputType instanceof ProcessOutputType processOutputType ? processOutputType.getBaseOutputType() : null;
        if (type == ProcessOutputType.STDERR || outputType == ProcessOutputTypes.STDERR) {
            return RunOutput.STDERR;
        }
        if (type == ProcessOutputType.SYSTEM || outputType == ProcessOutputTypes.SYSTEM) {
            return RunOutput.SYSTEM;
        }
        return RunOutput.STDOUT;
    }
}
