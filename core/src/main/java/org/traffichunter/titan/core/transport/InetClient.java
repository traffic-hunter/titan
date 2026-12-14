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
package org.traffichunter.titan.core.transport;

import java.net.InetSocketAddress;
import java.net.SocketOption;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.channel.Channel;
import org.traffichunter.titan.core.channel.ChannelHandShakeEventListener;
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.channel.NetChannel;
import org.traffichunter.titan.core.channel.NewIONetChannel;
import org.traffichunter.titan.core.util.concurrent.Promise;
import org.traffichunter.titan.core.net.TlsContext;
import org.traffichunter.titan.core.net.TlsHandler;
import org.traffichunter.titan.core.net.TlsSide;
import org.traffichunter.titan.core.transport.option.InetClientOption;
import org.traffichunter.titan.core.transport.websocket.WebSocketClient;
import org.traffichunter.titan.core.util.Handler;
import org.traffichunter.titan.core.util.Noop;
import org.traffichunter.titan.core.util.Protocol;
import org.traffichunter.titan.core.util.buffer.Buffer;

/**
 * TCP client transport that can own multiple outbound channels.
 *
 * <p>The client lifecycle is intentionally separate from connection state. Each call to
 * {@link #connect(InetSocketAddress, long, TimeUnit)} creates and registers a new channel,
 * so per-connection state remains on the {@link NetChannel} itself.</p>
 *
 * @author yungwang-o
 */
public class InetClient extends AbstractTransport<NetChannel> {

    private static final Logger log = LoggerFactory.getLogger(InetClient.class);

    private final AtomicReference<State> state = new AtomicReference<>(State.INIT);
    private final InetClientOption option;
    private Handler<Channel> channelHandler = channel -> {};

    private volatile @Nullable TlsContext tlsContext;

    private InetClient(EventLoopGroups groups, InetClientOption option) {
        super(NewIONetChannel.class, groups);
        this.option = option;
    }

    public static InetClient open(EventLoopGroups groups) {
        return open(groups, InetClientOption.DEFAULT_INET_CLIENT_OPTION);
    }

    public static InetClient open(EventLoopGroups groups, InetClientOption option) {
        return new InetClient(groups, option);
    }

    /**
     * Registers a callback invoked for the opened channel.
     *
     * <p>The callback may run on an event-loop thread. Do not run blocking code here.</p>
     */
    @CanIgnoreReturnValue
    public InetClient onChannel(Handler<Channel> channelHandler) {
        this.channelHandler = channelHandler;
        return this;
    }

    /**
     * Creates a WebSocket client view over this TCP client using the default upgrade path.
     *
     * <p>The returned wrapper owns WebSocket handshake and framing behavior, while this
     * {@code InetClient} continues to own event loops, socket creation, TLS, and shutdown.</p>
     *
     * @param subProtocol application protocol advertised by the WebSocket handshake
     * @return a WebSocket transport backed by this client
     */
    @CanIgnoreReturnValue
    public WebSocketClient upgradeWebSocket(Protocol subProtocol) {
        return new WebSocketClient(this, subProtocol);
    }

    /**
     * Creates a WebSocket client view using an explicit HTTP upgrade path.
     *
     * <p>No network exchange occurs here. The HTTP Upgrade request is sent when the returned
     * client connects.</p>
     *
     * @param subProtocol application protocol advertised by the WebSocket handshake
     * @param path HTTP request path; a leading slash is optional
     * @return a WebSocket transport backed by this client
     */
    @CanIgnoreReturnValue
    public WebSocketClient upgradeWebSocket(Protocol subProtocol, String path) {
        return new WebSocketClient(this, subProtocol, path);
    }

    @CanIgnoreReturnValue
    public InetClient tls(TlsContext tlsContext) {
        if (isStarted()) {
            throw new IllegalStateException("TLS context already started");
        }
        if (tlsContext.side() != TlsSide.CLIENT) {
            throw new IllegalStateException("InetClient requires a client-side TLS context");
        }

        this.tlsContext = tlsContext;
        return this;
    }

    @Override
    public void start() {
        if (!state.compareAndSet(State.INIT, State.STARTED)) {
            throw new IllegalStateException("Cannot start client from state=" + state.get());
        }

        try {
            groups().start();
        } catch (RuntimeException e) {
            state.compareAndSet(State.STARTED, State.INIT);
            throw e;
        }
    }

    public Promise<NetChannel> connect(String host, int port) {
        return connect(host, port, 30, TimeUnit.SECONDS);
    }

    public Promise<NetChannel> connect(String host, int port, long timeout, TimeUnit unit) {
        return connect(new InetSocketAddress(host, port), timeout, unit);
    }

