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
import org.traffichunter.titan.core.transport.option.InetServerOption;
import org.traffichunter.titan.core.util.secure.auth.authentication.Authentication;

public record StompServerOption(
        int maxFrameLength,
        String supportedVersions,
        boolean sendErrorOnNoSubscriptions,
        long heartbeatX,
        long heartbeatY,
        long connectTimeoutMillis,
        int maxSubscriptionsByClient,
        StompVersion stompVersion,
        InetServerOption inetServerOption,
        Authentication authentication,
        String serverName
) {

    public static final int DEFAULT_MAX_FRAME_LENGTH = 1024 * 1024;
    public static final int DEFAULT_MAX_SUBSCRIPTIONS_BY_CLIENT = 1000;
    public static final long DEFAULT_CONNECT_TIMEOUT_MILLIS = 10_000L;

    public static final String SUPPORTED_VERSION = "1.2";
    public static final String DEFAULT_SERVER_NAME = "titan";

    /** Accepts every CONNECT. Used when no authentication is configured. */
    public static final Authentication NO_AUTHENTICATION = credentials -> true;

    public StompServerOption {
        if (maxFrameLength <= 0) {
            throw new IllegalArgumentException("maxFrameLength must be greater than zero");
        }
        if (maxSubscriptionsByClient <= 0) {
            throw new IllegalArgumentException("maxSubscriptionsByClient must be greater than zero");
        }
        if (heartbeatX < 0 || heartbeatY < 0) {
            throw new IllegalArgumentException("Heartbeat values must be zero or greater");
        }
        if (connectTimeoutMillis < 0) {
            throw new IllegalArgumentException("connectTimeoutMillis must be zero or greater");
        }
        if (supportedVersions.isBlank()) {
            throw new IllegalArgumentException("supportedVersions cannot be blank");
        }
        if (!SUPPORTED_VERSION.equals(supportedVersions)) {
            throw new IllegalArgumentException("Only STOMP 1.2 is supported");
        }
    }

    public static StompServerOption of(
            @Nullable Integer maxFrameLength,
            @Nullable String supportedVersions,
            @Nullable Boolean sendErrorOnNoSubscriptions,
            @Nullable Long heartbeatX,
            @Nullable Long heartbeatY,
            @Nullable Long connectTimeoutMillis,
            @Nullable Integer maxSubscriptionsByClient,
            @Nullable InetServerOption inetServerOption,
            @Nullable Authentication authentication,
            @Nullable String serverName
    ) {
        return new StompServerOption(
                maxFrameLength == null ? DEFAULT_MAX_FRAME_LENGTH : maxFrameLength,
                supportedVersions == null ? SUPPORTED_VERSION : supportedVersions,
                sendErrorOnNoSubscriptions != null && sendErrorOnNoSubscriptions,
                heartbeatX == null ? 1000L : heartbeatX,
                heartbeatY == null ? 1000L : heartbeatY,
                connectTimeoutMillis == null ? DEFAULT_CONNECT_TIMEOUT_MILLIS : connectTimeoutMillis,
                maxSubscriptionsByClient == null ? DEFAULT_MAX_SUBSCRIPTIONS_BY_CLIENT : maxSubscriptionsByClient,
                StompVersion.STOMP_1_2,
                inetServerOption == null ? InetServerOption.DEFAULT_INET_SERVER_OPTION : inetServerOption,
                authentication == null ? NO_AUTHENTICATION : authentication,
                serverName == null || serverName.isBlank() ? DEFAULT_SERVER_NAME : serverName
        );
    }

    public static StompServerOptionBuilder builder() {
        return new StompServerOptionBuilder();
    }

    public static final class StompServerOptionBuilder {

        private @Nullable Integer maxFrameLength;
        private @Nullable String supportedVersions;
        private @Nullable Boolean sendErrorOnNoSubscriptions;
        private @Nullable Long heartbeatX;
        private @Nullable Long heartbeatY;
        private @Nullable Long connectTimeoutMillis;
        private @Nullable Integer maxSubscriptionsByClient;
        private @Nullable InetServerOption inetServerOption;
        private @Nullable Authentication authentication;
        private @Nullable String serverName;

        private StompServerOptionBuilder() {
        }

        public StompServerOptionBuilder maxFrameLength(Integer value) {
            this.maxFrameLength = value;
            return this;
        }

        public StompServerOptionBuilder supportedVersions(String value) {
            this.supportedVersions = value;
            return this;
        }

        public StompServerOptionBuilder sendErrorOnNoSubscriptions(Boolean value) {
            this.sendErrorOnNoSubscriptions = value;
            return this;
        }

        public StompServerOptionBuilder heartbeatX(Long value) {
            this.heartbeatX = value;
            return this;
        }

        public StompServerOptionBuilder heartbeatY(Long value) {
            this.heartbeatY = value;
            return this;
        }

        public StompServerOptionBuilder connectTimeoutMillis(Long value) {
            this.connectTimeoutMillis = value;
            return this;
        }

        public StompServerOptionBuilder maxSubscriptionsByClient(Integer value) {
            this.maxSubscriptionsByClient = value;
            return this;
        }

        public StompServerOptionBuilder inetServerOption(InetServerOption value) {
            this.inetServerOption = value;
            return this;
        }

        public StompServerOptionBuilder authentication(Authentication value) {
            this.authentication = value;
            return this;
        }

        /** Sets the value of the {@code server} header in CONNECTED frames. */
        public StompServerOptionBuilder serverName(String value) {
            this.serverName = value;
            return this;
        }

        public StompServerOption build() {
            return StompServerOption.of(
                    maxFrameLength,
                    supportedVersions,
                    sendErrorOnNoSubscriptions,
                    heartbeatX,
                    heartbeatY,
                    connectTimeoutMillis,
                    maxSubscriptionsByClient,
                    inetServerOption,
                    authentication,
                    serverName
            );
        }
    }
}
