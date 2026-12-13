package org.traffichunter.titan.bootstrap.environment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.ServerSettings.Transport;
import org.traffichunter.titan.bootstrap.Settings;
import org.yaml.snakeyaml.error.YAMLException;

class ConfigurationInitializerTest {

    @Test
    void load_maps_tcp_server_with_every_block() {
        Settings settings = load("""
                titan:
                  host: 127.0.0.1
                  port: 61614
                  worker: 4
                  tcp:
                    options:
                      reuse-address: false
                      tcp-no-delay: false
                      keep-alive: true
                      send-buffer-size: 65536
                      receive-buffer-size: 131072
                    tls:
                      path: /etc/titan/server.p12
                      type: JKS
                      store-password: store-secret
                      key-password: key-secret
                      client-auth: need
                    stomp:
                      max-frame-length: 2048
                      heartbeat-send-millis: 0
                      heartbeat-receive-millis: 5000
                      connect-timeout-millis: 3000
                      max-subscriptions-by-client: 10
                      max-message-block-size: 8
                      max-message-block-bytes: 4096
                      auth:
                        users:
                          - login: app
                            passcode: app-secret
                          - login: worker
                            passcode: worker-secret
                """);

        ServerSettings server = settings.server();
        assertThat(server.transport()).isEqualTo(Transport.TCP);
        assertThat(server.serverName()).isEqualTo("tcp");
        assertThat(server.host()).isEqualTo("127.0.0.1");
        assertThat(server.port()).isEqualTo(61614);
        assertThat(server.worker()).isEqualTo(4);
        assertThat(server.options())
                .isEqualTo(new ServerSettings.SocketSettings(false, false, true, 65536, 131072));
        assertThat(server.tls())
                .isEqualTo(new ServerSettings.TlsSettings(
                        true, "/etc/titan/server.p12", "JKS", "store-secret", "key-secret", "need"));
        assertThat(server.stomp())
                .isEqualTo(new ServerSettings.StompSettings(2048, 0, 5000, 3000, 10, 8, 4096,
                        Map.of("app", "app-secret", "worker", "worker-secret")));
    }

    @Test
    void load_maps_websocket_server_with_path() {
        Settings settings = load("""
                titan:
                  port: 8080
                  websocket:
                    path: /stomp
                    stomp:
                      heartbeat-send-millis: 0
                """);

        ServerSettings server = settings.server();
        assertThat(server.transport()).isEqualTo(Transport.WEBSOCKET);
        assertThat(server.serverName()).isEqualTo("websocket");
        assertThat(server.path()).isEqualTo("/stomp");
        assertThat(server.stomp().heartbeatSendMillis()).isZero();
        assertThat(server.stomp().heartbeatReceiveMillis()).isEqualTo(1000);
    }

    @Test
    void load_uses_defaults_for_omitted_settings() {
        Settings settings = load("""
                titan:
                  port: 61613
                  tcp:
                """);

        ServerSettings server = settings.server();
        assertThat(server.host()).isEqualTo("0.0.0.0");
        assertThat(server.worker()).isEqualTo(Runtime.getRuntime().availableProcessors() * 2);
        assertThat(server.path()).isEqualTo("/");
        assertThat(server.options()).isEqualTo(ServerSettings.SocketSettings.defaults());
        assertThat(server.tls().enabled()).isFalse();
        assertThat(server.stomp()).isEqualTo(ServerSettings.StompSettings.defaults());
        assertThat(settings.monitor()).isEqualTo(Settings.MonitorSettings.disabled());
        assertThat(settings.flowControl()).isEqualTo(Settings.FlowControlSettings.disabled());
        assertThat(settings.flowControl().queue().enabled()).isFalse();
        assertThat(settings.flowControl().heap().enabled()).isFalse();
    }

    @Test
    void load_treats_zero_worker_as_twice_the_cores() {
        Settings settings = load("""
                titan:
                  port: 61613
                  worker: 0
                  tcp:
                """);

        assertThat(settings.server().worker()).isEqualTo(Runtime.getRuntime().availableProcessors() * 2);
    }

