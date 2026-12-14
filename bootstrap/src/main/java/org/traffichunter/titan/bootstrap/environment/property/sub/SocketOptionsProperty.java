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
 * YAML binding for the TCP socket options of the server.
 */
public class SocketOptionsProperty {

    private boolean reuseAddress = true;
    private boolean tcpNoDelay = true;
    private boolean keepAlive = false;
    private @Nullable Integer sendBufferSize;
    private @Nullable Integer receiveBufferSize;

    public boolean isReuseAddress() {
        return reuseAddress;
    }

    public void setReuseAddress(boolean reuseAddress) {
        this.reuseAddress = reuseAddress;
    }

    public boolean isTcpNoDelay() {
        return tcpNoDelay;
    }

    public void setTcpNoDelay(boolean tcpNoDelay) {
        this.tcpNoDelay = tcpNoDelay;
    }

    public boolean isKeepAlive() {
        return keepAlive;
    }

    public void setKeepAlive(boolean keepAlive) {
        this.keepAlive = keepAlive;
    }

    public @Nullable Integer getSendBufferSize() {
        return sendBufferSize;
    }

    public void setSendBufferSize(@Nullable Integer sendBufferSize) {
        this.sendBufferSize = sendBufferSize;
    }

    public @Nullable Integer getReceiveBufferSize() {
        return receiveBufferSize;
    }

    public void setReceiveBufferSize(@Nullable Integer receiveBufferSize) {
        this.receiveBufferSize = receiveBufferSize;
    }
}
