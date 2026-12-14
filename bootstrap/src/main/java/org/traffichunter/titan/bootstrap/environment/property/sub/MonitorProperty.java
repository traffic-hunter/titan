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

public class MonitorProperty {

    private boolean enabled = false;
    private String host = "127.0.0.1";
    private int port = 7777;
    private String token = "";
    private int threadPoolSize = 8;
    private @Nullable MonitorOtelProperty otel;
    private @Nullable TlsProperty tls;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public int getThreadPoolSize() {
        return threadPoolSize;
    }

    public void setThreadPoolSize(int threadPoolSize) {
        this.threadPoolSize = threadPoolSize;
    }

    public @Nullable MonitorOtelProperty getOtel() {
        return otel;
    }

    public void setOtel(@Nullable MonitorOtelProperty otel) {
        this.otel = otel;
    }

    public @Nullable TlsProperty getTls() {
        return tls;
    }

    public void setTls(@Nullable TlsProperty tls) {
        this.tls = tls;
    }
}
