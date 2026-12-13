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
import org.traffichunter.titan.core.util.management.instrument.Meters;
import org.traffichunter.titan.core.transport.stomp.option.StompServerOption;

/**
 * @author yun
 */
class StompServerTcpChannelTest {

    private final Map<String, Consumer<Object>> connectListeners = new HashMap<>();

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
        Meters meters = new Meters();
        StompConnectionMetrics metrics = new StompConnectionMetrics(meters);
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
        assertThat(value(meters, "titan.connection.count")).isEqualTo(2);
        assertThat(value(meters, "titan.session.count")).isEqualTo(1);

        channel.cleanUp(first);
        channel.cleanUp(first);
        assertThat(value(meters, "titan.connection.closed")).isEqualTo(1);
        assertThat(value(meters, "titan.session.count")).isZero();

        channel.close();
        assertThat(value(meters, "titan.connection.accepted")).isEqualTo(2);
        assertThat(value(meters, "titan.connection.count")).isZero();
    }

    @Test
    void session_is_not_counted_when_connected_arrives_after_cleanup() {
        Meters meters = new Meters();
        StompConnectionMetrics metrics = new StompConnectionMetrics(meters);
        StompServerTcpChannel channel = new StompServerTcpChannel(
                mock(NetServerChannel.class),
                StompServerOption.builder().build(),
                metrics
        );
        StompClientChannel connection = connection("late");
        channel.register(connection);

        channel.cleanUp(connection);
        connected("late");

        assertThat(value(meters, "titan.session.count")).isZero();
        assertThat(value(meters, "titan.connection.count")).isZero();
    }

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

    private static long value(Meters meters, String id) {
        return meters.meters().stream()
                .filter(meter -> meter.id().equals(id))
                .findFirst()
                .orElseThrow()
                .value();
    }
}
