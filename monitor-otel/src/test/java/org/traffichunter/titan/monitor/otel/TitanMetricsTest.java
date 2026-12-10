package org.traffichunter.titan.monitor.otel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.LongPointData;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.util.management.ChannelWriteBufferResource;
import org.traffichunter.titan.core.util.management.QueueResource;
import org.traffichunter.titan.monitor.jmx.JmxChannelWriteBufferCollector;
import org.traffichunter.titan.monitor.jmx.JmxConnectionCollector;
import org.traffichunter.titan.monitor.jmx.JmxDispatchCollector;
import org.traffichunter.titan.monitor.jmx.JmxStompCollector;
import org.traffichunter.titan.monitor.jmx.JmxSlowConsumerCollector;
import org.traffichunter.titan.monitor.jmx.JmxDispatcherQueueCollector;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.jmx.JmxCpuMbeanCollector;
import org.traffichunter.titan.monitor.model.ConnectionMetricModel;
import org.traffichunter.titan.monitor.model.DispatchMetricModel;
import org.traffichunter.titan.monitor.model.StompMetricModel;
import org.traffichunter.titan.monitor.model.SlowConsumerMetricModel;

class TitanMetricsTest {

    private final InMemoryMetricReader reader = InMemoryMetricReader.create();
    private final SdkMeterProvider meterProvider = SdkMeterProvider.builder()
            .registerMetricReader(reader)
            .build();

    @AfterEach
    void close() {
        meterProvider.close();
    }

