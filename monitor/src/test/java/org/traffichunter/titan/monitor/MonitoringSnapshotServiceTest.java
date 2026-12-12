package org.traffichunter.titan.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;
import javax.management.StandardMBean;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetrics;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetricsMbean;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetricsMbeans;
import org.traffichunter.titan.core.codec.json.Json;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.core.message.DispatchResult;
import org.traffichunter.titan.core.util.management.ChannelWriteBufferResource;
import org.traffichunter.titan.core.util.management.ConnectionMetricsMbean;
import org.traffichunter.titan.core.util.management.ConnectionMetricsMbeans;
import org.traffichunter.titan.core.util.meter.Meters;
import org.traffichunter.titan.dispatch.DispatchMetrics;
import org.traffichunter.titan.dispatch.DispatchMetricsMbean;
import org.traffichunter.titan.dispatch.DispatchMetricsMbeans;
import org.traffichunter.titan.monitor.jmx.JmxChannelWriteBufferCollector;
import org.traffichunter.titan.monitor.jmx.JmxConnectionCollector;
import org.traffichunter.titan.monitor.jmx.JmxDispatchCollector;
import org.traffichunter.titan.monitor.jmx.JmxStompCollector;
import org.traffichunter.titan.monitor.jmx.JmxCpuMbeanCollector;
import org.traffichunter.titan.monitor.jmx.JmxHeapMbeanCollector;
import org.traffichunter.titan.monitor.jmx.JmxDispatcherQueueCollector;
import org.traffichunter.titan.monitor.jmx.JmxThreadMbeanCollector;
import org.traffichunter.titan.monitor.model.ConnectionMetricModel;
import org.traffichunter.titan.monitor.model.DispatchMetricModel;
import org.traffichunter.titan.monitor.model.StompMetricModel;
import org.traffichunter.titan.monitor.model.MonitoringSnapshot;

class MonitoringSnapshotServiceTest {

    @Test
    void snapshot_contains_server_jvm_and_queue_sections() {
        Instant startedAt = Instant.parse("2026-06-06T00:00:00Z");
        MonitoringSnapshotService service = new MonitoringSnapshotService(
                Clock.fixed(startedAt.plusSeconds(5), ZoneOffset.UTC),
                startedAt,
                "0.6.1",
                List.of(
                        new JmxCpuMbeanCollector(),
                        new JmxHeapMbeanCollector(),
                        new JmxThreadMbeanCollector(),
                        new JmxChannelWriteBufferCollector(() -> new ChannelWriteBufferResource(2, 128, 1)),
                        skipped(3),
                        new JmxDispatcherQueueCollector(),
                        new JmxConnectionCollector(() -> new ConnectionMetricModel(4, 10, 6, 3, 8)),
                        new JmxDispatchCollector(() -> new DispatchMetricModel(20, 1, 0, 0, 0, 2, 19, 0, 38, 0, 0)),
                        new JmxStompCollector(() -> new StompMetricModel(Map.of("too_many_subscriptions", 4L)))
                )
        );

        MonitoringSnapshot snapshot = service.snapshot();
        String json = Json.serialize(snapshot);

        assertThat(snapshot.server().version()).isEqualTo("0.6.1");
        assertThat(snapshot.server().uptimeMillis()).isEqualTo(5000);
        assertThat(snapshot.jvm()).isNotNull();
        assertThat(snapshot.channelWrites().pendingBytes()).isEqualTo(128);
        assertThat(snapshot.channelWrites().skippedMessages()).isEqualTo(3);
        assertThat(snapshot.queues()).isNotNull();
        assertThat(snapshot.connections()).isEqualTo(new ConnectionMetricModel(4, 10, 6, 3, 8));
        assertThat(json).contains("\"server\"", "\"jvm\"", "\"channelWrites\"", "\"skippedMessages\":3", "\"queues\"",
                "\"connections\":{\"connections\":4", "\"sessions\":3", "\"subscriptions\":8",
                "\"dispatch\":{\"received\":20", "\"refusedFlowControl\":2", "\"deliveryAttempts\":38",
                "\"stomp\":{\"errorsSent\":{\"too_many_subscriptions\":4}}");
    }

