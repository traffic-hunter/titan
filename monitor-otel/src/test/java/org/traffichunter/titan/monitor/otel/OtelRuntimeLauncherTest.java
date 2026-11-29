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
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.core.spi.RuntimeLauncher;

class OtelRuntimeLauncherTest {

    private static final ServerSettings SERVER =
            new ServerSettings(ServerSettings.Transport.TCP, null, 61613, 1, null, null, null, null);

    @Test
    void runtime_launcher_is_discoverable_by_service_loader() {
        assertThat(RuntimeLauncher.load())
                .anySatisfy(launcher -> assertThat(launcher).isInstanceOf(OtelRuntimeLauncher.class));
    }

    @Test
    void runtime_launcher_creates_nothing_when_otel_is_disabled() {
        Settings settings = new Settings(SERVER, Settings.MonitorSettings.disabled(), null);

        assertThat(new OtelRuntimeLauncher().start(settings, List.of())).isEmpty();
    }

    @Test
    void runtime_launcher_exports_titan_metrics_over_otlp_http() throws Exception {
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

        Settings settings = new Settings(
                SERVER,
                new Settings.MonitorSettings(false, null, 0, null, 0, new Settings.OtelSettings(true)),
                null
        );
        List<AutoCloseable> closeables = new OtelRuntimeLauncher(Map.of(
                "otel.exporter.otlp.endpoint", "http://127.0.0.1:" + receiver.getAddress().getPort(),
                "otel.metric.export.interval", "100"
        )).start(settings, List.of());
        try {
            assertThat(requests.poll(10, TimeUnit.SECONDS))
                    .startsWith("POST /v1/metrics ")
                    .contains("titan.channel.write.buffer.count", "titan.queue.pending.bytes");
        } finally {
            for (AutoCloseable closeable : closeables) {
                closeable.close();
            }
            receiver.stop(0);
        }
    }
}
