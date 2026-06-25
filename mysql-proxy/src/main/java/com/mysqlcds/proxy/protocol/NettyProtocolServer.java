package com.mysqlcds.proxy.protocol;

import com.mysqlcds.proxy.backend.BackendDataSourceManager;
import com.mysqlcds.proxy.config.ProxyConfig;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.util.CharsetUtil;

import java.net.InetSocketAddress;
import java.util.logging.Logger;

public final class NettyProtocolServer implements ProtocolServer {
    private static final Logger LOGGER = Logger.getLogger(NettyProtocolServer.class.getName());

    private final ProxyConfig config;
    private final BackendDataSourceManager backendDataSourceManager;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private ChannelFuture bindFuture;

    public NettyProtocolServer(ProxyConfig config, BackendDataSourceManager backendDataSourceManager) {
        this.config = config;
        this.backendDataSourceManager = backendDataSourceManager;
    }

    public void start() throws InterruptedException {
        InetSocketAddress address = parseListenAddress(config.getProxy().getListen());
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();

        ServerBootstrap bootstrap = new ServerBootstrap();
        bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .option(ChannelOption.SO_BACKLOG, 1024)
                .childOption(ChannelOption.TCP_NODELAY, true)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    protected void initChannel(SocketChannel channel) {
                        ChannelPipeline pipeline = channel.pipeline();
                        pipeline.addLast(new MySqlHandshakePlaceholderHandler());
                    }
                });

        bindFuture = bootstrap.bind(address).sync();
        LOGGER.info("netty proxy listener started at " + config.getProxy().getListen());
        bindFuture.channel().closeFuture().sync();
    }

    public void stop() {
        if (bindFuture != null) {
            bindFuture.channel().close();
        }
        if (workerGroup != null) {
            workerGroup.shutdownGracefully();
        }
        if (bossGroup != null) {
            bossGroup.shutdownGracefully();
        }
    }

    private static InetSocketAddress parseListenAddress(String listen) {
        int split = listen.lastIndexOf(':');
        if (split <= 0 || split == listen.length() - 1) {
            throw new IllegalArgumentException("invalid listen address: " + listen);
        }
        String host = listen.substring(0, split);
        int port = Integer.parseInt(listen.substring(split + 1));
        return new InetSocketAddress(host, port);
    }

    private final class MySqlHandshakePlaceholderHandler extends SimpleChannelInboundHandler<Object> {
        public void channelActive(ChannelHandlerContext context) {
            // Do not fake MySQL packets. The real handshake codec is the next protocol milestone.
            context.writeAndFlush(Unpooled.copiedBuffer(
                    "mysql-cds-proxy: MySQL handshake is not implemented yet.\n",
                    CharsetUtil.UTF_8));
            context.close();
        }

        protected void channelRead0(ChannelHandlerContext context, Object message) {
            context.close();
        }
    }
}
