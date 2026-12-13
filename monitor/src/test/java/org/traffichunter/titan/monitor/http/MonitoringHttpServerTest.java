package org.traffichunter.titan.monitor.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.message.Message;
import org.traffichunter.titan.core.net.JdkTlsContext;
import org.traffichunter.titan.core.net.TlsOptions;
import org.traffichunter.titan.core.net.TlsSide;
import org.traffichunter.titan.dispatch.*;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.DestinationGroups;
import org.traffichunter.titan.monitor.MonitoringSnapshotService;

class MonitoringHttpServerTest {

    @Test
    void exposes_health_and_snapshot_endpoints() throws Exception {
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .build();
        Thread thread = new Thread(server::start, "monitor-http-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> health = client.send(
                        request(port, MonitoringHttpServer.HEALTH_PATH),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(health.statusCode()).isEqualTo(200);
            });

            HttpResponse<String> snapshot = client.send(
                    request(port, MonitoringHttpServer.SNAPSHOT_PATH),
                    HttpResponse.BodyHandlers.ofString()
            );

            assertThat(snapshot.statusCode()).isEqualTo(200);
            assertThat(snapshot.body()).contains("\"server\"", "\"jvm\"", "\"channelWrites\"", "\"queues\"");
        } finally {
            server.close();
        }
    }

    @Test
    void serves_https_with_the_configured_key_store() throws Exception {
        Path keyStore = Path.of(MonitoringHttpServerTest.class.getResource("/tls/titan-test.p12").toURI());
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .tls(TlsOptions.builder()
                        .side(TlsSide.SERVER)
                        .keyStore(keyStore, "PKCS12", "changeit", "changeit")
                        .build())
                .build();
        Thread thread = new Thread(server::start, "monitor-https-test");
        thread.setDaemon(true);
        thread.start();

        try {
            SSLContext trust = new JdkTlsContext(TlsOptions.builder()
                    .side(TlsSide.CLIENT)
                    .keyStore(keyStore, "PKCS12", "changeit", "changeit")
                    .build()).sslContext();
            HttpClient client = HttpClient.newBuilder().sslContext(trust).build();
            HttpRequest health = HttpRequest.newBuilder(
                    URI.create("https://localhost:" + port + "/titan" + MonitoringHttpServer.HEALTH_PATH)).build();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> response = client.send(health, HttpResponse.BodyHandlers.ofString());
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.sslSession()).isPresent();
            });
        } finally {
            server.close();
        }
    }

    @Test
    void rejects_snapshot_without_configured_token() throws Exception {
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-auth-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> health = client.send(
                        request(port, MonitoringHttpServer.HEALTH_PATH),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(health.statusCode()).isEqualTo(401);
            });
        } finally {
            server.close();
        }
    }

    @Test
    void allows_snapshot_with_configured_bearer_token() throws Exception {
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-auth-success-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> snapshot = client.send(
                        request(port, MonitoringHttpServer.SNAPSHOT_PATH, "secret"),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(snapshot.statusCode()).isEqualTo(200);
                assertThat(snapshot.body()).contains("\"server\"", "\"jvm\"", "\"queues\"");
            });
        } finally {
            server.close();
        }
    }

    @Test
    void exposes_metrics_for_a_prometheus_scrape_with_the_bearer_token() throws Exception {
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-metrics-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> rejected = client.send(
                        request(port, MonitoringHttpServer.METRICS_PATH),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(rejected.statusCode()).isEqualTo(401);
            });

            HttpResponse<String> metrics = client.send(
                    request(port, MonitoringHttpServer.METRICS_PATH, "secret"),
                    HttpResponse.BodyHandlers.ofString()
            );

            assertThat(metrics.statusCode()).isEqualTo(200);
            // Prometheus 3 fails a scrape whose Content-Type it cannot read.
            assertThat(metrics.headers().firstValue("Content-Type"))
                    .hasValue("text/plain; version=0.0.4; charset=utf-8");
            assertThat(metrics.body()).contains("# TYPE titan_message_received_total counter");
        } finally {
            server.close();
        }
    }

    @Test
    void rejects_queue_mutation_when_token_is_not_configured() throws Exception {
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-no-token-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> response = client.send(
                        postQueue(port, "/queue/no-token", null),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(response.statusCode()).isEqualTo(403);
            });
        } finally {
            server.close();
        }
    }

    @Test
    void rejects_queue_mutation_without_bearer_token() throws Exception {
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-auth-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> response = client.send(
                        postQueue(port, "/queue/missing-token", null),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(response.statusCode()).isEqualTo(401);
            });
        } finally {
            server.close();
        }
    }

    @Test
    void creates_and_deletes_queue_with_configured_bearer_token() throws Exception {
        DispatcherQueueManagers.register("test", new TestQueueManager());
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-success-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> created = client.send(
                        postQueue(port, "/queue/orders", "secret"),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(created.statusCode()).isEqualTo(200);
                assertThat(created.body()).contains("/queue/orders");
            });

            HttpResponse<String> deleted = client.send(
                    deleteQueue(port, "/queue/orders", false, "secret"),
                    HttpResponse.BodyHandlers.ofString()
            );

            assertThat(deleted.statusCode()).isEqualTo(200);
            assertThat(deleted.body()).contains("deleted");
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    @Test
    void rejects_non_empty_queue_delete_until_force_is_used() throws Exception {
        TestQueueManager manager = new TestQueueManager();
        DispatcherQueue queue = manager.createQueue(DestinationGroups.DEFAULT, Destination.create("/queue/non-empty"), 10);
        queue.enqueue(Message.builder()
                .destination(Destination.create("/queue/non-empty"))
                .createdAt(java.time.Instant.now())
                .producerId("test")
                .body("test".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .build());
        DispatcherQueueManagers.register("test", manager);

        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-conflict-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> conflict = client.send(
                        deleteQueue(port, "/queue/non-empty", false, "secret"),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(conflict.statusCode()).isEqualTo(409);
            });

            HttpResponse<String> deleted = client.send(
                    deleteQueue(port, "/queue/non-empty", true, "secret"),
                    HttpResponse.BodyHandlers.ofString()
            );

            assertThat(deleted.statusCode()).isEqualTo(200);
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    @Test
    void returns_not_found_when_deleting_missing_queue() throws Exception {
        DispatcherQueueManagers.register("test", new TestQueueManager());

        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-missing-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> missing = client.send(
                        deleteQueue(port, "/queue/missing", false, "secret"),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(missing.statusCode()).isEqualTo(404);
            });
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    @Test
    void applies_pause_resume_and_purge_actions() throws Exception {
        TestQueueManager manager = new TestQueueManager();
        DispatcherQueue queue = manager.createQueue(DestinationGroups.DEFAULT, Destination.create("/queue/actions"), 1024);
        queue.enqueue(Message.builder()
                .destination(Destination.create("/queue/actions"))
                .createdAt(Instant.now())
                .producerId("test")
                .body("test".getBytes(StandardCharsets.UTF_8))
                .build());
        DispatcherQueueManagers.register("test", manager);
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-action-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> paused = client.send(
                        actionQueue(port, "/queue/actions", "pause", "secret"),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(paused.statusCode()).isEqualTo(200);
                assertThat(paused.body()).contains("pause", "/queue/actions");
            });
            assertThat(queue.isPaused()).isTrue();

            HttpResponse<String> resumed = client.send(
                    actionQueue(port, "/queue/actions", "resume", "secret"),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertThat(resumed.statusCode()).isEqualTo(200);
            assertThat(queue.isPaused()).isFalse();

            HttpResponse<String> purged = client.send(
                    actionQueue(port, "/queue/actions", "purge", "secret"),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertThat(purged.statusCode()).isEqualTo(200);

            // Purge keeps the queue itself, so it still reports a snapshot with no messages.
            assertThat(queue.size()).isZero();
            assertThat(queue.getPendingBytes()).isZero();
            HttpResponse<String> queues = client.send(
                    request(port, MonitoringHttpServer.QUEUES_PATH, "secret"),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertThat(queues.statusCode()).isEqualTo(200);
            assertThat(queues.body()).contains("/queue/actions");
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    @Test
    void rejects_unsupported_queue_action() throws Exception {
        DispatcherQueueManagers.register("test", new TestQueueManager());
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-bad-action-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> response = client.send(
                        actionQueue(port, "/queue/bad-action", "explode", "secret"),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(response.statusCode()).isEqualTo(400);
            });
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    @Test
    void returns_not_found_for_action_on_unknown_queue() throws Exception {
        DispatcherQueueManagers.register("test", new TestQueueManager());
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-action-missing-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> response = client.send(
                        actionQueue(port, "/queue/missing-action", "pause", "secret"),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(response.statusCode()).isEqualTo(404);
            });
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    @Test
    void rejects_queue_action_when_token_is_not_configured() throws Exception {
        DispatcherQueueManagers.register("test", new TestQueueManager());
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-action-no-token-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> response = client.send(
                        actionQueue(port, "/queue/action-no-token", "pause", null),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(response.statusCode()).isEqualTo(403);
            });
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    @Test
    void rejects_queue_action_with_wrong_token() throws Exception {
        DispatcherQueueManagers.register("test", new TestQueueManager());
        int port = availablePort();
        MonitoringHttpServer server = MonitoringHttpServer.builder(new MonitoringSnapshotService("test"))
                .host("127.0.0.1")
                .port(port)
                .token("secret")
                .build();
        Thread thread = new Thread(server::start, "monitor-http-queue-action-bad-token-test");
        thread.setDaemon(true);
        thread.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                HttpResponse<String> missing = client.send(
                        actionQueue(port, "/queue/action-bad-token", "pause", null),
                        HttpResponse.BodyHandlers.ofString()
                );
                assertThat(missing.statusCode()).isEqualTo(401);
            });

            HttpResponse<String> wrong = client.send(
                    actionQueue(port, "/queue/action-bad-token", "pause", "nope"),
                    HttpResponse.BodyHandlers.ofString()
            );
            assertThat(wrong.statusCode()).isEqualTo(401);
        } finally {
            DispatcherQueueManagers.unregister("test");
            server.close();
        }
    }

    private static HttpRequest request(int port, String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/titan" + path)).GET().build();
    }

    private static HttpRequest request(int port, String path, String token) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/titan" + path))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
    }

    private static HttpRequest postQueue(int port, String destination, String token) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(queueUri(port, destination, false))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder.build();
    }

    private static HttpRequest deleteQueue(int port, String destination, boolean force, String token) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(queueUri(port, destination, force))
                .DELETE();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder.build();
    }

    private static HttpRequest actionQueue(int port, String destination, String action, String token) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(actionUri(port, destination, action))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder.build();
    }

    private static URI actionUri(int port, String destination, String action) {
        String encoded = URLEncoder.encode(destination, StandardCharsets.UTF_8);
        return URI.create("http://127.0.0.1:" + port + "/titan"
                + MonitoringHttpServer.QUEUES_PATH
                + "?destination=" + encoded
                + "&action=" + URLEncoder.encode(action, StandardCharsets.UTF_8));
    }

    private static URI queueUri(int port, String destination, boolean force) {
        String encoded = URLEncoder.encode(destination, StandardCharsets.UTF_8);
        return URI.create("http://127.0.0.1:" + port + "/titan"
                + MonitoringHttpServer.QUEUES_PATH
                + "?destination=" + encoded
                + "&maxPendingBytes=10"
                + "&force=" + force);
    }

    private static int availablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
