/*
 * Copyright 2025 traffic-hunter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traffichunter.titan.core.transport.stomp;

import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.channel.Channel;
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.channel.NetChannel;
import org.traffichunter.titan.core.channel.stomp.*;
import org.traffichunter.titan.core.channel.websocket.WebSocketChannel;
import org.traffichunter.titan.core.codec.websocket.WebSocketSide;
import org.traffichunter.titan.core.codec.stomp.StompChannelDecoder;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.core.codec.stomp.StompException;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.util.concurrent.ChannelPromise;
import org.traffichunter.titan.core.util.concurrent.Promise;
import org.traffichunter.titan.core.util.concurrent.ScheduledPromise;
import org.traffichunter.titan.core.transport.InetServer;
import org.traffichunter.titan.core.transport.option.InetClientOption;
import org.traffichunter.titan.core.transport.stomp.option.StompSessionOption;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;
import org.traffichunter.titan.core.util.Assert;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.Protocol;

/**
 * Runs STOMP over Titan's network transport.
 *
 * <p>Use {@link #open(EventLoopGroups, StompServerOption)} to create the server, configure command
 * callbacks with {@link #onStomp(Handler)}, then call {@link #start()} and
 * {@link #listen(String, int)}. Call {@link #webSocket(String)} before startup to accept WebSocket
 * connections.</p>
 *
 * <p>This type is not part of Titan's stable API and can change in any release. The supported
 * way to run a server is {@code TitanBootstrap.run(String)} with {@code titan-env.yml}.</p>
 *
 * @author yun
 */
public final class StompServer {

    private static final Logger log = LoggerFactory.getLogger(StompServer.class);

    private final InetServer inetServer;
    private final StompServerChannel serverConnection;
    private final StompServerOption option;
    private @Nullable String webSocketPath;

    private StompSessionOption childOption = StompSessionOption.DEFAULT;
    private InetClientOption childInetOption = InetClientOption.DEFAULT_INET_CLIENT_OPTION;
    private Handler<StompServerHandler> stompServerHandler = handler -> {};
    private Handler<Channel> channelHandler = channel -> {};
    private @Nullable ScheduledPromise<?> inactiveConnectionCleanupTask;

    private StompServer(
            EventLoopGroups groups,
            @Nullable InetServer inetServer,
            StompServerOption option
    ) {
        this.option = option;
        if(inetServer == null) {
            inetServer = InetServer.open(groups);
        }
        this.inetServer = inetServer;
        this.serverConnection = StompServerChannel.wrap(inetServer.channel(), option);
    }

    public static StompServer open(EventLoopGroups groups, StompServerOption option) {
        return open(groups, null, option);
    }

    public static StompServer open(EventLoopGroups groups, @Nullable InetServer inetServer, StompServerOption option) {
        return new StompServer(groups, inetServer, option);
    }

    /**
     * Selects WebSocket as the transport for accepted STOMP sessions.
     *
     * <p>This method records server configuration only. The underlying {@link InetServer} installs
     * HTTP Upgrade handling during {@link #start()}, and the STOMP decoder receives bytes only
     * after the WebSocket handshake succeeds.</p>
     *
     * @param path HTTP upgrade path; blank selects {@code /} and a leading slash is optional
     * @return this server
     */
    @CanIgnoreReturnValue
    public StompServer webSocket(String path) {
        if (inetServer.isStarted()) {
            throw new IllegalStateException("Cannot change STOMP server transport after start");
        }
        this.webSocketPath = path.isBlank() ? "/" : path.startsWith("/") ? path : "/" + path;
        return this;
    }

    /**
     * Configures STOMP framing and session negotiation for accepted client channels.
     *
     * @param option child session settings; socket settings are configured separately
     * @return this server
     */
    @CanIgnoreReturnValue
    public StompServer childOption(StompSessionOption option) {
        this.childOption = Assert.checkNotNull(option, "option");
        return this;
    }

    /**
     * Configures socket options applied to accepted client channels.
     *
     * @param option child socket options such as TCP no-delay and keep-alive
     * @return this server
     */
    @CanIgnoreReturnValue
    public StompServer childInetOption(InetClientOption option) {
        this.childInetOption = Assert.checkNotNull(option, "option");
        return this;
    }

    @CanIgnoreReturnValue
    public StompServer onChannel(Handler<Channel> channelHandler) {
        this.channelHandler = channelHandler;
        return this;
    }

    @CanIgnoreReturnValue
    public StompServer onStomp(Handler<StompServerHandler> stompServerHandler) {
        this.stompServerHandler = stompServerHandler;
        return this;
    }