    @Test
    void sections_without_a_collector_stay_empty() {
        Instant startedAt = Instant.parse("2026-06-06T00:00:00Z");
        MonitoringSnapshotService service = new MonitoringSnapshotService(
                Clock.fixed(startedAt, ZoneOffset.UTC),
                startedAt,
                "0.9.3",
                List.of(skipped(3))
        );

        MonitoringSnapshot snapshot = service.snapshot();

        assertThat(snapshot.channelWrites().activeBuffers()).isZero();
        assertThat(snapshot.channelWrites().skippedMessages()).isEqualTo(3);
        assertThat(snapshot.jvm().cpu()).isNull();
        assertThat(snapshot.queues()).isEmpty();
        assertThat(snapshot.connections()).isEqualTo(ConnectionMetricModel.EMPTY);
        assertThat(snapshot.dispatch()).isEqualTo(DispatchMetricModel.EMPTY);
        assertThat(snapshot.stomp()).isEqualTo(StompMetricModel.EMPTY);
    }

    @Test
    void stomp_collector_reads_the_stomp_mbean() throws Exception {
        MBeanServer server = MBeanServerFactory.newMBeanServer();
        JmxStompCollector collector = new JmxStompCollector(server);
        assertThat(collector.collect()).isEqualTo(StompMetricModel.EMPTY);

        StompProtocolMetrics metrics = new StompProtocolMetrics();
        metrics.errorSent(StompErrorCode.TOO_MANY_SUBSCRIPTIONS);
        metrics.errorSent(null);
        server.registerMBean(new StandardMBean(metrics, StompProtocolMetricsMbean.class),
                StompProtocolMetricsMbeans.objectName());

        StompMetricModel model = collector.collect();
        assertThat(model.errorsSent("too_many_subscriptions")).isOne();
        assertThat(model.errorsSent("other")).isOne();
        assertThat(model.errorsSent("invalid_frame")).isZero();
    }

    @Test
    void connection_collector_reads_the_connection_mbean() throws Exception {
        MBeanServer server = MBeanServerFactory.newMBeanServer();
        JmxConnectionCollector collector = new JmxConnectionCollector(server);
        assertThat(collector.collect()).isEqualTo(ConnectionMetricModel.EMPTY);

        ConnectionMetricsMbean metrics = new ConnectionMetricsMbean() {
            @Override public long getConnections() { return 2; }
            @Override public long getAcceptedConnections() { return 5; }
            @Override public long getClosedConnections() { return 3; }
            @Override public long getSessions() { return 1; }
            @Override public long getSubscriptions() { return 7; }
        };
        server.registerMBean(new StandardMBean(metrics, ConnectionMetricsMbean.class), ConnectionMetricsMbeans.objectName());

        assertThat(collector.collect()).isEqualTo(new ConnectionMetricModel(2, 5, 3, 1, 7));
    }

    @Test
    void dispatch_collector_reads_the_dispatch_mbean() throws Exception {
        MBeanServer server = MBeanServerFactory.newMBeanServer();
        JmxDispatchCollector collector = new JmxDispatchCollector(server);
        assertThat(collector.collect()).isEqualTo(DispatchMetricModel.EMPTY);

        DispatchMetrics metrics = new DispatchMetrics();
        metrics.recordReceived();
        metrics.recordRefused(DispatchResult.FULL);
        metrics.recordRefused(DispatchResult.PAUSED);
        metrics.recordRefused(DispatchResult.TOO_LARGE);
        metrics.recordRefused(DispatchResult.CLOSED);
        metrics.recordFlowControlRefused();
        metrics.recordDispatched(3);
        metrics.recordDropped(2);
        metrics.recordDeliveryAttempts(30);
        metrics.recordExportTimeout();
        metrics.recordExportError();
        server.registerMBean(new StandardMBean(metrics, DispatchMetricsMbean.class), DispatchMetricsMbeans.objectName());

        assertThat(collector.collect()).isEqualTo(new DispatchMetricModel(1, 1, 1, 1, 1, 1, 3, 2, 30, 1, 1));
    }

    private static MeterCollector skipped(long count) {
        Meters meters = new Meters();
        meters.counter("titan.delivery.skipped", "{message}", "Skipped", Map.of()).add(count);
        return new MeterCollector(meters);
    }
}
