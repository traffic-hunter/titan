package org.traffichunter.titan.monitor.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricCollectors;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.MetricDefinition.Kind;
import org.traffichunter.titan.monitor.model.MeterValues;

/**
 * @author yun
 */
class PrometheusTextTest {

    @Test
    void write_counters_and_gauges_with_prometheus_names() {
        PrometheusText text = new PrometheusText(List.of(collector(
                Map.of("refused.full", 3L, "refused.paused", 0L, "connections", 128L, "pending.bytes", 2048L,
                        "pending.tasks", 7L, "busy", 1500L),
                definition("titan.message.refused", Kind.COUNTER, "{message}", "Messages refused",
                        Map.of("reason", "full"), "refused.full"),
                definition("titan.message.refused", Kind.COUNTER, "{message}", "Messages refused",
                        Map.of("reason", "paused"), "refused.paused"),
                definition("titan.connection.count", Kind.UP_DOWN_COUNTER, "{connection}", "Open connections",
                        Map.of(), "connections"),
                definition("titan.queue.pending.bytes", Kind.UP_DOWN_COUNTER, "By", "Payload bytes waiting",
                        Map.of(), "pending.bytes"),
                definition("titan.eventloop.pending.tasks.max", Kind.GAUGE, "{task}", "Longest queue",
                        Map.of("type", "secondary"), "pending.tasks"),
                definition("titan.eventloop.busy.time", Kind.COUNTER, "ns", "Busy time",
                        Map.of("type", "secondary"), "busy")
        )));

        assertThat(text.write()).isEqualTo("""
                # HELP titan_message_refused_total Messages refused
                # TYPE titan_message_refused_total counter
                titan_message_refused_total{reason="full"} 3
                titan_message_refused_total{reason="paused"} 0
                # HELP titan_connection_count Open connections
                # TYPE titan_connection_count gauge
                titan_connection_count 128
                # HELP titan_queue_pending_bytes Payload bytes waiting
                # TYPE titan_queue_pending_bytes gauge
                titan_queue_pending_bytes 2048
                # HELP titan_eventloop_pending_tasks_max Longest queue
                # TYPE titan_eventloop_pending_tasks_max gauge
                titan_eventloop_pending_tasks_max{type="secondary"} 7
                # HELP titan_eventloop_busy_time_nanoseconds_total Busy time
                # TYPE titan_eventloop_busy_time_nanoseconds_total counter
                titan_eventloop_busy_time_nanoseconds_total{type="secondary"} 1500
                """);
    }

    @Test
    void escape_help_text_and_label_values() {
        PrometheusText text = new PrometheusText(List.of(collector(
                Map.of("value", 1L),
                definition("titan.test.escaped", Kind.GAUGE, "", "Back\\slash\nand newline",
                        Map.of("queue.name", "a\"b\\c\nd"), "value")
        )));

        assertThat(text.write()).isEqualTo("""
                # HELP titan_test_escaped Back\\\\slash\\nand newline
                # TYPE titan_test_escaped gauge
                titan_test_escaped{queue_name="a\\"b\\\\c\\nd"} 1
                """);
    }

    @Test
    void reject_a_unit_without_a_prometheus_name() {
        List<MetricCollector<?>> collectors = List.of(collector(
                Map.of("value", 1L),
                definition("titan.test.duration", Kind.COUNTER, "s", "Seconds", Map.of(), "value")));

        assertThatThrownBy(() -> new PrometheusText(collectors))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("titan.test.duration");
    }

    @Test
    void reject_one_name_with_two_kinds() {
        List<MetricCollector<?>> collectors = List.of(collector(
                Map.of("value", 1L),
                definition("titan.test.mixed", Kind.COUNTER, "{message}", "", Map.of("a", "1"), "value"),
                definition("titan.test.mixed", Kind.GAUGE, "{message}", "", Map.of("a", "2"), "value")));

        assertThatThrownBy(() -> new PrometheusText(collectors))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("titan.test.mixed");
    }

    @Test
    void the_default_collectors_have_prometheus_names() {
        String body = new PrometheusText(MetricCollectors.defaults()).write();

        assertThat(body).contains(
                "# TYPE titan_message_received_total counter\n",
                "# TYPE titan_connection_count gauge\n",
                "# TYPE titan_channel_write_pending_bytes gauge\n",
                "# TYPE titan_queue_pending_bytes gauge\n",
                "titan_message_refused_total{reason=\"full\"} ");
        assertThat(body.lines().filter(line -> !line.startsWith("#")))
                .isNotEmpty()
                .allMatch(line -> line.matches("[a-zA-Z_:][a-zA-Z0-9_:]*(\\{[a-zA-Z_][a-zA-Z0-9_]*=\"[^\"]*\"(,[a-zA-Z_][a-zA-Z0-9_]*=\"[^\"]*\")*})? -?\\d+"));
    }

    private static MetricCollector<MeterValues> collector(
            Map<String, Long> values,
            MetricDefinition<MeterValues>... definitions
    ) {
        return new MetricCollector<>() {
            @Override
            public MeterValues collect() {
                return new MeterValues(values);
            }

            @Override
            public List<MetricDefinition<MeterValues>> metrics() {
                return List.of(definitions);
            }
        };
    }

    private static MetricDefinition<MeterValues> definition(
            String name,
            Kind kind,
            String unit,
            String description,
            Map<String, String> attributes,
            String valueId
    ) {
        return new MetricDefinition<>(name, kind, unit, description, attributes, values -> values.value(valueId));
    }
}
