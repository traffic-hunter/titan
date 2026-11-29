package org.traffichunter.titan.monitor;

import java.util.List;
import org.traffichunter.titan.monitor.jmx.channel.JmxChannelWriteBufferCollector;
import org.traffichunter.titan.monitor.jmx.channel.JmxSlowConsumerCollector;
import org.traffichunter.titan.monitor.jmx.queue.JmxDispatcherQueueCollector;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.QueueSnapshot;

final class JmxMetricsSource implements MetricsSource {

    private final JmxChannelWriteBufferCollector channelWriteCollector = new JmxChannelWriteBufferCollector();
    private final JmxSlowConsumerCollector slowConsumerCollector = new JmxSlowConsumerCollector();
    private final JmxDispatcherQueueCollector queueCollector = new JmxDispatcherQueueCollector();

    @Override
    public ChannelWriteSnapshot channelWrites() {
        return channelWriteCollector.collect();
    }

    @Override
    public long skippedMessages() {
        return slowConsumerCollector.collect();
    }

    @Override
    public List<QueueSnapshot> queues() {
        return queueCollector.collect();
    }
}
