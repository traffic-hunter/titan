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
 * YAML binding for the {@code tcp} block. The {@code websocket} block adds {@code path}.
 */
public class TransportProperty {

    private SocketOptionsProperty options = new SocketOptionsProperty();
    private @Nullable TlsProperty tls;
    private StompProperty stomp = new StompProperty();

    public SocketOptionsProperty getOptions() {
        return options;
    }

    public void setOptions(SocketOptionsProperty options) {
        this.options = options == null ? new SocketOptionsProperty() : options;
    }

    public @Nullable TlsProperty getTls() {
        return tls;
    }

    public void setTls(@Nullable TlsProperty tls) {
        this.tls = tls == null ? new TlsProperty() : tls;
    }

    public StompProperty getStomp() {
        return stomp;
    }

    public void setStomp(StompProperty stomp) {
        this.stomp = stomp == null ? new StompProperty() : stomp;
    }
}
