package org.traffichunter.titan.monitor;

import java.util.List;
import java.util.ServiceLoader;
import org.checkerframework.checker.mustcall.qual.MustCall;

/**
 * Pushes the metrics that {@link MetricCollector#metrics()} defines to an external system.
 *
 * <p>Bootstrap starts every exporter found on the classpath when
 * {@code titan.monitor.otel.enabled} is set.</p>
 */
public interface MetricsExporter {

    static List<MetricsExporter> load() {
        return ServiceLoader.load(MetricsExporter.class, MetricsExporter.class.getClassLoader())
                .stream()
                .map(ServiceLoader.Provider::get)
                .toList();
    }

    @MustCall("close") AutoCloseable start(List<MetricCollector<?>> collectors);
}
