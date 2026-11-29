package org.traffichunter.titan.bootstrap.environment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;

class ConfigurationInitializerTest {

    @Test
    void load_maps_heap_flow_control_settings() {
        String yaml = """
                titan:
                  flow-control:
                    enabled: true
                    queue:
                      enabled: true
                      max-pending-bytes: 1048576
                      resume-pending-bytes: 786432
                    heap:
                      enabled: true
                      high-watermark: 0.85
                      low-watermark: 0.65
                """;

        Settings settings = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(settings.flowControl().enabled()).isTrue();
        assertThat(settings.flowControl().queue().enabled()).isTrue();
        assertThat(settings.flowControl().queue().maxPendingBytes()).isEqualTo(1048576);
        assertThat(settings.flowControl().queue().resumePendingBytes()).isEqualTo(786432);
        assertThat(settings.flowControl().heap().enabled()).isTrue();
        assertThat(settings.flowControl().heap().highWatermark()).isEqualTo(0.85);
        assertThat(settings.flowControl().heap().lowWatermark()).isEqualTo(0.65);
    }

    @Test
    void load_uses_default_heap_thresholds_when_flow_control_heap_is_missing() {
        String yaml = """
                titan:
                  flow-control:
                    enabled: true
                """;

        Settings settings = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(settings.flowControl().enabled()).isTrue();
        assertThat(settings.flowControl().heap().enabled()).isTrue();
        assertThat(settings.flowControl().heap().highWatermark()).isEqualTo(0.90);
        assertThat(settings.flowControl().heap().lowWatermark()).isEqualTo(0.70);
        assertThat(settings.flowControl().queue().enabled()).isTrue();
        assertThat(settings.flowControl().queue().maxPendingBytes()).isEqualTo(64L * 1024 * 1024);
        assertThat(settings.flowControl().queue().resumePendingBytes()).isEqualTo(48L * 1024 * 1024);
    }

