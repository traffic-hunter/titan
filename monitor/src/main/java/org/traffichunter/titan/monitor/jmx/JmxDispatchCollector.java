package org.traffichunter.titan.monitor.jmx;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import javax.management.Attribute;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import org.traffichunter.titan.dispatch.DispatchMetricsMbeans;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.MetricDefinition.Kind;
import org.traffichunter.titan.monitor.model.DispatchMetricModel;

/**
 * Reads the process-wide dispatch counts from JMX.
 *
 * @author yun
 */
public final class JmxDispatchCollector implements MetricCollector<DispatchMetricModel> {

    private static final String[] ATTRIBUTES = {
            "ReceivedMessages", "RefusedFull", "RefusedPaused", "RefusedTooLarge", "RefusedClosed",
            "RefusedFlowControl", "DispatchedMessages", "DroppedMessages", "DeliveryAttempts",
            "ExportTimeouts", "ExportErrors"
    };

    private final Supplier<DispatchMetricModel> dispatch;

    public JmxDispatchCollector() {
        this(ManagementFactory.getPlatformMBeanServer());
    }

    public JmxDispatchCollector(MBeanServerConnection server) {
        this(() -> collect(server));
    }

    public JmxDispatchCollector(Supplier<DispatchMetricModel> dispatch) {
        this.dispatch = dispatch;
    }

    @Override
    public DispatchMetricModel collect() {
        return dispatch.get();
    }

    @Override
    public List<MetricDefinition<DispatchMetricModel>> metrics() {
        return List.of(
                MetricDefinition.counter("titan.message.received", "{message}",
                        "Messages a destination queue accepted", DispatchMetricModel::received),
                refused("full", DispatchMetricModel::refusedFull),
                refused("paused", DispatchMetricModel::refusedPaused),
                refused("too_large", DispatchMetricModel::refusedTooLarge),
                refused("closed", DispatchMetricModel::refusedClosed),
                refused("flow_control", DispatchMetricModel::refusedFlowControl),
                MetricDefinition.counter("titan.message.dispatched", "{message}",
                        "Messages handed to the exporter", DispatchMetricModel::dispatched),
                MetricDefinition.counter("titan.message.dropped", "{message}",
                        "Messages a dispatch handler stopped or failed on", DispatchMetricModel::dropped),
                MetricDefinition.counter("titan.delivery.attempted", "{message}",
                        "Messages handed to subscribers, one per subscriber", DispatchMetricModel::deliveryAttempts),
                exportFailed("timeout", DispatchMetricModel::exportTimeouts),
                exportFailed("error", DispatchMetricModel::exportErrors)
        );
    }

    private static MetricDefinition<DispatchMetricModel> refused(
            String reason, ToLongFunction<DispatchMetricModel> value) {
        return new MetricDefinition<>("titan.message.refused", Kind.COUNTER, "{message}",
                "Messages refused before they reached a destination queue", Map.of("reason", reason), value);
    }

    private static MetricDefinition<DispatchMetricModel> exportFailed(
            String reason, ToLongFunction<DispatchMetricModel> value) {
        return new MetricDefinition<>("titan.export.failed", Kind.COUNTER, "{export}",
                "Exports that timed out or failed", Map.of("reason", reason), value);
    }

    private static DispatchMetricModel collect(MBeanServerConnection server) {
        ObjectName name = DispatchMetricsMbeans.objectName();
        try {
            // No message has gone through a gateway in this process yet.
            if (!server.isRegistered(name)) {
                return DispatchMetricModel.EMPTY;
            }
            List<Attribute> values = server.getAttributes(name, ATTRIBUTES).asList();
            return new DispatchMetricModel(
                    (Long) values.get(0).getValue(),
                    (Long) values.get(1).getValue(),
                    (Long) values.get(2).getValue(),
                    (Long) values.get(3).getValue(),
                    (Long) values.get(4).getValue(),
                    (Long) values.get(5).getValue(),
                    (Long) values.get(6).getValue(),
                    (Long) values.get(7).getValue(),
                    (Long) values.get(8).getValue(),
                    (Long) values.get(9).getValue(),
                    (Long) values.get(10).getValue()
            );
        } catch (Exception e) {
            throw new IllegalStateException("Failed to collect dispatch metrics", e);
        }
    }
}
