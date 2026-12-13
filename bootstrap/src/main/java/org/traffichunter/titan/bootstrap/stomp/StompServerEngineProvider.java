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
package org.traffichunter.titan.bootstrap.stomp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import org.traffichunter.titan.bootstrap.Configurations;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.spi.ManagedServer;
import org.traffichunter.titan.bootstrap.spi.NetworkServerEngineProvider;
import org.traffichunter.titan.core.channel.ChannelInBoundHandler;
import org.traffichunter.titan.core.channel.ChannelOutBoundHandler;
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.channel.stomp.StompUserAuthentication;
import org.traffichunter.titan.core.net.JdkTlsContext;
import org.traffichunter.titan.core.net.TlsClientAuth;
import org.traffichunter.titan.core.net.TlsOptions;
import org.traffichunter.titan.core.net.TlsSide;
import org.traffichunter.titan.core.net.TlsVersion;
import org.traffichunter.titan.core.transport.InetServer;
import org.traffichunter.titan.core.transport.option.InetServerOption;
import org.traffichunter.titan.core.transport.stomp.StompServer;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;

/**
 * Service provider for STOMP-over-TCP server engines.
 *
 * <p>The provider translates the bootstrap {@code stomp} and {@code options} settings into
 * {@link StompServerOption} and {@link InetServerOption}, then installs any externally supplied
 * channel handlers on accepted STOMP child channels.</p>
 */
public class StompServerEngineProvider implements NetworkServerEngineProvider {

    private final boolean webSocket;

    private final List<ChannelInBoundHandler> inboundHandlers = new ArrayList<>();
    private final List<ChannelOutBoundHandler> outboundHandlers = new ArrayList<>();

    public StompServerEngineProvider() {
        this(false);
    }

    protected StompServerEngineProvider(boolean webSocket) {
        this.webSocket = webSocket;
    }

    /**
     * Adds the handler after the STOMP decoder. The decoder hands frames to the server handler
     * and passes no frames on, so this handler never receives STOMP frames.
     */
    @Override
    @CanIgnoreReturnValue
    public NetworkServerEngineProvider setInboundHandler(ChannelInBoundHandler channelInBoundHandler) {
        inboundHandlers.add(channelInBoundHandler);
        return this;
    }

    @Override
    @CanIgnoreReturnValue
    public NetworkServerEngineProvider setOutboundHandler(ChannelOutBoundHandler channelOutBoundHandler) {
        outboundHandlers.add(channelOutBoundHandler);
        return this;
    }

    @Override
    public ManagedServer create(final ServerSettings settings) {
        InetServerOption inetOption = inetServerOption(settings.options());
        StompServerOption stompServerOption = stompServerOption(settings.stomp(), inetOption);

        // One listening socket registers on one event loop, so more accept threads would sit idle.
        EventLoopGroups groups = EventLoopGroups.group(1, settings.worker());
        InetServer inetServer = InetServer.open(groups);
        if (settings.tls().enabled()) {
            inetServer.tls(new JdkTlsContext(tlsOptions(settings.tls())));
        }
        StompServer server = StompServer.open(groups, inetServer, stompServerOption);
        if (webSocket) {
            server.webSocket(settings.path());
        }
        server.onChannel(channel -> {
                    inboundHandlers.forEach(inboundHandler ->
                            channel.chain().add(inboundHandler)
                    );
                    outboundHandlers.forEach(outboundHandler ->
                            channel.chain().add(outboundHandler)
                    );
                });

        return new StompManagedServer(server, settings);
    }

    @Override
    public ServerSettings.Transport transport() {
        return webSocket ? ServerSettings.Transport.WEBSOCKET : ServerSettings.Transport.TCP;
    }

    private static InetServerOption inetServerOption(final ServerSettings.SocketSettings options) {
        InetServerOption.Builder builder = InetServerOption.builder()
                .reuseAddress(options.reuseAddress())
                .childTcpNoDelay(options.tcpNoDelay())
                .childKeepAlive(options.keepAlive());
        if (options.sendBufferSize() != null) {
            builder.childSendBufferSize(options.sendBufferSize());
        }
        if (options.receiveBufferSize() != null) {
            // Accepted sockets take their receive buffer from the listening socket before the
            // handshake, which is the only time a window above 64KiB can be agreed.
            builder.receiveBufferSize(options.receiveBufferSize());
            builder.childReceiveBufferSize(options.receiveBufferSize());
        }
        return builder.build();
    }

    private static TlsOptions tlsOptions(final ServerSettings.TlsSettings settings) {
        return TlsOptions.builder()
                .side(TlsSide.SERVER)
                .versions(TlsVersion.values())
                .clientAuth(TlsClientAuth.valueOf(settings.clientAuth().toUpperCase(Locale.ROOT)))
                .keyStore(
                        Path.of(settings.path()),
                        settings.type(),
                        settings.storePassword(),
                        settings.keyPassword()
                )
                .build();
    }

    private static StompServerOption stompServerOption(
            final ServerSettings.StompSettings stomp,
            final InetServerOption inetOption
    ) {
        StompServerOption.StompServerOptionBuilder builder = StompServerOption.builder()
                .maxFrameLength(stomp.maxFrameLength())
                .heartbeatX(stomp.heartbeatSendMillis())
                .heartbeatY(stomp.heartbeatReceiveMillis())
                .connectTimeoutMillis(stomp.connectTimeoutMillis())
                .maxSubscriptionsByClient(stomp.maxSubscriptionsByClient())
                .serverName(Configurations.name())
                .inetServerOption(inetOption);
        if (!stomp.users().isEmpty()) {
            builder.authentication(new StompUserAuthentication(stomp.users()));
        }
        return builder.build();
    }
}
