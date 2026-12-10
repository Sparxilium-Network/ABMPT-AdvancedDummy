// SPDX-License-Identifier: AGPL-3.0-or-later
package net.sparxilium.abmpt.advanceddummy.mcp;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.HttpUtil;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.timeout.ReadTimeoutHandler;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.function.Consumer;

/**
 * 以 Netty（Minecraft 本身附帶）提供 MCP Streamable HTTP，無 session：
 * 每個 POST /mcp 是一則 JSON-RPC 訊息，回應以 application/json 直接回傳，不使用 SSE。
 * 綁定設定的位址（預設 127.0.0.1），來源不在白名單上的連線一建立就關閉。工具在獨立的執行緒池執行，不佔用 Netty 的 I/O 執行緒。
 */
public final class McpHttpServer {
    private static final int MAX_BODY = 1024 * 1024;
    private static final Gson GSON = new Gson();

    private final McpProtocol protocol;
    private final HttpGuard guard;
    private final int port;
    private final Consumer<String> log;
    private final ExecutorService workers = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("advanceddummy-mcp-", 0).factory());
    private EventLoopGroup group;
    private Channel channel;

    private final InetAddress bind;
    /** 已經記過 log 的被拒來源（同一個來源只記一次，避免洗版）。 */
    private final java.util.Set<InetAddress> rejected = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 只綁定 127.0.0.1。 */
    public McpHttpServer(McpProtocol protocol, HttpGuard guard, int port, Consumer<String> log) {
        this(protocol, guard, HttpGuard.parseIp("127.0.0.1"), port, log);
    }

    public McpHttpServer(McpProtocol protocol, HttpGuard guard, InetAddress bind, int port, Consumer<String> log) {
        this.protocol = protocol;
        this.guard = guard;
        this.bind = bind;
        this.port = port;
        this.log = log;
    }

    public void start() throws InterruptedException {
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "advanceddummy-mcp-io");
            t.setDaemon(true);
            return t;
        };
        group = new MultiThreadIoEventLoopGroup(1, tf, NioIoHandler.newFactory());
        ServerBootstrap b = new ServerBootstrap()
                .group(group)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline()
                                .addLast(new ReadTimeoutHandler(120))
                                .addLast(new HttpServerCodec())
                                .addLast(new HttpObjectAggregator(MAX_BODY))
                                .addLast(new Handler());
                    }
                });
        // 明確綁定設定的位址（預設 IPv4 127.0.0.1）：getLoopbackAddress() 在偏好 IPv6 的 JVM（例如部分啟動器）
        // 會回傳 ::1，導致連 127.0.0.1 的用戶端被拒絕。
        channel = b.bind(new InetSocketAddress(bind, port)).sync().channel();
    }

    public void stop() {
        // 等到監聽的 socket 關閉，讓設定畫面可以馬上用同一個埠重新啟動
        if (channel != null) channel.close().syncUninterruptibly();
        if (group != null) group.shutdownGracefully(0, 2, java.util.concurrent.TimeUnit.SECONDS).awaitUninterruptibly(5_000);
        workers.shutdownNow();
    }

    private final class Handler extends SimpleChannelInboundHandler<FullHttpRequest> {
        /** 連線一建立就檢查來源：不在白名單上的直接關閉，不讀任何資料。 */
        @Override
        public void channelActive(ChannelHandlerContext ctx) throws Exception {
            InetAddress remote = ctx.channel().remoteAddress() instanceof InetSocketAddress a ? a.getAddress() : null;
            if (!guard.clientOk(remote)) {
                if (remote != null && rejected.add(remote)) {
                    log.accept("Rejected MCP connection from " + remote.getHostAddress() + " (not in allowedClients)");
                }
                ctx.close();
                return;
            }
            super.channelActive(ctx);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest req) {
            boolean keepAlive = HttpUtil.isKeepAlive(req);
            String path = req.uri();
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);

            if (!guard.hostOk(req.headers().get(HttpHeaderNames.HOST))
                    || !guard.originOk(req.headers().get(HttpHeaderNames.ORIGIN))) {
                send(ctx, HttpResponseStatus.FORBIDDEN, "text/plain", "Forbidden", keepAlive);
                return;
            }
            if (path.equals("/health")) {
                send(ctx, HttpResponseStatus.OK, "text/plain", "ok", keepAlive);
                return;
            }
            if (!path.equals("/mcp")) {
                send(ctx, HttpResponseStatus.NOT_FOUND, "text/plain", "Not Found", keepAlive);
                return;
            }
            if (!guard.tokenOk(req.headers().get(HttpHeaderNames.AUTHORIZATION))) {
                FullHttpResponse r = response(HttpResponseStatus.UNAUTHORIZED, "text/plain", "Unauthorized");
                r.headers().set(HttpHeaderNames.WWW_AUTHENTICATE, "Bearer");
                write(ctx, r, keepAlive);
                return;
            }
            if (!req.method().equals(HttpMethod.POST)) {
                FullHttpResponse r = response(HttpResponseStatus.METHOD_NOT_ALLOWED, "text/plain", "Method Not Allowed");
                r.headers().set(HttpHeaderNames.ALLOW, "POST");
                write(ctx, r, keepAlive);
                return;
            }
            JsonElement body;
            try {
                body = JsonParser.parseString(req.content().toString(StandardCharsets.UTF_8));
            } catch (JsonParseException e) {
                JsonObject err = McpProtocol.error(null, -32700, "Parse error");
                send(ctx, HttpResponseStatus.BAD_REQUEST, "application/json", GSON.toJson(err), keepAlive);
                return;
            }
            workers.execute(() -> {
                JsonObject reply;
                try {
                    reply = protocol.handle(body);
                } catch (RuntimeException e) {
                    log.accept("MCP request failed: " + e);
                    reply = McpProtocol.error(null, -32603, "Internal error");
                }
                if (reply == null) {
                    send(ctx, HttpResponseStatus.ACCEPTED, "text/plain", "", keepAlive);
                } else {
                    send(ctx, HttpResponseStatus.OK, "application/json", GSON.toJson(reply), keepAlive);
                }
            });
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            ctx.close();
        }
    }

    private static FullHttpResponse response(HttpResponseStatus status, String type, String body) {
        FullHttpResponse r = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status,
                Unpooled.copiedBuffer(body, StandardCharsets.UTF_8));
        r.headers().set(HttpHeaderNames.CONTENT_TYPE, type + "; charset=utf-8");
        r.headers().setInt(HttpHeaderNames.CONTENT_LENGTH, r.content().readableBytes());
        return r;
    }

    private static void send(ChannelHandlerContext ctx, HttpResponseStatus status, String type, String body, boolean keepAlive) {
        write(ctx, response(status, type, body), keepAlive);
    }

    private static void write(ChannelHandlerContext ctx, FullHttpResponse r, boolean keepAlive) {
        if (keepAlive) {
            r.headers().set(HttpHeaderNames.CONNECTION, "keep-alive");
            ctx.writeAndFlush(r);
        } else {
            ctx.writeAndFlush(r).addListener(ChannelFutureListener.CLOSE);
        }
    }
}