    @Test
    void records_process_wide_totals_from_monitor_collectors() {
        TitanMetrics.register(
                meterProvider.get(TitanMetrics.SCOPE),
                List.of(
                        new JmxChannelWriteBufferCollector(() -> new ChannelWriteBufferResource(3, 4096, 1)),
                        new JmxSlowConsumerCollector(() -> 7L),
                        new JmxDispatcherQueueCollector(() -> List.of(
                                new QueueResource("/queue/a", 2, 100, 1024, 512, false),
                                new QueueResource("orders", "/queue/b", 5, 300, 1024, 512, true)
                        )),
                        new JmxConnectionCollector(() -> new ConnectionMetricModel(4, 10, 6, 3, 8))
                )
        );

        assertThat(values(reader.collectAllMetrics())).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("titan.channel.write.buffer.count", 3L),
                Map.entry("titan.channel.write.pending.bytes", 4096L),
                Map.entry("titan.channel.write.non_writable.count", 1L),
                Map.entry("titan.delivery.skipped", 7L),
                Map.entry("titan.queue.count", 2L),
                Map.entry("titan.queue.paused.count", 1L),
                Map.entry("titan.queue.pending.messages", 7L),
                Map.entry("titan.queue.pending.bytes", 400L),
                Map.entry("titan.connection.count", 4L),
                Map.entry("titan.connection.accepted", 10L),
                Map.entry("titan.connection.closed", 6L),
                Map.entry("titan.session.count", 3L),
                Map.entry("titan.subscription.count", 8L)
        ));
    }

    @Test
    void skips_the_whole_cycle_when_a_collector_fails() {
        TitanMetrics.register(
                meterProvider.get(TitanMetrics.SCOPE),
                List.of(
                        new JmxChannelWriteBufferCollector(() -> new ChannelWriteBufferResource(3, 4096, 1)),
                        new JmxSlowConsumerCollector(() -> 7L),
                        new JmxDispatcherQueueCollector(() -> {
                            throw new IllegalStateException("queue MBean unavailable");
                        }),
                        new JmxConnectionCollector(() -> ConnectionMetricModel.EMPTY)
                )
        );

        assertThat(reader.collectAllMetrics()).isEmpty();
    }

    @Test
    void collectors_without_metrics_are_never_read() {
        TitanMetrics.register(
                meterProvider.get(TitanMetrics.SCOPE),
                List.of(
                        new JmxCpuMbeanCollector(() -> {
                            throw new IllegalStateException("CPU is not exported");
                        }),
                        new JmxSlowConsumerCollector(() -> 7L)
                )
        );

        assertThat(values(reader.collectAllMetrics())).containsExactly(Map.entry("titan.delivery.skipped", 7L));
    }

    @Test
    void records_dispatch_counts_with_a_reason_for_refusals_and_export_failures() {
        TitanMetrics.register(
                meterProvider.get(TitanMetrics.SCOPE),
                List.of(new JmxDispatchCollector(() -> new DispatchMetricModel(20, 1, 2, 3, 4, 5, 19, 1, 38, 6, 7)))
        );

        Map<String, MetricData> metrics = reader.collectAllMetrics().stream()
                .collect(Collectors.toMap(MetricData::getName, metric -> metric));
        assertThat(values(List.of(
                metrics.get("titan.message.received"),
                metrics.get("titan.message.dispatched"),
                metrics.get("titan.message.dropped"),
                metrics.get("titan.delivery.attempted")
        ))).containsExactlyInAnyOrderEntriesOf(Map.of(
                "titan.message.received", 20L,
                "titan.message.dispatched", 19L,
                "titan.message.dropped", 1L,
                "titan.delivery.attempted", 38L
        ));
        assertThat(metrics.get("titan.message.refused").getLongSumData().getPoints())
                .extracting(point -> point.getAttributes().get(AttributeKey.stringKey("reason")), LongPointData::getValue)
                .containsExactlyInAnyOrder(tuple("full", 1L), tuple("paused", 2L), tuple("too_large", 3L),
                        tuple("closed", 4L), tuple("flow_control", 5L));
        assertThat(metrics.get("titan.export.failed").getLongSumData().getPoints())
                .extracting(point -> point.getAttributes().get(AttributeKey.stringKey("reason")), LongPointData::getValue)
                .containsExactlyInAnyOrder(tuple("timeout", 6L), tuple("error", 7L));
        assertThat(metrics).hasSize(6);
    }

    @Test
    void records_stomp_errors_with_their_code_as_reason() {
        TitanMetrics.register(
                meterProvider.get(TitanMetrics.SCOPE),
                List.of(new JmxStompCollector(() -> new StompMetricModel(Map.of("invalid_frame", 3L, "other", 1L))))
        );

        MetricData metric = reader.collectAllMetrics().iterator().next();
        assertThat(metric.getName()).isEqualTo("titan.stomp.error.sent");
        assertThat(metric.getLongSumData().getPoints())
                .extracting(point -> point.getAttributes().get(AttributeKey.stringKey("reason")), LongPointData::getValue)
                .hasSize(24)
                .contains(tuple("invalid_frame", 3L), tuple("other", 1L), tuple("too_many_subscriptions", 0L));
    }

    @Test
    void definitions_sharing_a_name_record_one_instrument_by_attribute() {
        MetricCollector<SlowConsumerMetricModel> refusals = new MetricCollector<>() {
            @Override
            public SlowConsumerMetricModel collect() {
                return new SlowConsumerMetricModel(5);
            }

            @Override
            public List<MetricDefinition<SlowConsumerMetricModel>> metrics() {
                return List.of(
                        refused("full", SlowConsumerMetricModel::skippedMessages),
                        refused("paused", model -> model.skippedMessages() * 2)
                );
            }
        };

        TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), List.of(refusals));

        MetricData metric = reader.collectAllMetrics().iterator().next();
        assertThat(metric.getName()).isEqualTo("titan.message.refused");
        assertThat(metric.getLongSumData().getPoints())
                .extracting(point -> point.getAttributes().get(AttributeKey.stringKey("reason")), LongPointData::getValue)
                .containsExactlyInAnyOrder(tuple("full", 5L), tuple("paused", 10L));
    }

    @Test
    void definitions_sharing_a_name_must_agree_on_kind() {
        MetricCollector<SlowConsumerMetricModel> conflicting = new MetricCollector<>() {
            @Override
            public SlowConsumerMetricModel collect() {
                return new SlowConsumerMetricModel(1);
            }

            @Override
            public List<MetricDefinition<SlowConsumerMetricModel>> metrics() {
                return List.of(
                        MetricDefinition.counter("titan.conflict", "{message}", "", SlowConsumerMetricModel::skippedMessages),
                        MetricDefinition.upDownCounter("titan.conflict", "{message}", "", SlowConsumerMetricModel::skippedMessages)
                );
            }
        };

        assertThatThrownBy(() -> TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), List.of(conflicting)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("titan.conflict");
    }

    private static MetricDefinition<SlowConsumerMetricModel> refused(
            String reason,
            ToLongFunction<SlowConsumerMetricModel> value
    ) {
        return new MetricDefinition<>("titan.message.refused", MetricDefinition.Kind.COUNTER, "{message}",
                "Messages refused", Map.of("reason", reason), value);
    }

    private static Map<String, Long> values(Collection<MetricData> metrics) {
        return metrics.stream().collect(Collectors.toMap(
                MetricData::getName,
                metric -> metric.getLongSumData().getPoints().iterator().next().getValue()
        ));
    }
}
