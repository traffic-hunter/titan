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
package org.traffichunter.titan.core.transport.stomp.option;

import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.codec.stomp.StompVersion;

/**
 * Configures STOMP framing and session negotiation independently of a client runtime.
 *
 * <p>Outbound client channels and accepted server child channels can use the same settings.
 * The transport runtime configures remote ports, socket options, connection timeouts, and
 * reconnect policies separately.</p>
 *
 * @param login optional CONNECT login header
 * @param passcode optional CONNECT passcode header
 * @param autoComputeContentLength whether outbound frames calculate {@code content-length}
 * @param useStompFrame whether the client opens a session with {@code STOMP} instead of {@code CONNECT}
 * @param bypassHostHeader whether the CONNECT host header is omitted
 * @param heartbeatX outgoing heartbeat capability in milliseconds
 * @param heartbeatY requested incoming heartbeat interval in milliseconds
 * @param virtualHost optional virtual host used during STOMP negotiation
 * @param maxFrameLength maximum decoded frame size in bytes
 * @param version STOMP protocol version used by the channel
 *
 * @author yun
 */
public record StompSessionOption(
        @Nullable String login,
        @Nullable String passcode,
        boolean autoComputeContentLength,
        boolean useStompFrame,
        boolean bypassHostHeader,
        long heartbeatX,
        long heartbeatY,
        @Nullable String virtualHost,
        int maxFrameLength,
        StompVersion version
) {
    public static final int DEFAULT_MAX_FRAME_LENGTH = 65536;
    public static final long DEFAULT_HEARTBEAT_X = 1000L;
    public static final long DEFAULT_HEARTBEAT_Y = 1000L;
    public static final StompSessionOption DEFAULT = builder().build();

    public StompSessionOption {
        if (heartbeatX < 0 || heartbeatY < 0) {
            throw new IllegalArgumentException("heartbeat values must be >= 0");
        }
        if (maxFrameLength <= 0) {
            throw new IllegalArgumentException("maxFrameLength must be greater than zero");
        }
    }

    /**
     * Resolves nullable builder inputs to stable protocol defaults.
     *
     * <p>STOMP 1.2 is currently the only accepted version. Numeric validation is completed by
     * the record's canonical constructor after defaults have been applied.</p>
     */
    public static StompSessionOption of(
            @Nullable StompVersion version,
            @Nullable String login,
            @Nullable String passcode,
            @Nullable Boolean autoComputeContentLength,
            @Nullable Boolean useStompFrame,
            @Nullable Boolean bypassHostHeader,
            @Nullable Long heartbeatX,
            @Nullable Long heartbeatY,
            @Nullable String virtualHost,
            @Nullable Integer maxFrameLength
    ) {
        StompVersion resolvedVersion = version == null ? StompVersion.STOMP_1_2 : version;
        if (resolvedVersion != StompVersion.STOMP_1_2) {
            throw new IllegalArgumentException("Only STOMP 1.2 is supported");
        }

        return new StompSessionOption(
                login,
                passcode,
                autoComputeContentLength == null || autoComputeContentLength,
                useStompFrame != null && useStompFrame,
                bypassHostHeader != null && bypassHostHeader,
                heartbeatX == null ? DEFAULT_HEARTBEAT_X : heartbeatX,
                heartbeatY == null ? DEFAULT_HEARTBEAT_Y : heartbeatY,
                virtualHost,
                maxFrameLength == null ? DEFAULT_MAX_FRAME_LENGTH : maxFrameLength,
                resolvedVersion
        );
    }

    public static StompSessionOptionBuilder builder() {
        return new StompSessionOptionBuilder();
    }

    public static final class StompSessionOptionBuilder {

        private @Nullable StompVersion version;
        private @Nullable String login;
        private @Nullable String passcode;
        private @Nullable Boolean autoComputeContentLength;
        private @Nullable Boolean useStompFrame;
        private @Nullable Boolean bypassHostHeader;
        private @Nullable Long heartbeatX;
        private @Nullable Long heartbeatY;
        private @Nullable String virtualHost;
        private @Nullable Integer maxFrameLength;

        private StompSessionOptionBuilder() {
        }

        public StompSessionOptionBuilder version(StompVersion value) {
            this.version = value;
            return this;
        }

        public StompSessionOptionBuilder login(String value) {
            this.login = value;
            return this;
        }

        public StompSessionOptionBuilder passcode(String value) {
            this.passcode = value;
            return this;
        }

        public StompSessionOptionBuilder autoComputeContentLength(Boolean value) {
            this.autoComputeContentLength = value;
            return this;
        }

        public StompSessionOptionBuilder useStompFrame(Boolean value) {
            this.useStompFrame = value;
            return this;
        }

        public StompSessionOptionBuilder bypassHostHeader(Boolean value) {
            this.bypassHostHeader = value;
            return this;
        }

        public StompSessionOptionBuilder heartbeatX(Long value) {
            this.heartbeatX = value;
            return this;
        }

        public StompSessionOptionBuilder heartbeatY(Long value) {
            this.heartbeatY = value;
            return this;
        }

        public StompSessionOptionBuilder virtualHost(String value) {
            this.virtualHost = value;
            return this;
        }

        public StompSessionOptionBuilder maxFrameLength(Integer value) {
            this.maxFrameLength = value;
            return this;
        }

        public StompSessionOption build() {
            return StompSessionOption.of(
                    version,
                    login,
                    passcode,
                    autoComputeContentLength,
                    useStompFrame,
                    bypassHostHeader,
                    heartbeatX,
                    heartbeatY,
                    virtualHost,
                    maxFrameLength
            );
        }
    }
}
