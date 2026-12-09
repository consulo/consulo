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
package consulo.lsp.ide.impl.internal.startup;

import consulo.application.Application;
import consulo.application.impl.internal.start.ApplicationStarter;
import consulo.application.impl.internal.start.CommandLineArgs;
import consulo.application.internal.ApplicationEx;
import consulo.application.internal.StartupProgress;
import consulo.application.ui.UISettings;
import consulo.component.internal.ComponentBinding;
import consulo.container.util.StatCollector;
import consulo.logging.Logger;
import consulo.lsp.ide.impl.internal.LspBackgroundProgress;
import consulo.lsp.ide.impl.internal.LspImageExporterImpl;
import consulo.lsp.ide.impl.internal.LspUsageHighlighterImpl;
import consulo.lsp.ide.impl.internal.parameterInfo.LspSignatureHelperImpl;
import consulo.lsp.server.impl.internal.LspFrontendServices;
import consulo.lsp.server.impl.internal.LspProjects;
import consulo.lsp.server.impl.internal.LspServerOptions;
import consulo.lsp.server.impl.internal.transport.LspSocketServer;
import consulo.lsp.server.impl.internal.transport.LspStreamServer;
import consulo.lsp.ui.impl.internal.LspApplicationImpl;
import consulo.lsp.ide.impl.internal.notification.LspClientPrompterImpl;
import consulo.lsp.ui.impl.internal.LspUIAccess;
import consulo.mcpServer.impl.internal.McpDispatcher;
import consulo.mcpServer.impl.internal.stream.McpStreamServer;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspApplicationStarter extends ApplicationStarter {
    private static final Logger LOG = Logger.getInstance(LspApplicationStarter.class);

    private static final int EDITOR_TAB_LIMIT = 100_000;

    private final LspCommandLineArgs myLspArgs;

    public LspApplicationStarter(LspCommandLineArgs args, StatCollector stat) {
        super(args, stat);
        myLspArgs = args;
    }

    @Override
    public @Nullable StartupProgress createSplash(CommandLineArgs args) {
        return null;
    }

    @Override
    protected Application createApplication(
        ComponentBinding componentBinding,
        boolean isHeadlessMode,
        SimpleReference<StartupProgress> splashRef,
        CommandLineArgs args
    ) {
        return new LspApplicationImpl(componentBinding, splashRef);
    }

    @Override
    protected void main(StatCollector stat, Runnable appInitializeMark, ApplicationEx app, boolean newConfigFolder, CommandLineArgs args) {
        appInitializeMark.run();

        // the client has the tabs: the server must not close the editor of a file the client still has open
        UISettings.getInstance().EDITOR_TAB_LIMIT = EDITOR_TAB_LIMIT;

        LspImageExporterImpl imageExporter = new LspImageExporterImpl();
        LspFrontendServices frontendServices = new LspFrontendServices(
            imageExporter,
            new LspUsageHighlighterImpl(),
            app.getInstance(LspBackgroundProgress.class),
            new LspSignatureHelperImpl(),
            client -> {
                LspClientPrompterImpl prompter = new LspClientPrompterImpl(client, imageExporter);
                LspUIAccess.INSTANCE.installPrompter(prompter);
                return () -> LspUIAccess.INSTANCE.removePrompter(prompter);
            }
        );
        LspServerOptions options = new LspServerOptions(myLspArgs.isDumbWait(), !myLspArgs.isNoClientWatch());
        if (myLspArgs.isStdio()) {
            // the standard output belongs to the protocol: the bootstrap has sent what the process prints elsewhere
            LspStreamServer server = new LspStreamServer(
                app,
                LspUIAccess.INSTANCE,
                frontendServices,
                options,
                new FileInputStream(FileDescriptor.in),
                new FileOutputStream(FileDescriptor.out),
                () -> LspUIAccess.INSTANCE.give(() -> app.exit(true, true))
            );
            server.start();
            LOG.info("LSP server is talking over the standard streams");
            return;
        }

        String pipe = myLspArgs.getPipe();
        if (pipe != null) {
            // the project is open before a client can ask to open it
            openProject(app).whenComplete((value, error) -> listen(app, frontendServices, options, Path.of(pipe)));
            return;
        }

        LspSocketServer server = new LspSocketServer(app, LspUIAccess.INSTANCE, frontendServices, options);
        try {
            int port = server.start(myLspArgs.getPort());
            LOG.info("LSP server is listening on 127.0.0.1:" + port);
            System.err.println("LSP server is listening on 127.0.0.1:" + port);
        }
        catch (Exception e) {
            LOG.error("LSP server failed to start", e);
        }
    }

    private CompletableFuture<?> openProject(Application app) {
        String folder = myLspArgs.getFile();
        if (folder == null) {
            return CompletableFuture.completedFuture(null);
        }
        return LspProjects.open(app, LspUIAccess.INSTANCE, Path.of(folder));
    }

    private void listen(ApplicationEx app, LspFrontendServices frontendServices, LspServerOptions options, Path pipe) {
        Runnable exit = () -> LspUIAccess.INSTANCE.give(() -> app.exit(true, true));
        LspSocketFileServer server = new LspSocketFileServer(exit);
        try {
            server.listen(
                pipe,
                (input, output, closer) -> new LspStreamServer(app, LspUIAccess.INSTANCE, frontendServices, options, input, output, closer).start()
            );

            String mcp = myLspArgs.getMcp();
            if (mcp != null) {
                McpDispatcher dispatcher = app.getInstance(McpDispatcher.class);
                String toolNames = myLspArgs.getMcpTools();
                Set<String> tools = toolNames == null ? null : Set.copyOf(List.of(toolNames.split(",")));
                server.listen(
                    Path.of(mcp),
                    (input, output, closer) -> new McpStreamServer(dispatcher, tools, () -> LspProjects.prepare(app, options), input, output, closer).start()
                );
            }
            LOG.info("LSP server is listening on " + pipe + (mcp == null ? "" : ", its tools on " + mcp));
        }
        catch (IOException e) {
            LOG.error("LSP server failed to start", e);
            exit.run();
        }
    }
}