    public Promise<NetChannel> connect(InetSocketAddress remoteAddress, long timeOut, TimeUnit timeUnit) {
        Promise<NetChannel> validate = validateConnection();
        if (validate != null) {
            return validate;
        }

        NetChannel channel;
        try {
            channel = createChannel();
        } catch (RuntimeException error) {
            return Promise.failedPromise(groups().secondaryGroup(), error);
        }

        Promise<NetChannel> connectResult = Promise.newPromise(channel.eventLoop());
        connectResult.addListener(done -> {
            if (!done.isSuccess()) {
                destroyChannel(channel);
            }
        });

        try {
            TlsContext tlsCtx = tlsContext;
            TlsHandler tlsHandler = null;
            if (tlsCtx != null) {
                tlsHandler = tlsCtx.newHandler(remoteAddress.getHostString(), remoteAddress.getPort());
                channel.chain().addFirst(tlsHandler);
            }

            TlsHandler configuredTlsHandler = tlsHandler;
            channel.connect(remoteAddress, timeOut, timeUnit)
                    .onSuccess(promise -> {
                        if (configuredTlsHandler == null) {
                            connectResult.success(channel);
                            return;
                        }

                        configuredTlsHandler.handshake(channel)
                                .onSuccess(ignored -> connectResult.success(channel))
                                .onFailure(connectResult::fail);
                    }).onFailure(connectResult::fail);
        } catch (RuntimeException error) {
            connectResult.fail(error);
        }

        return connectResult;
    }

    @Override
    public Promise<Void> send(@Owning Buffer buffer) {
        if (channels().isEmpty()) {
            buffer.release();
            log.error("Not ready to connect");
            return Promise.failedPromise(groups().secondaryGroup(), new ClientException("Not ready to connect"));
        }

        // Outbound sends are distributed across the currently registered client channels.
        NetChannel channel = channelRegistry.selector().next();
        return send(channel, buffer);
    }

    public Promise<Void> send(NetChannel channel, @Owning Buffer buffer) {
        if (state.get() != State.STARTED || channel.isClosed() || !channel.isConnected()) {
            buffer.release();
            log.error("Not ready to connect");
            return Promise.failedPromise(groups().secondaryGroup(), new ClientException("Not ready to connect"));
        }

        Promise<Void> result = channel.writeAndFlush(buffer);
        result.onFailure(error -> log.error("Failed to send data = {}", buffer, error));
        return result;
    }

    public <C> Promise<C> failedPromise(Throwable error) {
        return Promise.failedPromise(groups().secondaryGroup(), error);
    }

    public void disconnect(NetChannel channel) {
        destroyChannel(channel);
    }

    public void shutdown() {
        shutdown(30, TimeUnit.SECONDS);
    }

    @Override
    public void shutdown(long timeOut, TimeUnit timeUnit) {
        State current = state.get();

        if (current == State.SHUTDOWN) {
            log.warn("Client is already shutdown");
            return;
        }
        if (current == State.INIT) {
            log.warn("Client is not started");
            return;
        }
        if (!state.compareAndSet(current, State.SHUTDOWN)) {
            log.warn("Client shutdown skipped. state={}", state.get());
            return;
        }

        log.info("Closing client...");
        channels().forEach(this::destroyChannel);
        groups().gracefullyShutdown(timeOut, timeUnit);
        log.info("Closed client");
    }

    @Override
    public boolean isStarted() {
        return state.get() == State.STARTED;
    }

    @Override
    public boolean isShutdown() {
        return state.get() == State.SHUTDOWN && groups().isShuttingDown();
    }

    @SuppressWarnings("unchecked")
    private void applyClientOption(NetChannel channel, InetClientOption option) {
        option.socketOptions().forEach((k, v) -> {
            channel.setOption((SocketOption<Object>) k, v);
        });
    }

    private @Nullable Promise<NetChannel> validateConnection() {
        State current = state.get();
        if (current == State.INIT) {
            return Promise.failedPromise(groups().secondaryGroup(), new ClientException("Client is not started"));
        }
        if (current == State.SHUTDOWN) {
            return Promise.failedPromise(groups().secondaryGroup(), new ClientException("Client is shutdown"));
        }
        return null;
    }

    private NetChannel createChannel() {
        NetChannel channel = newChannel(new ClientChannelConnector());
        try {
            channelHandler.handle(channel);
            applyClientOption(channel, option);
            groups().register(channel);
            return channel;
        } catch (RuntimeException error) {
            try {
                destroyChannel(channel);
            } catch (RuntimeException closeError) {
                if (closeError != error) {
                    error.addSuppressed(closeError);
                }
            } finally {
                channelRegistry.removeChannel(channel);
            }
            throw error;
        }
    }

    private enum State {
        INIT,
        STARTED,
        SHUTDOWN
    }

    @Noop
    private static final class ClientChannelConnector implements ChannelHandShakeEventListener {

        @Override
        public void accept(Channel channel) {
        }
    }
}
