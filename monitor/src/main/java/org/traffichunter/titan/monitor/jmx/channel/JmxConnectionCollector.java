package org.traffichunter.titan.monitor.jmx.channel;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.function.Supplier;
import javax.management.Attribute;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import org.traffichunter.titan.core.util.management.ConnectionMetricsMbeans;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.model.ConnectionMetricModel;

/**
 * Reads the process-wide STOMP connection counts from JMX.
 *
 * @author yun
 */
public final class JmxConnectionCollector implements MetricCollector<ConnectionMetricModel> {

    private static final String[] ATTRIBUTES = {
            "Connections", "AcceptedConnections", "ClosedConnections", "Sessions", "Subscriptions"
    };

    private final Supplier<ConnectionMetricModel> connections;

    public JmxConnectionCollector() {
        this(ManagementFactory.getPlatformMBeanServer());
    }

    public JmxConnectionCollector(MBeanServerConnection server) {
        this(() -> collect(server));
    }

    public JmxConnectionCollector(Supplier<ConnectionMetricModel> connections) {
        this.connections = connections;
    }

    @Override
    public ConnectionMetricModel collect() {
        return connections.get();
    }

    @Override
    public List<MetricDefinition<ConnectionMetricModel>> metrics() {
        return List.of(
                MetricDefinition.upDownCounter("titan.connection.count", "{connection}",
                        "Open STOMP connections, with or without CONNECT", ConnectionMetricModel::connections),
                MetricDefinition.counter("titan.connection.accepted", "{connection}",
                        "STOMP connections accepted", ConnectionMetricModel::acceptedConnections),
                MetricDefinition.counter("titan.connection.closed", "{connection}",
                        "STOMP connections closed", ConnectionMetricModel::closedConnections),
                MetricDefinition.upDownCounter("titan.session.count", "{session}",
                        "Open STOMP connections that completed CONNECT", ConnectionMetricModel::sessions),
                MetricDefinition.upDownCounter("titan.subscription.count", "{subscription}",
                        "Active STOMP subscriptions", ConnectionMetricModel::subscriptions)
        );
    }

    private static ConnectionMetricModel collect(MBeanServerConnection server) {
        ObjectName name = ConnectionMetricsMbeans.objectName();
        try {
            // No STOMP server has started in this process yet.
            if (!server.isRegistered(name)) {
                return ConnectionMetricModel.EMPTY;
            }
            List<Attribute> values = server.getAttributes(name, ATTRIBUTES).asList();
            return new ConnectionMetricModel(
                    (Long) values.get(0).getValue(),
                    (Long) values.get(1).getValue(),
                    (Long) values.get(2).getValue(),
                    (Long) values.get(3).getValue(),
                    (Long) values.get(4).getValue()
            );
        } catch (Exception e) {
            throw new IllegalStateException("Failed to collect connection metrics", e);
        }
    }
}
