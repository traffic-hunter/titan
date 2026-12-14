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
package org.traffichunter.titan.bootstrap.environment;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.bootstrap.environment.property.RootYamlProperty;
import org.traffichunter.titan.bootstrap.environment.property.TitanSubProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.AuthProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.FlowControlProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.HeapFlowControlProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.MonitorOtelProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.MonitorProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.QueueFlowControlProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.SocketOptionsProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.StompProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.TlsProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.TransportProperty;
import org.traffichunter.titan.bootstrap.environment.property.sub.WebSocketProperty;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.Constructor;

/**
 * SnakeYAML-backed environment loader.
 *
 * <p>The loader binds YAML into {@link RootYamlProperty} using
 * {@link RelaxedBindingUtils}, then maps server and process-wide configuration
 * into {@link Settings}. Runtime records apply defaults and validation during
 * this mapping step. Unknown keys fail while binding.</p>
 *
 * <pre>{@code
 * titan-env.yml
 *      |
 *      v
 * RootYamlProperty / TitanSubProperty / TransportProperty
 *      |
 *      v
 * ServerSettings
 *      |
 *      v
 * Settings
 * }</pre>
 */
final class YamlConfigurationInitializer implements ConfigurationInitializer {

    private static final Logger log = LoggerFactory.getLogger(YamlConfigurationInitializer.class);

    private static final String DEFAULT_ENV_FILE = "titan-env.yml";

    private final Yaml yaml;

    private final String path;

    public YamlConfigurationInitializer(final String path) {
        final Constructor constructor = new Constructor(RootYamlProperty.class, new LoaderOptions());

        constructor.setPropertyUtils(new RelaxedBindingUtils());

        this.yaml = new Yaml(constructor);
        this.path = path;
    }

    @Override
    public Settings load() {
        try (InputStream is = getFile(path)) {
            return load(is);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to close " + path, e);
        }
    }

    @Override
    public Settings load(final InputStream is) {
        RootYamlProperty root = yaml.load(is);

        return map(root);
    }

    private static InputStream getFile(final String path) {
        try {
            return new FileInputStream(path);
        } catch (FileNotFoundException e) {
            log.error("Could not open file {} {}", path, e.getMessage());
            throw new RuntimeException(e);
        }
    }

    private static Settings map(final @Nullable RootYamlProperty root) {
        TitanSubProperty titan = root == null || root.getTitan() == null ? new TitanSubProperty() : root.getTitan();
        return new Settings(
                mapServer(titan),
                mapMonitor(titan.getMonitor()),
                mapFlowControl(titan.getFlowControl())
        );
    }

    private static ServerSettings mapServer(final TitanSubProperty titan) {
        TransportProperty tcp = titan.getTcp();
        WebSocketProperty websocket = titan.getWebsocket();
        if (tcp != null && websocket != null) {
            throw new IllegalArgumentException("Set either titan.tcp or titan.websocket, not both");
        }
        TransportProperty transport = websocket != null ? websocket : tcp;
        if (transport == null) {
            throw new IllegalArgumentException("Set titan.tcp or titan.websocket");
        }

        return new ServerSettings(
                websocket != null ? ServerSettings.Transport.WEBSOCKET : ServerSettings.Transport.TCP,
                titan.getHost(),
                titan.getPort(),
                titan.getWorker() == null ? 0 : titan.getWorker(),
                websocket != null ? websocket.getPath() : null,
                mapOptions(transport.getOptions()),
                mapTls(transport.getTls()),
                mapStomp(transport.getStomp())
        );
    }

    private static ServerSettings.SocketSettings mapOptions(final SocketOptionsProperty property) {
        return new ServerSettings.SocketSettings(
                property.isReuseAddress(),
                property.isTcpNoDelay(),
                property.isKeepAlive(),
                property.getSendBufferSize(),
                property.getReceiveBufferSize()
        );
    }

    private static ServerSettings.TlsSettings mapTls(final @Nullable TlsProperty property) {
        if (property == null) {
            return ServerSettings.TlsSettings.disabled();
        }
        return ServerSettings.TlsSettings.enabled(
                property.getPath(),
                property.getType(),
                property.getStorePassword(),
                property.getKeyPassword(),
                property.getClientAuth()
        );
    }

    private static ServerSettings.StompSettings mapStomp(final StompProperty property) {
        return new ServerSettings.StompSettings(
                property.getMaxFrameLength(),
                property.getHeartbeatSendMillis(),
                property.getHeartbeatReceiveMillis(),
                property.getConnectTimeoutMillis(),
                property.getMaxSubscriptionsByClient(),
                property.getMaxMessageBlockSize(),
                property.getMaxMessageBlockBytes(),
                mapUsers(property.getAuth())
        );
    }

    private static Map<String, String> mapUsers(final @Nullable AuthProperty property) {
        if (property == null) {
            return Map.of();
        }
        if (property.getUsers().isEmpty()) {
            throw new IllegalArgumentException("stomp.auth.users must list at least one user");
        }
        Map<String, String> users = new LinkedHashMap<>();
        for (AuthProperty.User user : property.getUsers()) {
            if (user.getLogin() == null || user.getLogin().isBlank()
                    || user.getPasscode() == null || user.getPasscode().isBlank()) {
                throw new IllegalArgumentException("stomp.auth.users needs a login and a passcode for every user");
            }
            if (users.put(user.getLogin(), user.getPasscode()) != null) {
                throw new IllegalArgumentException("stomp.auth.users lists login " + user.getLogin() + " twice");
            }
        }
        return users;
    }

    private static Settings.MonitorSettings mapMonitor(final MonitorProperty property) {
        return new Settings.MonitorSettings(
                property.isEnabled(),
                property.getHost(),
                property.getPort(),
                property.getToken(),
                property.getThreadPoolSize(),
                mapMonitorOtel(property.getOtel()),
                mapTls(property.getTls())
        );
    }

    private static Settings.OtelSettings mapMonitorOtel(final @Nullable MonitorOtelProperty property) {
        if (property == null) {
            return Settings.OtelSettings.disabled();
        }
        return new Settings.OtelSettings(property.isEnabled());
    }

    private static Settings.FlowControlSettings mapFlowControl(final FlowControlProperty property) {
        HeapFlowControlProperty heap = property.getHeap();
        QueueFlowControlProperty queue = property.getQueue();
        return new Settings.FlowControlSettings(
                new Settings.HeapFlowControlSettings(
                        heap.isEnabled(),
                        heap.getHighWatermark(),
                        heap.getLowWatermark()
                ),
                new Settings.QueueFlowControlSettings(
                        queue.isEnabled(),
                        queue.getMaxPendingBytes(),
                        queue.getResumePendingBytes()
                )
        );
    }
}