    @Test
    void load_rejects_negative_worker() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  worker: -1
                  tcp:
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("worker must be zero or greater");
    }

    @Test
    void load_rejects_auth_without_users() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                    stomp:
                      auth:
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("stomp.auth.users must list at least one user");
    }

    @Test
    void load_rejects_auth_user_without_passcode() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                    stomp:
                      auth:
                        users:
                          - login: app
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("stomp.auth.users needs a login and a passcode for every user");
    }

    @Test
    void load_rejects_auth_login_listed_twice() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                    stomp:
                      auth:
                        users:
                          - login: app
                            passcode: first
                          - login: app
                            passcode: second
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("stomp.auth.users lists login app twice");
    }

    @Test
    void load_rejects_both_transports() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                  websocket:
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Set either titan.tcp or titan.websocket, not both");
    }

    @Test
    void load_rejects_missing_transport() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Set titan.tcp or titan.websocket");
    }

    @Test
    void load_rejects_missing_port() {
        assertThatThrownBy(() -> load("""
                titan:
                  tcp:
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("port must be in range 1..65535");
    }

    @Test
    void load_rejects_unknown_key() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                    stomp:
                      max-frame-lenght: 1024
                """))
                .isInstanceOf(YAMLException.class)
                .hasMessageContaining("maxFrameLenght");
    }

    @Test
    void load_rejects_websocket_path_under_tcp() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                    path: /stomp
                """))
                .isInstanceOf(YAMLException.class)
                .hasMessageContaining("path");
    }

    @Test
    void load_rejects_tls_without_path() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61614
                  tcp:
                    tls:
                      store-password: secret
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("tls.path is required");
    }

    @Test
    void load_rejects_message_block_size_out_of_range() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                    stomp:
                      max-message-block-size: 65
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("max-message-block-size must be between 1 and 64");
    }

    @Test
    void load_maps_monitor_settings() {
        Settings settings = load("""
                titan:
                  port: 61613
                  tcp:
                  monitor:
                    enabled: true
                    host: 0.0.0.0
                    port: 8777
                    token: secret
                    thread-pool-size: 12
                """);

        assertThat(settings.monitor())
                .isEqualTo(new Settings.MonitorSettings(true, "0.0.0.0", 8777, "secret", 12));
    }

    @Test
    void load_maps_monitor_tls_settings() {
        Settings settings = load("""
                titan:
                  port: 61613
                  tcp:
                  monitor:
                    enabled: true
                    tls:
                      path: /etc/titan/monitor.p12
                      store-password: store-secret
                      key-password: key-secret
                """);

        assertThat(settings.monitor().tls())
                .isEqualTo(new ServerSettings.TlsSettings(
                        true, "/etc/titan/monitor.p12", "PKCS12", "store-secret", "key-secret", "none"));
        assertThat(settings.server().tls().enabled()).isFalse();
    }

    @Test
    void load_maps_monitor_otel_settings_independently_of_the_http_server() {
        Settings settings = load("""
                titan:
                  port: 61613
                  tcp:
                  monitor:
                    enabled: false
                    otel:
                      enabled: true
                """);

        assertThat(settings.monitor().enabled()).isFalse();
        assertThat(settings.monitor().otel().enabled()).isTrue();
    }

    @Test
    void load_maps_flow_control_settings() {
        Settings settings = load("""
                titan:
                  port: 61613
                  tcp:
                  flow-control:
                    queue:
                      enabled: true
                      max-pending-bytes: 1048576
                      resume-pending-bytes: 786432
                    heap:
                      enabled: true
                      high-watermark: 0.85
                      low-watermark: 0.65
                """);

        assertThat(settings.flowControl().queue())
                .isEqualTo(new Settings.QueueFlowControlSettings(true, 1048576, 786432));
        assertThat(settings.flowControl().heap())
                .isEqualTo(new Settings.HeapFlowControlSettings(true, 0.85, 0.65));
    }

    @Test
    void load_turns_on_one_flow_control_without_the_other() {
        Settings settings = load("""
                titan:
                  port: 61613
                  tcp:
                  flow-control:
                    queue:
                      enabled: true
                """);

        assertThat(settings.flowControl().queue().enabled()).isTrue();
        assertThat(settings.flowControl().queue().maxPendingBytes()).isEqualTo(64L * 1024 * 1024);
        assertThat(settings.flowControl().heap().enabled()).isFalse();
    }

    @Test
    void load_rejects_invalid_heap_watermarks() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                  flow-control:
                    heap:
                      high-watermark: 0.70
                      low-watermark: 0.80
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lower than high watermark");
    }

    @Test
    void load_rejects_queue_resume_threshold_at_or_above_maximum() {
        assertThatThrownBy(() -> load("""
                titan:
                  port: 61613
                  tcp:
                  flow-control:
                    queue:
                      max-pending-bytes: 1024
                      resume-pending-bytes: 1024
                """))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lower than max pending bytes");
    }

    @ParameterizedTest
    @CsvSource({
            "0, 16384, max-message-block-size",
            "65, 16384, max-message-block-size",
            "1, 0, max-message-block-bytes",
            "1, 32769, max-message-block-bytes"
    })
    void stomp_settings_reject_a_message_block_option_out_of_range(int size, int bytes, String option) {
        assertThatThrownBy(() -> new ServerSettings.StompSettings(1024, 0, 0, 0, 1, size, bytes, Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(option);
    }

    private static Settings load(String yaml) {
        return ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}
