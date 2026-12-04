package org.traffichunter.titan.monitor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.traffichunter.titan.monitor.model.ChannelWriteMetricModel;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.ConnectionMetricModel;
import org.traffichunter.titan.monitor.model.CpuMetricModel;
import org.traffichunter.titan.monitor.model.DispatchMetricModel;
import org.traffichunter.titan.monitor.model.HeapMetricModel;
import org.traffichunter.titan.monitor.model.JvmSnapshot;
import org.traffichunter.titan.monitor.model.MonitoringSnapshot;
import org.traffichunter.titan.monitor.model.QueueMetricModel;
import org.traffichunter.titan.monitor.model.ServerSnapshot;
import org.traffichunter.titan.monitor.model.SlowConsumerMetricModel;
import org.traffichunter.titan.monitor.model.StompMetricModel;
import org.traffichunter.titan.monitor.model.ThreadMetricModel;

/**
 * Builds a monitoring snapshot from a list of collectors.
 *
 * <p>A section whose collector is not in the list is left empty.</p>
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

    public MonitoringSnapshot snapshot() {
        Instant timestamp = clock.instant();
        CpuMetricModel cpu = null;
        HeapMetricModel heap = null;
        ThreadMetricModel thread = null;
        ChannelWriteMetricModel channelWrites = ChannelWriteMetricModel.EMPTY;
        SlowConsumerMetricModel slowConsumers = SlowConsumerMetricModel.EMPTY;
        QueueMetricModel queues = QueueMetricModel.EMPTY;
        ConnectionMetricModel connections = ConnectionMetricModel.EMPTY;
        DispatchMetricModel dispatch = DispatchMetricModel.EMPTY;
        StompMetricModel stomp = StompMetricModel.EMPTY;
        for (MetricCollector<?> collector : collectors) {
            switch (collector.collect()) {
                case CpuMetricModel model -> cpu = model;
                case HeapMetricModel model -> heap = model;
                case ThreadMetricModel model -> thread = model;
                case ChannelWriteMetricModel model -> channelWrites = model;
                case SlowConsumerMetricModel model -> slowConsumers = model;
                case QueueMetricModel model -> queues = model;
                case ConnectionMetricModel model -> connections = model;
                case DispatchMetricModel model -> dispatch = model;
                case StompMetricModel model -> stomp = model;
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
                new ChannelWriteSnapshot(
                        channelWrites.activeBuffers(),
                        channelWrites.pendingBytes(),
                        channelWrites.nonWritableBuffers(),
                        slowConsumers.skippedMessages()
                ),
                queues.queues(),
                connections,
                dispatch,
                stomp
        );
    }
}
