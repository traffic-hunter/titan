package org.traffichunter.titan.monitor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.traffichunter.titan.monitor.jmx.channel.JmxChannelWriteBufferCollector;
import org.traffichunter.titan.monitor.jmx.channel.JmxConnectionCollector;
import org.traffichunter.titan.monitor.jmx.channel.JmxSlowConsumerCollector;
import org.traffichunter.titan.monitor.jmx.cpu.JmxCpuMbeanCollector;
import org.traffichunter.titan.monitor.jmx.heap.JmxHeapMbeanCollector;
import org.traffichunter.titan.monitor.jmx.queue.JmxDispatcherQueueCollector;
import org.traffichunter.titan.monitor.jmx.thread.JmxThreadMbeanCollector;
import org.traffichunter.titan.monitor.model.JvmSnapshot;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.MonitoringSnapshot;
import org.traffichunter.titan.monitor.model.ServerSnapshot;

public final class MonitoringSnapshotService {

    private final Clock clock;
    private final Instant startedAt;
    private final String version;
    private final JmxCpuMbeanCollector cpuCollector;
    private final JmxHeapMbeanCollector heapCollector;
    private final JmxThreadMbeanCollector threadCollector;
    private final JmxChannelWriteBufferCollector channelWriteCollector;
    private final JmxSlowConsumerCollector slowConsumerCollector;
    private final JmxDispatcherQueueCollector queueCollector;
    private final JmxConnectionCollector connectionCollector;

    public MonitoringSnapshotService(String version) {
        this(
                Clock.systemUTC(),
                Instant.now(),
                version,
                new JmxCpuMbeanCollector(),
                new JmxHeapMbeanCollector(),
                new JmxThreadMbeanCollector(),
                new JmxChannelWriteBufferCollector(),
                new JmxSlowConsumerCollector(),
                new JmxDispatcherQueueCollector(),
                new JmxConnectionCollector()
        );
    }

    public MonitoringSnapshotService(
            Clock clock,
            Instant startedAt,
            String version,
            JmxCpuMbeanCollector cpuCollector,
            JmxHeapMbeanCollector heapCollector,
            JmxThreadMbeanCollector threadCollector,
            JmxDispatcherQueueCollector queueCollector
    ) {
        this(
                clock,
                startedAt,
                version,
                cpuCollector,
                heapCollector,
                threadCollector,
                new JmxChannelWriteBufferCollector(),
                new JmxSlowConsumerCollector(),
                queueCollector
        );
    }

    public MonitoringSnapshotService(
            Clock clock,
            Instant startedAt,
            String version,
            JmxCpuMbeanCollector cpuCollector,
            JmxHeapMbeanCollector heapCollector,
            JmxThreadMbeanCollector threadCollector,
            JmxChannelWriteBufferCollector channelWriteCollector,
            JmxDispatcherQueueCollector queueCollector
    ) {
        this(
                clock,
                startedAt,
                version,
                cpuCollector,
                heapCollector,
                threadCollector,
                channelWriteCollector,
                new JmxSlowConsumerCollector(),
                queueCollector
        );
    }

    public MonitoringSnapshotService(
            Clock clock,
            Instant startedAt,
            String version,
            JmxCpuMbeanCollector cpuCollector,
            JmxHeapMbeanCollector heapCollector,
            JmxThreadMbeanCollector threadCollector,
            JmxChannelWriteBufferCollector channelWriteCollector,
            JmxSlowConsumerCollector slowConsumerCollector,
            JmxDispatcherQueueCollector queueCollector
    ) {
        this(
                clock,
                startedAt,
                version,
                cpuCollector,
                heapCollector,
                threadCollector,
                channelWriteCollector,
                slowConsumerCollector,
                queueCollector,
                new JmxConnectionCollector()
        );
    }

    public MonitoringSnapshotService(
            Clock clock,
            Instant startedAt,
            String version,
            JmxCpuMbeanCollector cpuCollector,
            JmxHeapMbeanCollector heapCollector,
            JmxThreadMbeanCollector threadCollector,
            JmxChannelWriteBufferCollector channelWriteCollector,
            JmxSlowConsumerCollector slowConsumerCollector,
            JmxDispatcherQueueCollector queueCollector,
            JmxConnectionCollector connectionCollector
    ) {
        this.clock = clock;
        this.startedAt = startedAt;
        this.version = version;
        this.cpuCollector = cpuCollector;
        this.heapCollector = heapCollector;
        this.threadCollector = threadCollector;
        this.channelWriteCollector = channelWriteCollector;
        this.slowConsumerCollector = slowConsumerCollector;
        this.queueCollector = queueCollector;
        this.connectionCollector = connectionCollector;
    }

    public MonitoringSnapshot snapshot() {
        Instant timestamp = clock.instant();
        ChannelWriteSnapshot channelWrites = channelWriteCollector.collect();
        return new MonitoringSnapshot(
                new ServerSnapshot(
                        version,
                        startedAt,
                        timestamp,
                        Duration.between(startedAt, timestamp).toMillis()
                ),
                new JvmSnapshot(
                        cpuCollector.collect(),
                        heapCollector.collect(),
                        threadCollector.collect()
                ),
                new ChannelWriteSnapshot(
                        channelWrites.activeBuffers(),
                        channelWrites.pendingBytes(),
                        channelWrites.nonWritableBuffers(),
                        slowConsumerCollector.collect()
                ),
                queueCollector.collect(),
                connectionCollector.collect()
        );
    }
}
