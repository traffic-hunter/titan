/*
 * Copyright 2025 traffic-hunter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traffichunter.titan.smoke.titan;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.DockerImageName;
import org.traffichunter.titan.client.TitanClient;
import org.traffichunter.titan.core.codec.stomp.StompFrames;
import org.traffichunter.titan.core.util.buffer.Buffer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.traffichunter.titan.core.codec.stomp.StompHeaders.Elements.RECEIPT;

/**
 * Checks packaged-server and client lifecycle behavior at the process boundary.
 *
 * @author yun
 */
@TitanSmokeTest
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class TitanLifecycleSmokeTest {

    @Test
    void packaged_server_process_terminates_on_shutdown(TitanRuntime runtime) throws Exception {
        runtime.start(TitanSmokeTransport.TCP);
        runtime.client();

        assertThat(runtime.stop()).as("packaged Titan process must terminate").isTrue();
        assertThat(runtime.isRunning()).isFalse();
    }

    @Test
    void packaged_server_exits_with_status_1_when_startup_fails(TitanRuntime runtime) throws Exception {
        try (ServerSocket busy = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            int status = runtime.startOnBusyPort(TitanSmokeTransport.TCP, busy.getLocalPort(), Duration.ofSeconds(15));

            assertThat(status).as("exit status:\n%s", runtime.logs()).isEqualTo(1);
            assertThat(runtime.logs()).contains("Failed bootstrapping titan");
        }
    }

    @Test
    void packaged_server_runs_monitor_http_and_otlp_export_together(TitanRuntime runtime) throws Exception {
        LinkedBlockingQueue<String> requests = new LinkedBlockingQueue<>();
        HttpServer receiver = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        receiver.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
                    + new String(body, StandardCharsets.ISO_8859_1));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        receiver.start();
        try (HttpClient http = HttpClient.newHttpClient()) {
            int monitorPort = TitanRuntime.availablePort();
            runtime.monitor(monitorPort, "http://127.0.0.1:" + receiver.getAddress().getPort());
            runtime.start(TitanSmokeTransport.TCP);

            assertThat(requests.poll(10, TimeUnit.SECONDS))
                    .as("OTLP request from the packaged server:\n%s", runtime.logs())
                    .startsWith("POST /v1/metrics ")
                    .contains("titan.channel.write.buffer.count", "titan.queue.pending.bytes");
            HttpRequest health = HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + monitorPort + "/titan/monitor/health")).build();
            await().atMost(10, TimeUnit.SECONDS).ignoreExceptions().untilAsserted(() ->
                    assertThat(http.send(health, HttpResponse.BodyHandlers.discarding()).statusCode())
                            .isEqualTo(200));

            runtime.client().send("/queue/" + UUID.randomUUID(), "counted").get(10, TimeUnit.SECONDS);
            HttpRequest snapshot = HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + monitorPort + "/titan/monitor/snapshot")).build();
            await().atMost(10, TimeUnit.SECONDS).untilAsserted(() ->
                    assertThat(http.send(snapshot, HttpResponse.BodyHandlers.ofString()).body())
                            .contains("\"connections\":1", "\"sessions\":1", "\"dispatch\":{\"received\":1,"));
        } finally {
            receiver.stop(0);
        }
    }

    @Test
    @Timeout(value = 3, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void prometheus_scrapes_the_packaged_server_metrics(TitanRuntime runtime) throws Exception {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");
        int monitorPort = TitanRuntime.availablePort();
        runtime.monitor(monitorPort);
        runtime.start(TitanSmokeTransport.TCP);
        runtime.client().send("/queue/" + UUID.randomUUID(), "counted").get(10, TimeUnit.SECONDS);

        Testcontainers.exposeHostPorts(monitorPort);
        String configuration = """
                global:
                  scrape_interval: 1s
                scrape_configs:
                  - job_name: titan
                    metrics_path: /titan/monitor/metrics
                    static_configs:
                      - targets: ["host.testcontainers.internal:%d"]
                """.formatted(monitorPort);
        try (GenericContainer<?> prometheus = new GenericContainer<>(DockerImageName.parse("prom/prometheus:v3.17.0"))
                .withCopyToContainer(Transferable.of(configuration), "/etc/prometheus/prometheus.yml")
                .withExposedPorts(9090)
                .waitingFor(Wait.forHttp("/-/ready"));
             HttpClient http = HttpClient.newHttpClient()) {
            prometheus.start();
            String api = "http://" + prometheus.getHost() + ":" + prometheus.getMappedPort(9090) + "/api/v1/";

            HttpRequest targets = HttpRequest.newBuilder(URI.create(api + "targets")).build();
            await().atMost(30, TimeUnit.SECONDS).untilAsserted(() ->
                    assertThat(http.send(targets, HttpResponse.BodyHandlers.ofString()).body())
                            .contains("\"health\":\"up\""));

            HttpRequest received = HttpRequest.newBuilder(
                    URI.create(api + "query?query=titan_message_received_total")).build();
            await().atMost(30, TimeUnit.SECONDS).untilAsserted(() ->
                    assertThat(http.send(received, HttpResponse.BodyHandlers.ofString()).body())
                            .contains("\"__name__\":\"titan_message_received_total\"", ",\"1\"]"));
        }
    }

    @ParameterizedTest(name = "explicit disconnect, transport={0}")
    @EnumSource(TitanSmokeTransport.class)
    void explicit_disconnect_does_not_restore_the_connection_after_restart(
            TitanSmokeTransport transport,
            TitanRuntime runtime
    ) throws Exception {
        runtime.start(transport);
        TitanClient disconnected = runtime.client();
        disconnected.disconnect().get(10, TimeUnit.SECONDS);
        assertThat(disconnected.isConnected()).isFalse();

        runtime.restart();
        TitanClient fresh = runtime.client();
        String destination = "/queue/" + UUID.randomUUID();
        LinkedBlockingQueue<String> messages = new LinkedBlockingQueue<>();
        fresh.subscribe(destination, frame ->
                messages.add(new String(frame.body(), StandardCharsets.UTF_8))).get(10, TimeUnit.SECONDS);
        fresh.send(destination, "fresh-connection").get(10, TimeUnit.SECONDS);

        assertThat(messages.poll(10, TimeUnit.SECONDS)).isEqualTo("fresh-connection");
        await().during(600, TimeUnit.MILLISECONDS).atMost(10, TimeUnit.SECONDS)
                .untilAsserted(() -> assertThat(disconnected.isConnected()).isFalse());
    }

    @ParameterizedTest(name = "shutdown with queued sends, transport={0}")
    @EnumSource(TitanSmokeTransport.class)
    void shutdown_completes_pending_sends_and_rejects_new_sends(
            TitanSmokeTransport transport,
            TitanRuntime runtime
    ) throws Exception {
        runtime.start(transport);
        String destination = "/queue/" + UUID.randomUUID();
        TitanClient producer = runtime.client();
        TitanClient consumer = runtime.client();
        LinkedBlockingQueue<String> received = new LinkedBlockingQueue<>();
        // The producer has its own connection, so wait for the server's receipt before sending.
        consumer.subscribe(destination, Map.of(RECEIPT, "subscribe-consumer"), frame ->
                received.add(new String(frame.body(), StandardCharsets.UTF_8))).get(10, TimeUnit.SECONDS);

        List<CompletableFuture<StompFrames>> sends = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            sends.add(producer.send(destination, "pending-" + i));
        }
        producer.shutdown(5, TimeUnit.SECONDS);
        CompletableFuture.allOf(sends.stream()
                .map(future -> future.handle((frame, failure) -> null))
                .toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);
        assertThat(producer.isShutdown()).isTrue();

        Buffer rejected = Buffer.direct().alloc("after-shutdown");
        assertThatThrownBy(() -> producer.send(destination, rejected).get(10, TimeUnit.SECONDS))
                .isInstanceOf(java.util.concurrent.ExecutionException.class);
        assertThat(rejected.byteBuf().refCnt()).as("rejected payload reference").isZero();

        runtime.client().send(destination, "healthy-marker").get(10, TimeUnit.SECONDS);
        await().atMost(10, TimeUnit.SECONDS).until(() -> received.contains("healthy-marker"));
    }
}
