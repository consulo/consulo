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
import consulo.lsp.server.impl.internal.transport.LspSocketServer;
import consulo.lsp.server.impl.internal.transport.LspStdioServer;
import consulo.lsp.ui.impl.internal.LspApplicationImpl;
import consulo.lsp.ide.impl.internal.notification.LspClientPrompterImpl;
import consulo.lsp.ui.impl.internal.LspUIAccess;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;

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
        if (myLspArgs.isStdio()) {
            // the standard output belongs to the protocol: the bootstrap has sent what the process prints elsewhere
            LspStdioServer server = new LspStdioServer(
                app,
                LspUIAccess.INSTANCE,
                frontendServices,
                new FileInputStream(FileDescriptor.in),
                new FileOutputStream(FileDescriptor.out),
                () -> LspUIAccess.INSTANCE.give(() -> app.exit(true, true))
            );
            server.start();
            LOG.info("LSP server is talking over the standard streams");
            return;
        }

        LspSocketServer server = new LspSocketServer(app, LspUIAccess.INSTANCE, frontendServices);
        try {
            int port = server.start(myLspArgs.getPort());
            LOG.info("LSP server is listening on 127.0.0.1:" + port);
            System.err.println("LSP server is listening on 127.0.0.1:" + port);
        }
        catch (Exception e) {
            LOG.error("LSP server failed to start", e);
        }
    }
}
