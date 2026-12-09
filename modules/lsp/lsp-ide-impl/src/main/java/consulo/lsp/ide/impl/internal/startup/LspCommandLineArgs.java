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

import consulo.application.impl.internal.start.CommandLineArgs;
import org.jspecify.annotations.Nullable;
import org.kohsuke.args4j.Option;

/**
 * The options of the language server process: how a client reaches it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspCommandLineArgs extends CommandLineArgs {
    public static final String STDIO = "--stdio";

    @Option(name = STDIO, usage = "Talk to the client over the standard streams, and exit when it is gone")
    private boolean myStdio;

    @Option(name = "--port", metaVar = "<port>", usage = "Port to wait for a client on, 0 for any free one")
    private int myPort;

    @Option(name = "--pipe", metaVar = "<file>", usage = "Talk to clients over this socket file, and exit when the last one is gone")
    private @Nullable String myPipe;

    @Option(name = "--mcp", metaVar = "<file>", usage = "Serve the tools of MCP over this socket file, along with --pipe")
    private @Nullable String myMcp;

    @Option(name = "--mcp-tools", metaVar = "<names>", usage = "Names of the MCP tools to offer, separated by commas; all by default")
    private @Nullable String myMcpTools;

    @Option(name = "--dumb-wait", usage = "Answer requests only once the projects are imported and indexed")
    private boolean myDumbWait;

    @Option(name = "--no-client-watch", usage = "Look for changed files before a request, for a client which does not report them")
    private boolean myNoClientWatch;

    public boolean isStdio() {
        return myStdio;
    }

    public int getPort() {
        return myPort;
    }

    public @Nullable String getPipe() {
        return myPipe;
    }

    public @Nullable String getMcp() {
        return myMcp;
    }

    public @Nullable String getMcpTools() {
        return myMcpTools;
    }

    public boolean isDumbWait() {
        return myDumbWait;
    }

    public boolean isNoClientWatch() {
        return myNoClientWatch;
    }
}
