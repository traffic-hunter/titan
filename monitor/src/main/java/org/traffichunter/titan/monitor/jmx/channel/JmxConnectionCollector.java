package org.traffichunter.titan.monitor.jmx.channel;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.function.Supplier;
import javax.management.Attribute;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import org.traffichunter.titan.core.util.management.ConnectionMetricsMbeans;
import org.traffichunter.titan.monitor.model.ConnectionSnapshot;

/**
 * Reads the process-wide STOMP connection counts from JMX.
 *
 * @author yun
 */
public final class JmxConnectionCollector {

    private static final String[] ATTRIBUTES = {
            "Connections", "AcceptedConnections", "ClosedConnections", "Sessions", "Subscriptions"
    };

    private final Supplier<ConnectionSnapshot> connections;

    public JmxConnectionCollector() {
        this(ManagementFactory.getPlatformMBeanServer());
    }

    public JmxConnectionCollector(MBeanServerConnection server) {
        this(() -> collect(server));
    }

    public JmxConnectionCollector(Supplier<ConnectionSnapshot> connections) {
        this.connections = connections;
    }

    public ConnectionSnapshot collect() {
        return connections.get();
    }

    private static ConnectionSnapshot collect(MBeanServerConnection server) {
        ObjectName name = ConnectionMetricsMbeans.objectName();
        try {
            // No STOMP server has started in this process yet.
            if (!server.isRegistered(name)) {
                return ConnectionSnapshot.EMPTY;
            }
            List<Attribute> values = server.getAttributes(name, ATTRIBUTES).asList();
            return new ConnectionSnapshot(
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
