package org.traffichunter.titan.monitor.jmx.queue;

import java.util.List;
import javax.management.MBeanServerConnection;
import org.traffichunter.titan.core.util.management.QueueResource;
import org.traffichunter.titan.core.util.management.QueueResourceDetector;
import org.traffichunter.titan.core.util.management.ResourceDetector;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.model.QueueMetricModel;
import org.traffichunter.titan.monitor.model.QueueSnapshot;

public final class JmxDispatcherQueueCollector implements MetricCollector<QueueMetricModel> {

    private final ResourceDetector<List<QueueResource>> resourceDetector;

    public JmxDispatcherQueueCollector() {
        this(new QueueResourceDetector());
    }

    public JmxDispatcherQueueCollector(MBeanServerConnection server) {
        this(new QueueResourceDetector(server));
    }

    public JmxDispatcherQueueCollector(ResourceDetector<List<QueueResource>> resourceDetector) {
        this.resourceDetector = resourceDetector;
    }

    @Override
    public QueueMetricModel collect() {
        return new QueueMetricModel(resourceDetector.detect().stream()
                .map(queue -> new QueueSnapshot(
                        queue.group(),
                        queue.destination(),
                        queue.size(),
                        queue.pendingBytes(),
                        queue.maxPendingBytes(),
                        queue.resumePendingBytes(),
                        queue.paused()
                ))
                .toList());
    }

    @Override
    public List<MetricDefinition<QueueMetricModel>> metrics() {
        return List.of(
                MetricDefinition.upDownCounter("titan.queue.count", "{queue}",
                        "Destination queues", model -> model.queues().size()),
                MetricDefinition.upDownCounter("titan.queue.paused.count", "{queue}",
                        "Queues refusing new messages", QueueMetricModel::pausedQueues),
                MetricDefinition.upDownCounter("titan.queue.pending.messages", "{message}",
                        "Messages waiting in all queues", QueueMetricModel::pendingMessages),
                MetricDefinition.upDownCounter("titan.queue.pending.bytes", "By",
                        "Payload bytes waiting in all queues", QueueMetricModel::pendingBytes)
        );
    }
}
