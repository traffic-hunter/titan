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

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.traffichunter.titan.client.TitanClient;
import org.traffichunter.titan.core.net.TlsOptions;
import org.traffichunter.titan.core.net.TlsSide;
import org.traffichunter.titan.core.resilience.retry.RetryPolicy;
import org.traffichunter.titan.core.transport.stomp.option.StompSessionOption;

/**
 * Controls the packaged Titan server used by one smoke test.
 *
 * <p>The server runs in its own JVM, so startup, configuration loading, SPI wiring, shutdown
 * hooks, and the assembled distribution are exercised together.</p>
 *
 * @author yun
 */
final class TitanRuntime implements AutoCloseable {

    private static final String HOST = "127.0.0.1";
    private static final String CONFIGURATION_RESOURCE = "/titan-smoke.yml";
    private static final Duration START_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);
    private static final String KEY_STORE_PASSWORD = "changeit";

    private final List<TitanClient> clients = new ArrayList<>();
    private final Map<String, String> environment = new HashMap<>();
    private final Path directory;
    private final Path configuration;
    private final Path log;
    private final Path keyStore;
    private String keyStoreResource = "/tls/titan-test.p12";
    private String monitorSection = "";
    private Process process;
    private TitanSmokeTransport transport;
    private int maxFrameLength;
    private int port;

    TitanRuntime() {
        try {
            directory = Files.createTempDirectory("titan-smoke-");
            configuration = directory.resolve("titan-env.yml");
            log = directory.resolve("titan.log");
            keyStore = directory.resolve("titan.p12");
        } catch (IOException error) {
            throw new IllegalStateException("Failed to create Titan smoke directory", error);
        }
    }

    void start(TitanSmokeTransport transport) throws Exception {
        start(transport, 1_048_576);
    }

    void start(TitanSmokeTransport transport, int maxFrameLength) throws Exception {
        launch(transport, maxFrameLength);
        awaitReady();
    }

    /**
     * Starts the server on {@code port}, which the caller keeps busy, and returns the
     * process exit status. Fails if the process is still running after {@code timeout}.
     */
    int startOnBusyPort(TitanSmokeTransport transport, int port, Duration timeout) throws Exception {
        this.port = port;
        launch(transport, 1_048_576);
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            throw new IllegalStateException("Titan process kept running after a failed startup:\n" + logs());
        }
        return process.exitValue();
    }

    private void launch(TitanSmokeTransport transport, int maxFrameLength) throws Exception {
        if (isRunning()) {
            throw new IllegalStateException("Titan server is already running");
        }
        this.transport = transport;
        this.maxFrameLength = maxFrameLength;
        if (port == 0) {
            port = availablePort();
        }

        if (transport.isTls()) {
            copyKeyStore();
        }
        Files.writeString(configuration, configuration(transport, maxFrameLength));
        Path jar = Path.of(System.getProperty("titan.smoke.jar", ""));
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("Packaged Titan server not found: " + jar);
        }

        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        ProcessBuilder builder = new ProcessBuilder(
                java.toString(),
                "-Dtitan.environment.path=" + configuration,
                "-Dtitan.banner.mode=off",
                "-jar",
                jar.toString()
        ).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
        builder.environment().putAll(environment);
        process = builder.start();
    }

    void restart() throws Exception {
        if (transport == null) {
            throw new IllegalStateException("Titan server has not been configured");
        }
        stop();
        start(transport, maxFrameLength);
    }

    /** Serves the monitor HTTP API on {@code httpPort}. Call before {@link #start}. */
    void monitor(int httpPort) {
        monitorSection = """
                  monitor:
                    enabled: true
                    host: %s
                    port: %d
                """.formatted(HOST, httpPort);
    }

    /**
     * Serves the monitor HTTP API on {@code httpPort} and exports metrics over OTLP to
     * {@code otlpEndpoint} every 200 ms. Call before {@link #start}.
     */
    void monitor(int httpPort, String otlpEndpoint) {
        monitorSection = """
                  monitor:
                    enabled: true
                    host: %s
                    port: %d
                    otel:
                      enabled: true
                """.formatted(HOST, httpPort);
        environment.put("OTEL_EXPORTER_OTLP_ENDPOINT", otlpEndpoint);
        environment.put("OTEL_METRIC_EXPORT_INTERVAL", "200");
    }

    /** Uses another key store resource for TLS transports. Call before {@link #start}. */
    void keyStoreResource(String resource) {
        keyStoreResource = resource;
    }

    TitanClient client() throws Exception {
        TitanClient client = startClient(clientBuilder()
                .reconnect(RetryPolicy.fixed(RetryPolicy.UNLIMITED_ATTEMPTS, Duration.ofMillis(100))));
        client.connect().get(10, TimeUnit.SECONDS);
        return client;
    }

    /** Builder for the running server's transport. TLS transports verify the host name. */
    TitanClient.Builder clientBuilder() {
        if (!isRunning()) {
            throw new IllegalStateException("Titan server is not running");
        }

        TitanClient.Builder builder = TitanClient.builder()
                .host(HOST)
                .port(port)
                .worker(1)
                .connectTimeout(Duration.ofSeconds(5))
                .session(StompSessionOption.builder().heartbeatX(0L).heartbeatY(0L).build());
        if (transport.isWebSocket()) {
            builder.webSocket("/");
        }
        if (transport.isTls()) {
            builder.tls(clientTls(true));
        }
        return builder;
    }

    TlsOptions clientTls(boolean verifyHostname) {
        return TlsOptions.builder()
                .side(TlsSide.CLIENT)
                .keyStore(keyStore, "PKCS12", KEY_STORE_PASSWORD, KEY_STORE_PASSWORD)
                .verifyHostname(verifyHostname)
                .build();
    }

    /** Starts a client that is shut down with this runtime, without connecting it. */
    TitanClient startClient(TitanClient.Builder builder) {
        TitanClient client = builder.build();
        clients.add(client);
        client.start();
        return client;
    }

    int port() {
        return port;
    }

    boolean isRunning() {
        return process != null && process.isAlive();
    }

    boolean stop() throws InterruptedException {
        Process current = process;
        if (current == null || !current.isAlive()) {
            process = null;
            return true;
        }

        current.destroy();
        boolean stopped = current.waitFor(STOP_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        if (!stopped) {
            current.destroyForcibly();
            stopped = current.waitFor(STOP_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        }
        process = null;
        return stopped;
    }

    String logs() {
        try {
            return Files.exists(log) ? Files.readString(log) : "Titan process did not produce a log.";
        } catch (IOException error) {
            return "Failed to read Titan process log: " + error.getMessage();
        }
    }

    @Override
    public void close() throws Exception {
        Exception failure = null;
        for (TitanClient client : clients) {
            try {
                client.shutdown(5, TimeUnit.SECONDS);
            } catch (Exception error) {
                failure = append(failure, error);
            }
        }
        clients.clear();

        try {
            if (!stop()) {
                failure = append(failure, new IllegalStateException("Titan process did not terminate"));
            }
        } catch (Exception error) {
            failure = append(failure, error);
        }

        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (Exception error) {
            failure = append(failure, error);
        }

        if (failure != null) {
            throw failure;
        }
    }

    private void awaitReady() throws Exception {
        long deadline = System.nanoTime() + START_TIMEOUT.toNanos();
        IOException connectionFailure = null;
        while (System.nanoTime() < deadline) {
            Process current = process;
            if (current == null || !current.isAlive()) {
                throw new IllegalStateException("Titan process exited during startup:\n" + logs());
            }
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(HOST, port), 200);
                return;
            } catch (IOException error) {
                connectionFailure = error;
                Thread.sleep(50);
            }
        }
        throw new IllegalStateException("Titan server did not listen within " + START_TIMEOUT + ":\n" + logs(),
                connectionFailure);
    }

    private String configuration(TitanSmokeTransport transport, int maxFrameLength) throws IOException {
        String template;
        try (var input = TitanRuntime.class.getResourceAsStream(CONFIGURATION_RESOURCE)) {
            if (input == null) {
                throw new IOException("Smoke configuration resource not found: " + CONFIGURATION_RESOURCE);
            }
            template = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        return template
                .replace("${transport}", transport.setting())
                .replace("${path}", transport.isWebSocket() ? "    path: /\n" : "")
                .replace("${host}", HOST)
                .replace("${port}", Integer.toString(port))
                .replace("${maxFrameLength}", Integer.toString(maxFrameLength))
                .replace("${monitor}", monitorSection)
                .replace("${tls}", transport.isTls() ? tlsSection() : "");
    }

    private String tlsSection() {
        return """
                    tls:
                      path: "%s"
                      store-password: "%s"
                      key-password: "%s"
                """.formatted(keyStore, KEY_STORE_PASSWORD, KEY_STORE_PASSWORD);
    }

    private void copyKeyStore() throws IOException {
        try (var input = TitanRuntime.class.getResourceAsStream(keyStoreResource)) {
            if (input == null) {
                throw new IOException("Key store resource not found: " + keyStoreResource);
            }
            Files.copy(input, keyStore, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static int availablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static Exception append(Exception failure, Exception error) {
        if (failure == null) {
            return error;
        }
        failure.addSuppressed(error);
        return failure;
    }
}