    @CanIgnoreReturnValue
    public StompServer start() {
        if(isShutdown()) {
            throw new StompException("Server has been shut down");
        }

        StompSessionOption stompClientOption = serverChildSessionOption(option, childOption);
        StompServerHandler stompServerHandler = new StompServerHandlerImpl(serverConnection);
        this.stompServerHandler.handle(stompServerHandler);

        inetServer.option(option.inetServerOption())
                .childOption(childInetOption)
                .handshakeTimeout(option.connectTimeoutMillis(), TimeUnit.MILLISECONDS)
                .onChannel(channel -> {
                    if (!(channel instanceof NetChannel netChannel)) {
                        throw new IllegalArgumentException("Unsupported channel: " + channel);
                    }

                    StompClientChannel stompConnection;
                    if (webSocketPath != null) {
                        WebSocketChannel webSocketChannel = new WebSocketChannel(netChannel, WebSocketSide.SERVER, Protocol.STOMP);
                        stompConnection = StompClientChannel.wrap(webSocketChannel, stompClientOption);
                    } else {
                        stompConnection = StompClientChannel.wrap(netChannel, stompClientOption);
                    }
                    serverConnection.register(stompConnection);

                    netChannel.chain().add(new StompChannelDecoder(
                            option.maxFrameLength(), stompConnection, stompServerHandler));
                    scheduleConnectTimeout(stompConnection);

                    channelHandler.handle(stompConnection.channel());
                });

        String path = webSocketPath;
        if (path != null) {
            inetServer.upgradeWebSocket(path);
        }

        inetServer.start();
        inactiveConnectionCleanupTask = serverConnection.channel().eventLoop().scheduleAtFixedRate(
                serverConnection::cleanupInactiveConnections,
                1,
                1,
                TimeUnit.SECONDS
        );
        log.info(
                "Started STOMP server engine. session={}, version={}, sendErrorOnNoSubscriptions={}",
                serverConnection.session(),
                option.stompVersion().getVersion(),
                option.sendErrorOnNoSubscriptions()
        );

        return this;
    }

    public Promise<Void> listen(String host, int port) {
        return listen(new InetSocketAddress(host, port));
    }

    public Promise<Void> listen(InetSocketAddress address) {
        ChannelPromise channelPromise = ChannelPromise.newPromise(connection().channel());
        listen(address, channelPromise);
        return channelPromise;
    }

    public StompServerChannel connection() {
        return serverConnection;
    }

    public boolean isStart() {
        return inetServer.isStarted();
    }

    public StompServerOption option() {
        return option;
    }

    public void shutdown() {
        shutdown(30, TimeUnit.SECONDS);
    }

    public void shutdown(long timeout, TimeUnit unit) {
        ScheduledPromise<?> task = inactiveConnectionCleanupTask;
        if (task != null) {
            task.cancel();
            inactiveConnectionCleanupTask = null;
        }
        try {
            serverConnection.close();
        } finally {
            inetServer.shutdown(timeout, unit);
        }
    }

    public boolean isShutdown() {
        return inetServer.isShutdown();
    }

    private void listen(InetSocketAddress address, ChannelPromise resultPromise) {
        Assert.checkState(inetServer.isStarted(), "inetServer is not started");

        inetServer.listen(address)
                .addListener(listenFuture -> {
                    if (listenFuture.isSuccess()) {
                        log.info("STOMP server listening on {}", address);
                        resultPromise.success();
                    } else {
                        resultPromise.fail(new StompException("Failed to listen on address " + address, listenFuture.error()));
                    }
                });
    }

    /**
     * Closes a connection that has not completed CONNECT in time. Heart-beats only start after
     * CONNECT, so nothing else would notice a connection that never sends it.
     */
    private void scheduleConnectTimeout(StompClientChannel connection) {
        long timeout = option.connectTimeoutMillis();
        if (timeout == 0) {
            return;
        }

        connection.channel().eventLoop().schedule(() -> {
            if (connection.isConnected() || connection.channel().isClosed()) {
                return;
            }
            log.warn("Closing STOMP connection that did not CONNECT in time. session={}, timeoutMillis={}",
                    connection.session(), timeout);
            StompProtocolMetrics.processWide().errorSent(StompErrorCode.CONNECT_TIMEOUT);
            connection.send(StompErrorCode.CONNECT_TIMEOUT.frame(
                    "CONNECT was not received within " + timeout + " ms."));
            connection.close();
        }, timeout, TimeUnit.MILLISECONDS);
    }

    private static StompSessionOption serverChildSessionOption(StompServerOption option, StompSessionOption childOption) {
        return StompSessionOption.builder()
                .version(option.stompVersion())
                .autoComputeContentLength(childOption.autoComputeContentLength())
                .heartbeatX(option.heartbeatX())
                .heartbeatY(option.heartbeatY())
                .maxFrameLength(option.maxFrameLength())
                .build();
    }
}
