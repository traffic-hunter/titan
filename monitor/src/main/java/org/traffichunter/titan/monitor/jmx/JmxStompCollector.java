package org.traffichunter.titan.monitor.jmx;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetrics;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetricsMbeans;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.MetricDefinition.Kind;
import org.traffichunter.titan.monitor.model.StompMetricModel;

/**
 * Reads the process-wide STOMP ERROR counts from JMX.
 *
 * @author yun
 */
public final class JmxStompCollector implements MetricCollector<StompMetricModel> {

    private final Supplier<StompMetricModel> stomp;

    public JmxStompCollector() {
        this(ManagementFactory.getPlatformMBeanServer());
    }

    public JmxStompCollector(MBeanServerConnection server) {
        this(() -> collect(server));
    }

    public JmxStompCollector(Supplier<StompMetricModel> stomp) {
        this.stomp = stomp;
    }

    @Override
    public StompMetricModel collect() {
        return stomp.get();
    }

    @Override
    public List<MetricDefinition<StompMetricModel>> metrics() {
        List<MetricDefinition<StompMetricModel>> metrics = new ArrayList<>();
        for (StompErrorCode code : StompErrorCode.values()) {
            metrics.add(errorSent(StompProtocolMetrics.key(code)));
        }
        metrics.add(errorSent(StompProtocolMetrics.OTHER));
        return metrics;
    }

    private static MetricDefinition<StompMetricModel> errorSent(String reason) {
        return new MetricDefinition<>("titan.stomp.error.sent", Kind.COUNTER, "{frame}",
                "STOMP ERROR frames sent, by error code", Map.of("reason", reason),
                model -> model.errorsSent(reason));
    }

    @SuppressWarnings("unchecked")
    private static StompMetricModel collect(MBeanServerConnection server) {
        ObjectName name = StompProtocolMetricsMbeans.objectName();
        try {
            // No STOMP ERROR has been sent in this process yet.
            if (!server.isRegistered(name)) {
                return StompMetricModel.EMPTY;
            }
            return new StompMetricModel((Map<String, Long>) server.getAttribute(name, "ErrorsSent"));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to collect STOMP metrics", e);
        }
    }
}
