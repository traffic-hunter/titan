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

import org.junit.jupiter.api.Test;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.ServerSettings.Transport;
import org.traffichunter.titan.bootstrap.spi.NetworkServerEngineProvider;

import java.util.ServiceLoader;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author yun
 */
class StompWebSocketServerEngineProviderTest {

    @Test
    void expose_websocket_transport() {
        assertThat(new StompWebSocketServerEngineProvider().transport()).isEqualTo(Transport.WEBSOCKET);
        assertThat(new StompServerEngineProvider().transport()).isEqualTo(Transport.TCP);
    }

    @Test
    void discover_websocket_provider_with_service_loader() {
        assertThat(ServiceLoader.load(NetworkServerEngineProvider.class))
                .anyMatch(provider -> provider instanceof StompWebSocketServerEngineProvider);
    }

    @Test
    void find_the_provider_for_each_transport() {
        assertThat(NetworkServerEngineProvider.find(settings(Transport.WEBSOCKET)))
                .isInstanceOf(StompWebSocketServerEngineProvider.class);
        assertThat(NetworkServerEngineProvider.find(settings(Transport.TCP)))
                .isExactlyInstanceOf(StompServerEngineProvider.class);
    }

    private static ServerSettings settings(Transport transport) {
        return new ServerSettings(transport, "localhost", 61613, 1, null, null, null, null);
    }
}
