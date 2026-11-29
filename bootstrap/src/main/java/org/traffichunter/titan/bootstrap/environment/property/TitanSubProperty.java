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
package org.traffichunter.titan.bootstrap.environment.property;

import org.traffichunter.titan.bootstrap.environment.property.sub.FlowControlProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.MonitorProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.TransportProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.WebSocketProperty;

/**
 * YAML binding for the properties under the {@code titan} key. Exactly one of {@code tcp} and
 * {@code websocket} must be set.
 */
public class TitanSubProperty {

    private String host = "0.0.0.0";
    private int port = 0;
    private Integer worker;
    private TransportProperty tcp;
    private WebSocketProperty websocket;
    private MonitorProperty monitor = new MonitorProperty();
    private FlowControlProperty flowControl = new FlowControlProperty();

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

    public Integer getWorker() {
        return worker;
    }

    public void setWorker(Integer worker) {
        this.worker = worker;
    }

    public TransportProperty getTcp() {
        return tcp;
    }

    public void setTcp(TransportProperty tcp) {
        this.tcp = tcp == null ? new TransportProperty() : tcp;
    }

    public WebSocketProperty getWebsocket() {
        return websocket;
    }

    public void setWebsocket(WebSocketProperty websocket) {
        this.websocket = websocket == null ? new WebSocketProperty() : websocket;
    }

    public MonitorProperty getMonitor() {
        return monitor;
    }

    public void setMonitor(MonitorProperty monitor) {
        this.monitor = monitor == null ? new MonitorProperty() : monitor;
    }

    public FlowControlProperty getFlowControl() {
        return flowControl;
    }

    public void setFlowControl(FlowControlProperty flowControl) {
        this.flowControl = flowControl == null ? new FlowControlProperty() : flowControl;
    }
}
