package org.traffichunter.titan.monitor;

import java.util.List;
import java.util.ServiceLoader;

/**
 * Pushes the metrics that {@link MetricCollector#metrics()} defines to an external system.
 *
 * <p>{@link MonitorRuntimeLauncher} starts every exporter found on the classpath when
 * {@code titan.monitor.otel.enabled} is set.</p>
 */
public interface MetricsExporter {

    static List<MetricsExporter> load() {
        return ServiceLoader.load(MetricsExporter.class, MetricsExporter.class.getClassLoader())
                .stream()
                .map(ServiceLoader.Provider::get)
                .toList();
    }

    AutoCloseable start(List<MetricCollector<?>> collectors);
}
