package org.traffichunter.titan.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.channel.stomp.StompConnectionMetrics;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetrics;
import org.traffichunter.titan.core.codec.json.Json;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.core.message.DispatchResult;
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Meters;
import org.traffichunter.titan.core.util.management.instrument.UpDownCounter;
import org.traffichunter.titan.dispatch.DispatchMetrics;
import org.traffichunter.titan.dispatch.SlowConsumerMetrics;
import org.traffichunter.titan.monitor.jmx.JmxCpuMbeanCollector;
import org.traffichunter.titan.monitor.jmx.JmxHeapMbeanCollector;
import org.traffichunter.titan.monitor.jmx.JmxDispatcherQueueCollector;
import org.traffichunter.titan.monitor.jmx.JmxThreadMbeanCollector;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.ConnectionSnapshot;
import org.traffichunter.titan.monitor.model.DispatchSnapshot;
import org.traffichunter.titan.monitor.model.EventLoopSnapshot;
import org.traffichunter.titan.monitor.model.StompSnapshot;
import org.traffichunter.titan.monitor.model.MonitoringSnapshot;

class MonitoringSnapshotServiceTest {

    private static final Instant STARTED_AT = Instant.parse("2026-06-06T00:00:00Z");

    private final Meters meters = new Meters();
    private final UpDownCounter writeBuffers =
            meters.upDownCounter("titan.channel.write.buffer.count", "{buffer}", "", Map.of());
    private final UpDownCounter pendingWriteBytes =
            meters.upDownCounter("titan.channel.write.pending.bytes", "By", "", Map.of());
    private final UpDownCounter nonWritableBuffers =
            meters.upDownCounter("titan.channel.write.non_writable.count", "{buffer}", "", Map.of());
    private final SlowConsumerMetrics slowConsumers = new SlowConsumerMetrics(meters);
    private final DispatchMetrics dispatch = new DispatchMetrics(meters);
    private final StompConnectionMetrics connections = new StompConnectionMetrics(meters);
    private final StompProtocolMetrics stomp = new StompProtocolMetrics(meters);
    private final AtomicLong secondaryMaxPendingTasks = new AtomicLong();
    private final Map<String, Counter> eventLoopBusyTime = new HashMap<>();
    private final UpDownCounter primaryEventLoops = eventLoopMeters("primary", () -> 0);
    private final UpDownCounter secondaryEventLoops = eventLoopMeters("secondary", secondaryMaxPendingTasks::get);
    private final UpDownCounter taskEventLoops = eventLoopMeters("task", () -> 0);

    @Test
    void snapshot_contains_server_jvm_and_queue_sections() {
        writeBuffers.add(2);
        pendingWriteBytes.add(128);
        nonWritableBuffers.increment();
        slowConsumers.recordSkippedMessages(3);
        dispatch.recordReceived();
        dispatch.recordFlowControlRefused();
        dispatch.recordFlowControlRefused();
        dispatch.recordDeliveryAttempts(38);
        connections.connectionAccepted();
        connections.sessionOpened();
        connections.subscriptionsAdded(8);
        stomp.errorSent(StompErrorCode.TOO_MANY_SUBSCRIPTIONS);
        MonitoringSnapshotService service = new MonitoringSnapshotService(
                Clock.fixed(STARTED_AT.plusSeconds(5), ZoneOffset.UTC),
                STARTED_AT,
                "0.6.1",
                List.of(
                        new JmxCpuMbeanCollector(),
                        new JmxHeapMbeanCollector(),
                        new JmxThreadMbeanCollector(),
                        new MeterCollector(meters),
                        new JmxDispatcherQueueCollector()
                )
        );

        MonitoringSnapshot snapshot = service.snapshot();
        String json = Json.serialize(snapshot);

        assertThat(snapshot.server().version()).isEqualTo("0.6.1");
        assertThat(snapshot.server().uptimeMillis()).isEqualTo(5000);
        assertThat(snapshot.jvm()).isNotNull();
        assertThat(snapshot.channelWrites()).isEqualTo(new ChannelWriteSnapshot(2, 128, 1, 3));
        assertThat(snapshot.queues()).isNotNull();
        assertThat(json).contains("\"server\"", "\"jvm\"", "\"channelWrites\"", "\"skippedMessages\":3", "\"queues\"",
                "\"connections\":{\"connections\":1", "\"sessions\":1", "\"subscriptions\":8",
                "\"dispatch\":{\"received\":1", "\"refusedFlowControl\":2", "\"deliveryAttempts\":38",
                "\"stomp\":{\"errorsSent\":{", "\"too_many_subscriptions\":1", "\"other\":0}}");
    }

