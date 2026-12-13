package org.traffichunter.titan.bootstrap.monitor;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.bootstrap.spi.ConfiguredServer;
import org.traffichunter.titan.bootstrap.spi.RuntimeLauncher;
import org.traffichunter.titan.core.util.concurrent.TitanThreadFactory;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricCollectors;
import org.traffichunter.titan.monitor.MetricsExporter;
import org.traffichunter.titan.monitor.MonitoringSnapshotService;
import org.traffichunter.titan.monitor.http.MonitoringHttpServer;

public final class MonitorRuntimeLauncher implements RuntimeLauncher {

    private static final Logger log = LoggerFactory.getLogger(MonitorRuntimeLauncher.class);

    // The exporters move into the returned list, which the caller closes.
    @Override
    @SuppressWarnings("resourceleak")
    public List<AutoCloseable> start(Settings settings, List<ConfiguredServer> servers) {
        Settings.MonitorSettings monitor = settings.monitor();
        List<AutoCloseable> closeables = new ArrayList<>();
        try {
            if (monitor.enabled()) {
                closeables.add(startHttpServer(monitor));
            }
            if (monitor.otel().enabled()) {
                List<MetricsExporter> exporters = MetricsExporter.load();
                if (exporters.isEmpty()) {
                    log.warn("titan.monitor.otel.enabled is set but titan-monitor-otel is not on the classpath");
                }
                List<MetricCollector<?>> collectors = MetricCollectors.defaults();
                for (MetricsExporter exporter : exporters) {
                    closeables.add(exporter.start(collectors));
                }
            }
        } catch (RuntimeException e) {
            for (AutoCloseable closeable : closeables) {
                try {
                    closeable.close();
                } catch (Exception closeFailure) {
                    e.addSuppressed(closeFailure);
                }
            }
            throw e;
        }
        return closeables;
    }

    private static AutoCloseable startHttpServer(Settings.MonitorSettings monitor) {
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService(version()))
                .host(monitor.host())
                .port(monitor.port())
                .threadPoolSize(monitor.threadPoolSize())
                .token(monitor.token())
                .tls(monitor.tls().enabled() ? monitor.tls().options() : null)
                .build();
        Thread thread = TitanThreadFactory.platform("titan-monitor-http").newThread(server::start);
        thread.setDaemon(true);
        thread.start();
        log.info("Started Titan monitor HTTP server at {}://{}:{}",
                monitor.tls().enabled() ? "https" : "http", monitor.host(), monitor.port());
        return server::close;
    }

    private static String version() {
        Package pkg = MonitorRuntimeLauncher.class.getPackage();
        if (pkg == null) {
            return "unknown";
        }
        String version = pkg.getImplementationVersion();
        return version == null || version.isBlank() ? "unknown" : version;
    }
}