    @Test
    void load_rejects_invalid_heap_watermarks() {
        String yaml = """
                titan:
                  flow-control:
                    enabled: true
                    heap:
                      high-watermark: 0.70
                      low-watermark: 0.80
                """;

        assertThatThrownBy(() -> ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lower than high watermark");
    }

    @Test
    void load_rejects_non_positive_queue_byte_limit() {
        String yaml = """
                titan:
                  flow-control:
                    enabled: true
                    queue:
                      max-pending-bytes: 0
                """;

        assertThatThrownBy(() -> ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("greater than zero");
    }

    @Test
    void load_rejects_queue_resume_threshold_at_or_above_maximum() {
        String yaml = """
                titan:
                  flow-control:
                    enabled: true
                    queue:
                      max-pending-bytes: 1024
                      resume-pending-bytes: 1024
                """;

        assertThatThrownBy(() -> ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lower than max pending bytes");
    }

    @Test
    void load_maps_monitor_settings() {
        String yaml = """
                titan:
                  monitor:
                    enabled: true
                    host: 127.0.0.1
                    port: 8777
                    token: secret
                    thread-pool-size: 12
                  servers:
                    - name: stomp
                      protocol: stomp
                      transport: nio
                      port: 7777
                """;

        Settings settings = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(settings.monitor().enabled()).isTrue();
        assertThat(settings.monitor().host()).isEqualTo("127.0.0.1");
        assertThat(settings.monitor().port()).isEqualTo(8777);
        assertThat(settings.monitor().token()).isEqualTo("secret");
        assertThat(settings.monitor().threadPoolSize()).isEqualTo(12);
    }

    @Test
    void load_maps_monitor_otel_settings_independently_of_the_http_server() {
        String yaml = """
                titan:
                  monitor:
                    enabled: false
                    otel:
                      enabled: true
                """;

        Settings settings = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(settings.monitor().enabled()).isFalse();
        assertThat(settings.monitor().otel().enabled()).isTrue();
    }

    @Test
    void load_maps_backup_settings() {
        String yaml = """
                titan:
                  backup:
                    enabled: true
                    type: aof
                    path: ./data/backup
                    sync-policy: every
                    recovery-policy: fail-on-truncated-tail
                """;

        Settings settings = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(settings.backup().enabled()).isTrue();
        assertThat(settings.backup().type()).isEqualTo("aof");
        assertThat(settings.backup().path()).isEqualTo("./data/backup");
        assertThat(settings.backup().syncPolicy()).isEqualTo("every");
        assertThat(settings.backup().recoveryPolicy()).isEqualTo("fail-on-truncated-tail");
    }

    @Test
    void load_defaults_monitor_to_disabled_when_missing() {
        String yaml = """
                titan:
                  servers:
                    - name: stomp
                      protocol: stomp
                      transport: nio
                      port: 7777
                """;

        Settings settings = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(settings.monitor().enabled()).isFalse();
        assertThat(settings.monitor().host()).isEqualTo("127.0.0.1");
        assertThat(settings.monitor().port()).isEqualTo(7777);
        assertThat(settings.monitor().otel().enabled()).isFalse();
        assertThat(settings.backup().enabled()).isFalse();
        assertThat(settings.backup().type()).isEqualTo("aof");
        assertThat(settings.backup().syncPolicy()).isEqualTo("every_sec");
        assertThat(settings.backup().recoveryPolicy()).isEqualTo("load_truncated_tail");
        assertThat(settings.flowControl().enabled()).isFalse();
        assertThat(settings.flowControl().heap().enabled()).isTrue();
        assertThat(settings.flowControl().heap().highWatermark()).isEqualTo(0.90);
        assertThat(settings.flowControl().heap().lowWatermark()).isEqualTo(0.70);
        assertThat(settings.servers().getFirst().tls().enabled()).isFalse();
    }

    @Test
    void load_maps_tls_transport_settings() {
        String yaml = """
                titan:
                  servers:
                    - name: secure-stomp
                      protocol: stomp
                      transport: tcp
                      host: localhost
                      port: 61614
                      options:
                        reuse-address: "true"
                      transport-options:
                        receive-buffer-size: "65536"
                      tls:
                        side: server
                        client-auth: need
                        path: /etc/titan/server.p12
                        type: PKCS12
                        store-password: store-secret
                        key-password: key-secret
                        verify-hostname: false
                """;

        Settings settings = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(settings.servers()).hasSize(1);
        ServerSettings server = settings.servers().getFirst();
        assertThat(server.name()).isEqualTo("secure-stomp");
        assertThat(server.transport()).isEqualTo("tcp");
        assertThat(server.protocol()).isEqualTo("stomp");
        assertThat(server.host()).isEqualTo("localhost");
        assertThat(server.port()).isEqualTo(61614);
        assertThat(server.resolvedTransportOptions())
                .containsEntry("reuse-address", "true")
                .containsEntry("receive-buffer-size", "65536")
                .doesNotContainKeys("tls-side", "tls-path", "tls-type");
        assertThat(server.tls().enabled()).isTrue();
        assertThat(server.tls().side()).isEqualTo("server");
        assertThat(server.tls().clientAuth()).isEqualTo("need");
        assertThat(server.tls().path()).isEqualTo("/etc/titan/server.p12");
        assertThat(server.tls().type()).isEqualTo("PKCS12");
        assertThat(server.tls().storePassword()).isEqualTo("store-secret");
        assertThat(server.tls().keyPassword()).isEqualTo("key-secret");
        assertThat(server.tls().verifyHostname()).isFalse();
    }

    @Test
    void settings_builder_defaults_missing_sections() {
        Settings settings = new Settings(null, null, null);

        assertThat(settings.servers()).isEmpty();
        assertThat(settings.monitor().enabled()).isFalse();
        assertThat(settings.monitor().host()).isEqualTo("127.0.0.1");
        assertThat(settings.monitor().port()).isEqualTo(7777);
        assertThat(settings.backup().enabled()).isFalse();
        assertThat(settings.flowControl().enabled()).isFalse();
    }

    @Test
    void reject_unknown_option_keys_in_every_section() {
        String yaml = """
                titan:
                  servers:
                    - name: typo-stomp
                      protocol: stomp
                      port: 61613
                      options:
                        reuse-adress: "true"
                      transport-options:
                        reuse-address: "true"
                      protocol-options:
                        max-frame-lenght: "1024"
                        heartbeat-x: "0"
                """;

        ServerSettings server = ConfigurationInitializer.getDefault("unused")
                .load(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .servers()
                .getFirst();

        assertThatThrownBy(() -> server.checkOptionKeys(Set.of("reuse-address", "heartbeat-x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown options for server typo-stomp: [max-frame-lenght, reuse-adress]."
                        + " Known options: [heartbeat-x, reuse-address]");
        server.checkOptionKeys(Set.of("reuse-address", "reuse-adress", "heartbeat-x", "max-frame-lenght"));
    }
}
