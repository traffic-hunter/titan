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
package org.traffichunter.titan.dispatch.exporter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Timeout;
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.channel.NetChannel;
import org.traffichunter.titan.core.channel.stomp.StompClientChannel;
import org.traffichunter.titan.core.channel.stomp.StompServerChannel;
import org.traffichunter.titan.core.codec.stomp.StompFrame;
import org.traffichunter.titan.core.codec.stomp.StompServerSubscription;
import org.traffichunter.titan.core.codec.stomp.StompServerSubscriptions;
import org.traffichunter.titan.core.transport.InetServer;
import org.traffichunter.titan.core.transport.option.InetClientOption;
import org.traffichunter.titan.core.transport.stomp.option.StompSessionOption;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.DestinationGroups;
import org.traffichunter.titan.core.util.buffer.Buffer;
import org.traffichunter.titan.core.util.meter.Meters;
import org.traffichunter.titan.core.util.management.ChannelWriteBufferResource;
import org.traffichunter.titan.core.util.management.ChannelWriteBufferResourceDetector;
import org.traffichunter.titan.dispatch.SlowConsumerMetrics;

/**
 * Verifies slow-consumer isolation against a real non-blocking socket.
 *
 * @author yun
 */
class StompSlowConsumerIntegrationTest {

    private InetServer server;
    private Socket slowConsumer;
    private Socket healthyConsumer;

    @AfterEach
    void tearDown() throws Exception {
        if (slowConsumer != null) {
            slowConsumer.close();
        }
        if (healthyConsumer != null) {
            healthyConsumer.close();
        }
        if (server != null && !server.isShutdown()) {
            server.shutdown();
        }
    }

    @RepeatedTest(3)
    @Timeout(20)
    void skip_dispatch_when_real_socket_write_buffer_is_under_pressure() throws Exception {
        LinkedBlockingQueue<NetChannel> acceptedChannels = new LinkedBlockingQueue<>();
        server = InetServer.open(EventLoopGroups.singleGroup())
                .childOption(InetClientOption.builder().sendBufferSize(1024).build())
                .onChannel(channel -> acceptedChannels.add((NetChannel) channel));
        server.start();
        server.listen("localhost", 0).get(5, TimeUnit.SECONDS);

        int port = ((InetSocketAddress) server.localAddress()).getPort();
        slowConsumer = new Socket();
        slowConsumer.setReceiveBufferSize(1024);
        slowConsumer.connect(new InetSocketAddress("localhost", port));

        NetChannel slowChannel = acceptedChannels.poll(5, TimeUnit.SECONDS);
        assertThat(slowChannel).isNotNull();

        healthyConsumer = new Socket();
        healthyConsumer.setSoTimeout(5000);
        healthyConsumer.connect(new InetSocketAddress("localhost", port));
        NetChannel healthyChannel = acceptedChannels.poll(5, TimeUnit.SECONDS);
        assertThat(healthyChannel).isNotNull();

        Destination destination = Destination.create("/topic/slow-consumer");
        StompClientChannel slowStompChannel = StompClientChannel.wrap(slowChannel, StompSessionOption.DEFAULT);
        StompClientChannel healthyStompChannel = StompClientChannel.wrap(healthyChannel, StompSessionOption.DEFAULT);
        StompServerSubscriptions subscriptions = new StompServerSubscriptions();
        subscriptions.register(StompServerSubscription.builder()
                .destination(destination)
                .id("slow-subscription")
                .ackMode(StompFrame.AckMode.AUTO)
                .connection(slowStompChannel)
                .build());
        subscriptions.register(StompServerSubscription.builder()
                .destination(destination)
                .id("healthy-subscription")
                .ackMode(StompFrame.AckMode.AUTO)
                .connection(healthyStompChannel)
                .build());

        StompServerChannel serverChannel = mock(StompServerChannel.class);
        when(serverChannel.subscriptions()).thenReturn(subscriptions);
        Meters meters = new Meters();
        SlowConsumerMetrics metrics = new SlowConsumerMetrics(meters);
        StompDispatchExporter exporter = new StompDispatchExporter(serverChannel, metrics);

        byte[] payload = new byte[8 * 1024];
        for (int pressureCycle = 0; pressureCycle < 20 && skippedMessages(meters) == 0; pressureCycle++) {
            for (int attempt = 0; attempt < 4096 && slowChannel.isWritable(); attempt++) {
                // Wait for the write to be queued, not written: the slow consumer never drains its socket.
                slowChannel.eventLoop()
                        .submit(() -> slowChannel.writeAndFlush(Buffer.direct().alloc(payload)))
                        .get(5, TimeUnit.SECONDS);
            }
            Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> !slowChannel.isWritable());
            Buffer message = Buffer.heap().alloc("message");
            try {
                // The skip is decided on the channel's loop, so wait for the export to settle.
                exporter.export(DestinationGroups.DEFAULT, destination, message)
                        .toCompletableFuture().get(5, TimeUnit.SECONDS);
            } finally {
                message.release();
            }
        }

        assertThat(slowChannel.isClosed()).isFalse();
        assertThat(healthyChannel.isWritable()).isTrue();
        ChannelWriteBufferResource writeBuffers = new ChannelWriteBufferResourceDetector().detect();
        assertThat(writeBuffers.pendingBytes()).isPositive();
        assertThat(writeBuffers.nonWritableBuffers()).isPositive();

        assertThat(skippedMessages(meters)).isOne();

        byte[] received = new byte[1024];
        int read = healthyConsumer.getInputStream().read(received);
        assertThat(read).isPositive();
        assertThat(new String(received, 0, read, StandardCharsets.UTF_8))
                .contains("MESSAGE", "destination:/topic/slow-consumer", "message");
    }

    private static long skippedMessages(Meters meters) {
        return meters.meters().stream()
                .filter(meter -> meter.name().equals("titan.delivery.skipped"))
                .findFirst()
                .orElseThrow()
                .value();
    }
}
