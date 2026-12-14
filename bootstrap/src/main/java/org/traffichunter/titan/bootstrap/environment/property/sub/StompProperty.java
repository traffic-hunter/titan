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
package org.traffichunter.titan.bootstrap.environment.property.sub;

import org.jspecify.annotations.Nullable;

/**
 * YAML binding for the {@code stomp} block.
 */
public class StompProperty {

    private int maxFrameLength = 1024 * 1024;
    private long heartbeatSendMillis = 1000;
    private long heartbeatReceiveMillis = 1000;
    private long connectTimeoutMillis = 10_000;
    private int maxSubscriptionsByClient = 1000;
    private int maxMessageBlockSize = 1;
    private int maxMessageBlockBytes = 16 * 1024;
    private @Nullable AuthProperty auth;

    public int getMaxFrameLength() {
        return maxFrameLength;
    }

    public void setMaxFrameLength(int maxFrameLength) {
        this.maxFrameLength = maxFrameLength;
    }

    public long getHeartbeatSendMillis() {
        return heartbeatSendMillis;
    }

    public void setHeartbeatSendMillis(long heartbeatSendMillis) {
        this.heartbeatSendMillis = heartbeatSendMillis;
    }

    public long getHeartbeatReceiveMillis() {
        return heartbeatReceiveMillis;
    }

    public void setHeartbeatReceiveMillis(long heartbeatReceiveMillis) {
        this.heartbeatReceiveMillis = heartbeatReceiveMillis;
    }

    public long getConnectTimeoutMillis() {
        return connectTimeoutMillis;
    }

    public void setConnectTimeoutMillis(long connectTimeoutMillis) {
        this.connectTimeoutMillis = connectTimeoutMillis;
    }

    public int getMaxSubscriptionsByClient() {
        return maxSubscriptionsByClient;
    }

    public void setMaxSubscriptionsByClient(int maxSubscriptionsByClient) {
        this.maxSubscriptionsByClient = maxSubscriptionsByClient;
    }

    public int getMaxMessageBlockSize() {
        return maxMessageBlockSize;
    }

    public void setMaxMessageBlockSize(int maxMessageBlockSize) {
        this.maxMessageBlockSize = maxMessageBlockSize;
    }

    public int getMaxMessageBlockBytes() {
        return maxMessageBlockBytes;
    }

    public void setMaxMessageBlockBytes(int maxMessageBlockBytes) {
        this.maxMessageBlockBytes = maxMessageBlockBytes;
    }

    public @Nullable AuthProperty getAuth() {
        return auth;
    }

    public void setAuth(@Nullable AuthProperty auth) {
        this.auth = auth == null ? new AuthProperty() : auth;
    }
}
