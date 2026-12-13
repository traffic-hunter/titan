package org.traffichunter.titan.monitor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetrics;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.ConnectionSnapshot;
import org.traffichunter.titan.monitor.model.CpuMetricModel;
import org.traffichunter.titan.monitor.model.DispatchSnapshot;
import org.traffichunter.titan.monitor.model.EventLoopSnapshot;
import org.traffichunter.titan.monitor.model.HeapMetricModel;
import org.traffichunter.titan.monitor.model.JvmSnapshot;
import org.traffichunter.titan.monitor.model.MeterValues;
import org.traffichunter.titan.monitor.model.MonitoringSnapshot;
import org.traffichunter.titan.monitor.model.QueueMetricModel;
import org.traffichunter.titan.monitor.model.ServerSnapshot;
import org.traffichunter.titan.monitor.model.StompSnapshot;
import org.traffichunter.titan.monitor.model.ThreadMetricModel;

/**
 * Builds a monitoring snapshot from a list of collectors.
 *
 * <p>A section whose collector is not in the list is left empty. The channel write, connection,
 * dispatch, STOMP, and event loop sections are all read from the one {@link MeterCollector}.</p>
 */
public final class MonitoringSnapshotService {

    private final Clock clock;
    private final Instant startedAt;
    private final String version;
    private final List<MetricCollector<?>> collectors;

    public MonitoringSnapshotService(String version) {
        this(Clock.systemUTC(), Instant.now(), version, MetricCollectors.defaults());
    }

    public MonitoringSnapshotService(
            Clock clock,
            Instant startedAt,
            String version,
            List<MetricCollector<?>> collectors
    ) {
        this.clock = clock;
        this.startedAt = startedAt;
        this.version = version;
        this.collectors = List.copyOf(collectors);
    }

    /** The collectors this snapshot reads, for other views of the same values. */
    public List<MetricCollector<?>> collectors() {
        return collectors;
    }

    public MonitoringSnapshot snapshot() {
        Instant timestamp = clock.instant();
        CpuMetricModel cpu = null;
        HeapMetricModel heap = null;
        ThreadMetricModel thread = null;
        MeterValues meters = null;
        QueueMetricModel queues = QueueMetricModel.EMPTY;
        for (MetricCollector<?> collector : collectors) {
            switch (collector.collect()) {
                case CpuMetricModel model -> cpu = model;
                case HeapMetricModel model -> heap = model;
                case ThreadMetricModel model -> thread = model;
                case MeterValues model -> meters = model;
                case QueueMetricModel model -> queues = model;
            }
        }

        return new MonitoringSnapshot(
                new ServerSnapshot(
                        version,
                        startedAt,
                        timestamp,
                        Duration.between(startedAt, timestamp).toMillis()
                ),
                new JvmSnapshot(cpu, heap, thread),
                meters == null ? new ChannelWriteSnapshot(0, 0, 0) : channelWrites(meters),
                queues.queues(),
                meters == null ? ConnectionSnapshot.EMPTY : connections(meters),
                meters == null ? DispatchSnapshot.EMPTY : dispatch(meters),
                meters == null ? StompSnapshot.EMPTY : stomp(meters),
                meters == null ? Map.of() : eventLoops(meters)
        );
    }

    private static ChannelWriteSnapshot channelWrites(MeterValues meters) {
        return new ChannelWriteSnapshot(
                Math.toIntExact(meters.value("titan.channel.write.buffer.count")),
                meters.value("titan.channel.write.pending.bytes"),
                Math.toIntExact(meters.value("titan.channel.write.non_writable.count")),
                meters.value("titan.delivery.skipped")
        );
    }

    private static ConnectionSnapshot connections(MeterValues meters) {
        return new ConnectionSnapshot(
                meters.value("titan.connection.count"),
                meters.value("titan.connection.accepted"),
                meters.value("titan.connection.closed"),
                meters.value("titan.session.count"),
                meters.value("titan.subscription.count")
        );
    }

    private static StompSnapshot stomp(MeterValues meters) {
        Map<String, Long> errorsSent = new LinkedHashMap<>();
        for (StompErrorCode code : StompErrorCode.values()) {
            errorsSent.put(StompProtocolMetrics.key(code), errorSent(meters, StompProtocolMetrics.key(code)));
        }
        errorsSent.put(StompProtocolMetrics.OTHER, errorSent(meters, StompProtocolMetrics.OTHER));
        return new StompSnapshot(errorsSent);
    }

    private static Map<String, EventLoopSnapshot> eventLoops(MeterValues meters) {
        Map<String, EventLoopSnapshot> eventLoops = new LinkedHashMap<>();
        for (String type : List.of("primary", "secondary", "task")) {
            eventLoops.put(type, new EventLoopSnapshot(
                    meters.value("titan.eventloop.count{type=" + type + "}"),
                    meters.value("titan.eventloop.pending.tasks.max{type=" + type + "}"),
                    meters.value("titan.eventloop.busy.time{type=" + type + "}")
            ));
        }
        return eventLoops;
    }

    private static long errorSent(MeterValues meters, String reason) {
        return meters.value("titan.stomp.error.sent{reason=" + reason + "}");
    }

    private static DispatchSnapshot dispatch(MeterValues meters) {
        return new DispatchSnapshot(
                meters.value("titan.message.received"),
                meters.value("titan.message.refused{reason=full}"),
                meters.value("titan.message.refused{reason=paused}"),
                meters.value("titan.message.refused{reason=too_large}"),
                meters.value("titan.message.refused{reason=closed}"),
                meters.value("titan.message.refused{reason=flow_control}"),
                meters.value("titan.message.dispatched"),
                meters.value("titan.message.dropped"),
                meters.value("titan.delivery.attempted"),
                meters.value("titan.export.failed{reason=timeout}"),
                meters.value("titan.export.failed{reason=error}")
        );
    }
}
