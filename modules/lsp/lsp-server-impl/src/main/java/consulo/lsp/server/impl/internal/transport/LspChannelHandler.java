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
package consulo.lsp.server.impl.internal.transport;

import consulo.application.Application;
import consulo.logging.Logger;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.LspProgressSource;
import consulo.lsp.server.impl.internal.LspUsageHighlighter;
import consulo.lsp.server.impl.internal.LspSession;
import consulo.ui.UIAccess;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import org.jspecify.annotations.Nullable;

/**
 * One connection is one session.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspChannelHandler extends SimpleChannelInboundHandler<String> {
    private static final Logger LOG = Logger.getInstance(LspChannelHandler.class);

    private final Application myApplication;
    private final UIAccess myUIAccess;
    private final @Nullable LspImageExporter myImageExporter;
    private final @Nullable LspUsageHighlighter myUsageHighlighter;
    private final @Nullable LspProgressSource myProgressSource;

    private @Nullable LspSession mySession;

    public LspChannelHandler(
        Application application,
        UIAccess uiAccess,
        @Nullable LspImageExporter imageExporter,
        @Nullable LspUsageHighlighter usageHighlighter,
        @Nullable LspProgressSource progressSource
    ) {
        myApplication = application;
        myUIAccess = uiAccess;
        myImageExporter = imageExporter;
        myUsageHighlighter = usageHighlighter;
        myProgressSource = progressSource;
    }

    @Override
    public void channelActive(ChannelHandlerContext context) throws Exception {
        mySession = new LspSession(
            myApplication,
            myUIAccess,
            myImageExporter,
            myUsageHighlighter,
            myProgressSource,
            context::writeAndFlush,
            context::close
        );
        super.channelActive(context);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext context, String message) {
        LspSession session = mySession;
        if (session != null) {
            session.handle(message);
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext context) throws Exception {
        LspSession session = mySession;
        if (session != null) {
            session.dispose();
        }
        mySession = null;
        super.channelInactive(context);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
        LOG.warn("LSP connection failed", cause);
        context.close();
    }
}
