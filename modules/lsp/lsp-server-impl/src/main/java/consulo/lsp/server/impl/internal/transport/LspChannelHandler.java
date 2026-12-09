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
import consulo.lsp.server.impl.internal.LspFrontendServices;
import consulo.lsp.server.impl.internal.LspServerOptions;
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
    private final LspFrontendServices myFrontendServices;
    private final LspServerOptions myOptions;

    private @Nullable LspSession mySession;

    public LspChannelHandler(Application application, UIAccess uiAccess, LspFrontendServices frontendServices, LspServerOptions options) {
        myApplication = application;
        myUIAccess = uiAccess;
        myFrontendServices = frontendServices;
        myOptions = options;
    }

    @Override
    public void channelActive(ChannelHandlerContext context) throws Exception {
        mySession = new LspSession(myApplication, myUIAccess, myFrontendServices, myOptions, context::writeAndFlush, context::close);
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
