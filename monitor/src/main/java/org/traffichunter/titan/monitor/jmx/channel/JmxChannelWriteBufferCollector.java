package org.traffichunter.titan.monitor.jmx.channel;

import java.util.List;
import javax.management.MBeanServerConnection;
import org.traffichunter.titan.core.util.management.ChannelWriteBufferResource;
import org.traffichunter.titan.core.util.management.ChannelWriteBufferResourceDetector;
import org.traffichunter.titan.core.util.management.ResourceDetector;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.model.ChannelWriteMetricModel;

/**
 * Reads the process-wide channel write buffer state.
 *
 * @author yun
 */
public final class JmxChannelWriteBufferCollector implements MetricCollector<ChannelWriteMetricModel> {

    private final ResourceDetector<ChannelWriteBufferResource> resourceDetector;

    public JmxChannelWriteBufferCollector() {
        this(new ChannelWriteBufferResourceDetector());
    }

    public JmxChannelWriteBufferCollector(MBeanServerConnection server) {
        this(new ChannelWriteBufferResourceDetector(server));
    }

    public JmxChannelWriteBufferCollector(ResourceDetector<ChannelWriteBufferResource> resourceDetector) {
        this.resourceDetector = resourceDetector;
    }

    @Override
    public ChannelWriteMetricModel collect() {
        ChannelWriteBufferResource resource = resourceDetector.detect();
        return new ChannelWriteMetricModel(
                resource.activeBuffers(),
                resource.pendingBytes(),
                resource.nonWritableBuffers()
        );
    }

    @Override
    public List<MetricDefinition<ChannelWriteMetricModel>> metrics() {
        return List.of(
                MetricDefinition.upDownCounter("titan.channel.write.buffer.count", "{buffer}",
                        "Open channel write buffers", ChannelWriteMetricModel::activeBuffers),
                MetricDefinition.upDownCounter("titan.channel.write.pending.bytes", "By",
                        "Bytes waiting to be written to sockets", ChannelWriteMetricModel::pendingBytes),
                MetricDefinition.upDownCounter("titan.channel.write.non_writable.count", "{buffer}",
                        "Write buffers above their high watermark", ChannelWriteMetricModel::nonWritableBuffers)
        );
    }
}
