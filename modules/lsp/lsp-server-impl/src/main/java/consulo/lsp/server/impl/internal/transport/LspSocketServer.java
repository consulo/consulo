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
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.LspProgressSource;
import consulo.lsp.server.impl.internal.LspUsageHighlighter;
import consulo.ui.UIAccess;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import org.jspecify.annotations.Nullable;

import java.net.InetAddress;
import java.net.InetSocketAddress;

/**
 * Accepts language clients on a loopback socket.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspSocketServer {
    private final Application myApplication;
    private final UIAccess myUIAccess;
    private final @Nullable LspImageExporter myImageExporter;
    private final @Nullable LspUsageHighlighter myUsageHighlighter;
    private final @Nullable LspProgressSource myProgressSource;

    private @Nullable EventLoopGroup myEventLoopGroup;
    private @Nullable Channel myChannel;

    public LspSocketServer(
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

    /**
     * @param port the port to listen on, or 0 for any free one
     * @return the port the server is bound to
     */
    public synchronized int start(int port) throws InterruptedException {
        if (myChannel != null) {
            throw new IllegalStateException("Already started");
        }

        EventLoopGroup eventLoopGroup = new NioEventLoopGroup(1);
        ServerBootstrap bootstrap = new ServerBootstrap()
            .group(eventLoopGroup)
            .channel(NioServerSocketChannel.class)
            .childHandler(new ChannelInitializer<SocketChannel>() {
                @Override
                protected void initChannel(SocketChannel channel) {
                    channel.pipeline().addLast(
                        new LspFrameDecoder(),
                        new LspFrameEncoder(),
                        new LspChannelHandler(myApplication, myUIAccess, myImageExporter, myUsageHighlighter, myProgressSource)
                    );
                }
            });

        try {
            Channel channel = bootstrap.bind(InetAddress.getLoopbackAddress(), port).sync().channel();
            myEventLoopGroup = eventLoopGroup;
            myChannel = channel;
            return ((InetSocketAddress) channel.localAddress()).getPort();
        }
        catch (InterruptedException | RuntimeException e) {
            eventLoopGroup.shutdownGracefully();
            throw e;
        }
    }

    public synchronized void stop() {
        Channel channel = myChannel;
        EventLoopGroup eventLoopGroup = myEventLoopGroup;
        myChannel = null;
        myEventLoopGroup = null;

        if (channel != null) {
            channel.close();
        }
        if (eventLoopGroup != null) {
            eventLoopGroup.shutdownGracefully();
        }
    }
}
