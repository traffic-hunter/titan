package org.traffichunter.titan.monitor.otel;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.util.meter.Meters;
import org.traffichunter.titan.monitor.MeterCollector;
import org.traffichunter.titan.monitor.MetricsExporter;
import org.traffichunter.titan.monitor.jmx.JmxConnectionCollector;
import org.traffichunter.titan.monitor.model.ConnectionMetricModel;

class OtelMetricsExporterTest {

    @Test
    void exporter_is_discoverable_by_service_loader() {
        assertThat(MetricsExporter.load())
                .anySatisfy(exporter -> assertThat(exporter).isInstanceOf(OtelMetricsExporter.class));
    }

    @Test
    void exporter_sends_titan_metrics_over_otlp_http() throws Exception {
        BlockingQueue<String> requests = new LinkedBlockingQueue<>();
        HttpServer receiver = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        receiver.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
                    + new String(body, StandardCharsets.ISO_8859_1));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        receiver.start();

        AutoCloseable sdk = new OtelMetricsExporter(Map.of(
                "otel.exporter.otlp.endpoint", "http://127.0.0.1:" + receiver.getAddress().getPort(),
                "otel.metric.export.interval", "100"
        )).start(List.of(
                skipped(0),
                new JmxConnectionCollector(() -> ConnectionMetricModel.EMPTY)
        ));
        try {
            assertThat(requests.poll(10, TimeUnit.SECONDS))
                    .startsWith("POST /v1/metrics ")
                    .contains("titan.delivery.skipped", "titan.connection.count");
        } finally {
            sdk.close();
            receiver.stop(0);
        }
    }

    private static MeterCollector skipped(long count) {
        Meters meters = new Meters();
        meters.counter("titan.delivery.skipped", "{message}", "Skipped", Map.of()).add(count);
        return new MeterCollector(meters);
    }
}