    @Test
    void sections_without_a_collector_stay_empty() {
        MonitoringSnapshotService service = new MonitoringSnapshotService(
                Clock.fixed(STARTED_AT, ZoneOffset.UTC),
                STARTED_AT,
                "0.9.3",
                List.of(new JmxHeapMbeanCollector())
        );

        MonitoringSnapshot snapshot = service.snapshot();

        assertThat(snapshot.jvm().heap()).isNotNull();
        assertThat(snapshot.jvm().cpu()).isNull();
        assertThat(snapshot.channelWrites()).isEqualTo(new ChannelWriteSnapshot(0, 0, 0, 0));
        assertThat(snapshot.queues()).isEmpty();
        assertThat(snapshot.connections()).isEqualTo(ConnectionSnapshot.EMPTY);
        assertThat(snapshot.dispatch()).isEqualTo(DispatchSnapshot.EMPTY);
        assertThat(snapshot.stomp()).isEqualTo(StompSnapshot.EMPTY);
        assertThat(snapshot.eventLoops()).isEmpty();
    }

    @Test
    void stomp_section_is_read_from_the_stomp_meters() {
        stomp.errorSent(StompErrorCode.TOO_MANY_SUBSCRIPTIONS);
        stomp.errorSent(null);

        StompSnapshot model = meterSnapshot().stomp();

        assertThat(model.errorsSent()).hasSize(StompErrorCode.values().length + 1);
        assertThat(model.errorsSent("too_many_subscriptions")).isOne();
        assertThat(model.errorsSent("other")).isOne();
        assertThat(model.errorsSent("invalid_frame")).isZero();
    }

    @Test
    void connection_section_is_read_from_the_connection_meters() {
        for (int i = 0; i < 5; i++) {
            connections.connectionAccepted();
        }
        for (int i = 0; i < 3; i++) {
            connections.connectionClosed();
        }
        connections.sessionOpened();
        connections.subscriptionsAdded(9);
        connections.subscriptionsRemoved(2);

        assertThat(meterSnapshot().connections()).isEqualTo(new ConnectionSnapshot(2, 5, 3, 1, 7));
    }

    @Test
    void dispatch_section_is_read_from_the_dispatch_meters() {
        dispatch.recordReceived();
        dispatch.recordRefused(DispatchResult.FULL);
        dispatch.recordRefused(DispatchResult.PAUSED);
        dispatch.recordRefused(DispatchResult.TOO_LARGE);
        dispatch.recordRefused(DispatchResult.CLOSED);
        dispatch.recordFlowControlRefused();
        dispatch.recordDispatched(3);
        dispatch.recordDropped(2);
        dispatch.recordDeliveryAttempts(30);
        dispatch.recordExportTimeout();
        dispatch.recordExportError();

        assertThat(meterSnapshot().dispatch()).isEqualTo(new DispatchSnapshot(1, 1, 1, 1, 1, 1, 3, 2, 30, 1, 1));
    }

    @Test
    void event_loop_section_is_read_from_the_event_loop_meters() {
        primaryEventLoops.increment();
        secondaryEventLoops.add(4);
        secondaryMaxPendingTasks.set(3500);
        eventLoopBusyTime.get("secondary").add(2_400_000_000L);
        taskEventLoops.add(2);

        Map<String, EventLoopSnapshot> eventLoops = meterSnapshot().eventLoops();

        assertThat(eventLoops).containsOnlyKeys("primary", "secondary", "task");
        assertThat(eventLoops.get("primary")).isEqualTo(new EventLoopSnapshot(1, 0, 0));
        assertThat(eventLoops.get("secondary")).isEqualTo(new EventLoopSnapshot(4, 3500, 2_400_000_000L));
        assertThat(eventLoops.get("task")).isEqualTo(new EventLoopSnapshot(2, 0, 0));
    }

    private UpDownCounter eventLoopMeters(String type, LongSupplier maxPendingTasks) {
        Map<String, String> attributes = Map.of("type", type);
        meters.gauge("titan.eventloop.pending.tasks.max", "{task}", "", attributes, maxPendingTasks);
        eventLoopBusyTime.put(type, meters.counter("titan.eventloop.busy.time", "ns", "", attributes));
        return meters.upDownCounter("titan.eventloop.count", "{loop}", "", attributes);
    }

    private MonitoringSnapshot meterSnapshot() {
        return new MonitoringSnapshotService(
                Clock.fixed(STARTED_AT, ZoneOffset.UTC), STARTED_AT, "0.9.3", List.of(new MeterCollector(meters))
        ).snapshot();
    }
}
