package org.traffichunter.titan.monitor.jmx.channel;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.function.LongSupplier;
import javax.management.MBeanServerConnection;
import org.traffichunter.titan.dispatch.SlowConsumerMetricsMbeans;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.model.SlowConsumerMetricModel;

/**
 * Reads the process-wide slow-consumer skip counter from JMX.
 *
 * @author yun
 */
public final class JmxSlowConsumerCollector implements MetricCollector<SlowConsumerMetricModel> {

    private final LongSupplier skippedMessages;

    public JmxSlowConsumerCollector() {
        this(ManagementFactory.getPlatformMBeanServer());
    }

    public JmxSlowConsumerCollector(MBeanServerConnection server) {
        this(() -> collect(server));
    }

    public JmxSlowConsumerCollector(LongSupplier skippedMessages) {
        this.skippedMessages = skippedMessages;
    }

    @Override
    public SlowConsumerMetricModel collect() {
        return new SlowConsumerMetricModel(skippedMessages.getAsLong());
    }

    @Override
    public List<MetricDefinition<SlowConsumerMetricModel>> metrics() {
        return List.of(MetricDefinition.counter("titan.delivery.skipped", "{message}",
                "Deliveries skipped because the subscriber channel was not writable",
                SlowConsumerMetricModel::skippedMessages));
    }

    private static long collect(MBeanServerConnection server) {
        try {
            if (!server.isRegistered(SlowConsumerMetricsMbeans.objectName())) {
                return 0;
            }
            return (Long) server.getAttribute(SlowConsumerMetricsMbeans.objectName(), "SkippedMessages");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to collect slow consumer metrics", e);
        }
    }
}
