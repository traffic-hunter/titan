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
package org.traffichunter.titan.core.channel.stomp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.channel.NetServerChannel;
import org.traffichunter.titan.core.util.concurrent.Promise;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;

/**
 * @author yun
 */
class StompServerTcpChannelTest {

    @Test
    void close_closes_every_registered_client_connection() {
        NetServerChannel serverChannel = mock(NetServerChannel.class);
        StompClientChannel first = connection("first");
        StompClientChannel second = connection("second");

        StompServerTcpChannel channel = new StompServerTcpChannel(
                serverChannel,
                StompServerOption.builder().build()
        );
        channel.register(first);
        channel.register(second);

        channel.close();

        verify(first).close();
        verify(second).close();
        verify(serverChannel).close();
        assertThat(channel.connections()).isEmpty();
    }

    @Test
    void metrics_count_each_connection_and_session_once() {
        StompConnectionMetrics metrics = new StompConnectionMetrics();
        StompServerTcpChannel channel = new StompServerTcpChannel(
                mock(NetServerChannel.class),
                StompServerOption.builder().build(),
                metrics
        );
        StompClientChannel first = connection("first");
        StompClientChannel second = connection("second");
        channel.register(first);
        channel.register(second);
        connected("first");
        assertThat(metrics.getConnections()).isEqualTo(2);
        assertThat(metrics.getSessions()).isEqualTo(1);

        channel.cleanUp(first);
        channel.cleanUp(first);
        assertThat(metrics.getClosedConnections()).isEqualTo(1);
        assertThat(metrics.getSessions()).isZero();

        channel.close();
        assertThat(metrics.getAcceptedConnections()).isEqualTo(2);
        assertThat(metrics.getConnections()).isZero();
    }

    @Test
    void session_is_not_counted_when_connected_arrives_after_cleanup() {
        StompConnectionMetrics metrics = new StompConnectionMetrics();
        StompServerTcpChannel channel = new StompServerTcpChannel(
                mock(NetServerChannel.class),
                StompServerOption.builder().build(),
                metrics
        );
        StompClientChannel connection = connection("late");
        channel.register(connection);

        channel.cleanUp(connection);
        connected("late");

        assertThat(metrics.getSessions()).isZero();
        assertThat(metrics.getConnections()).isZero();
    }

    private final Map<String, Consumer<Object>> connectListeners = new HashMap<>();

    @SuppressWarnings("unchecked")
    private StompClientChannel connection(String session) {
        StompClientChannel connection = mock(StompClientChannel.class);
        Promise<Void> connected = mock(Promise.class);
        when(connection.session()).thenReturn(session);
        when(connection.connectedPromise()).thenReturn(connected);
        when(connected.onSuccess(any())).thenAnswer(invocation -> {
            connectListeners.put(session, invocation.getArgument(0));
            return connected;
        });
        return connection;
    }

    private void connected(String session) {
        connectListeners.get(session).accept(null);
    }
}
