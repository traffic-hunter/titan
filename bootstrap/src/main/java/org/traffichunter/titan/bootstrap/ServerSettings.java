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
package org.traffichunter.titan.bootstrap;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.net.TlsClientAuth;
import org.traffichunter.titan.core.net.TlsOptions;
import org.traffichunter.titan.core.net.TlsSide;
import org.traffichunter.titan.core.net.TlsVersion;

/**
 * Normalized configuration for the one server a Titan process runs.
 *
 * <p>The YAML layer keeps user input as written. This record applies defaults
 * and validates values, so providers read settings that are already checked.</p>
 */
public record ServerSettings(
        Transport transport,
        String host,
        int port,
        int worker,
        String path,
        SocketSettings options,
        TlsSettings tls,
        StompSettings stomp
) {

    public ServerSettings(
            Transport transport,
            @Nullable String host,
            int port,
            int worker,
            @Nullable String path,
            @Nullable SocketSettings options,
            @Nullable TlsSettings tls,
            @Nullable StompSettings stomp
    ) {
        if (port <= 0 || port > 65535) {
            throw new IllegalArgumentException("port must be in range 1..65535");
        }
        if (worker < 0) {
            throw new IllegalArgumentException("worker must be zero or greater");
        }
        this.transport = transport;
        this.host = host == null || host.isBlank() ? "0.0.0.0" : host;
        this.port = port;
        this.worker = worker == 0 ? Runtime.getRuntime().availableProcessors() * 2 : worker;
        this.path = path == null || path.isBlank() ? "/" : path;
        this.options = options == null ? SocketSettings.defaults() : options;
        this.tls = tls == null ? TlsSettings.disabled() : tls;
        this.stomp = stomp == null ? StompSettings.defaults() : stomp;
    }

    public String serverName() {
        return transport.value();
    }

    public enum Transport {
        TCP,
        WEBSOCKET;

        public String value() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** TCP socket options. A {@code null} buffer size leaves the operating system default. */
    public record SocketSettings(
            boolean reuseAddress,
            boolean tcpNoDelay,
            boolean keepAlive,
            @Nullable Integer sendBufferSize,
            @Nullable Integer receiveBufferSize
    ) {

        public SocketSettings {
            if (sendBufferSize != null && sendBufferSize <= 0) {
                throw new IllegalArgumentException("send-buffer-size must be greater than zero");
            }
            if (receiveBufferSize != null && receiveBufferSize <= 0) {
                throw new IllegalArgumentException("receive-buffer-size must be greater than zero");
            }
        }

        public static SocketSettings defaults() {
            return new SocketSettings(true, true, false, null, null);
        }
    }

    public record StompSettings(
            int maxFrameLength,
            long heartbeatSendMillis,
            long heartbeatReceiveMillis,
            long connectTimeoutMillis,
            int maxSubscriptionsByClient,
            int maxMessageBlockSize,
            int maxMessageBlockBytes,
            Map<String, String> users
    ) {

        public static final int MESSAGE_BLOCK_SIZE_LIMIT = 64;
        // A connection's write buffer resumes below 32KiB, and one block must fit under that.
        public static final int MESSAGE_BLOCK_BYTES_LIMIT = 32 * 1024;

        public StompSettings {
            if (maxFrameLength <= 0) {
                throw new IllegalArgumentException("max-frame-length must be greater than zero");
            }
            if (heartbeatSendMillis < 0 || heartbeatReceiveMillis < 0) {
                throw new IllegalArgumentException("heartbeat values must be zero or greater");
            }
            if (connectTimeoutMillis < 0) {
                throw new IllegalArgumentException("connect-timeout-millis must be zero or greater");
            }
            if (maxSubscriptionsByClient <= 0) {
                throw new IllegalArgumentException("max-subscriptions-by-client must be greater than zero");
            }
            if (maxMessageBlockSize < 1 || maxMessageBlockSize > MESSAGE_BLOCK_SIZE_LIMIT) {
                throw new IllegalArgumentException(
                        "max-message-block-size must be between 1 and " + MESSAGE_BLOCK_SIZE_LIMIT);
            }
            if (maxMessageBlockBytes < 1 || maxMessageBlockBytes > MESSAGE_BLOCK_BYTES_LIMIT) {
                throw new IllegalArgumentException(
                        "max-message-block-bytes must be between 1 and " + MESSAGE_BLOCK_BYTES_LIMIT);
            }
            users = Map.copyOf(users);
        }

        public static StompSettings defaults() {
            return new StompSettings(1024 * 1024, 1000, 1000, 10_000, 1000, 1, 16 * 1024, Map.of());
        }
    }

    /**
     * Server TLS settings.
     *
     * <p>TLS is modeled separately from socket options because its certificate
     * material and authentication policy need explicit validation.</p>
     */
    public record TlsSettings(
            boolean enabled,
            String path,
            String type,
            String storePassword,
            String keyPassword,
            String clientAuth
    ) {

        public static TlsSettings disabled() {
            return new TlsSettings(false, "", "PKCS12", "", "", "none");
        }

        public static TlsSettings enabled(
                @Nullable String path,
                @Nullable String type,
                @Nullable String storePassword,
                @Nullable String keyPassword,
                @Nullable String clientAuth
        ) {
            if (path == null || path.isBlank()) {
                throw new IllegalArgumentException("tls.path is required");
            }
            return new TlsSettings(
                    true,
                    path,
                    type == null || type.isBlank() ? "PKCS12" : type,
                    storePassword == null ? "" : storePassword,
                    keyPassword == null ? "" : keyPassword,
                    clientAuth == null || clientAuth.isBlank() ? "none" : clientAuth
            );
        }

        public TlsOptions options() {
            return TlsOptions.builder()
                    .side(TlsSide.SERVER)
                    .versions(TlsVersion.values())
                    .clientAuth(TlsClientAuth.valueOf(clientAuth.toUpperCase(Locale.ROOT)))
                    .keyStore(Path.of(path), type, storePassword, keyPassword)
                    .build();
        }
    }
}
