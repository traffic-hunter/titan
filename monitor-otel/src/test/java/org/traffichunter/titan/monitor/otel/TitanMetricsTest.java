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
import org.traffichunter.titan.monitor.jmx.JmxDispatcherQueueCollector;
import org.traffichunter.titan.core.channel.stomp.StompConnectionMetrics;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetrics;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.core.message.DispatchResult;
import org.traffichunter.titan.core.util.meter.Meters;
import org.traffichunter.titan.dispatch.DispatchMetrics;
import org.traffichunter.titan.dispatch.SlowConsumerMetrics;
import org.traffichunter.titan.monitor.MeterCollector;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.jmx.JmxCpuMbeanCollector;
import org.traffichunter.titan.monitor.model.MeterValues;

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
        Meters meters = new Meters();
        new SlowConsumerMetrics(meters).recordSkippedMessages(7);
        StompConnectionMetrics connections = new StompConnectionMetrics(meters);
        times(10, connections::connectionAccepted);
        times(6, connections::connectionClosed);
        times(3, connections::sessionOpened);
        connections.subscriptionsAdded(8);

        TitanMetrics.register(
                meterProvider.get(TitanMetrics.SCOPE),
                List.of(
                        new JmxChannelWriteBufferCollector(() -> new ChannelWriteBufferResource(3, 4096, 1)),
                        new MeterCollector(meters),
                        new JmxDispatcherQueueCollector(() -> List.of(
                                new QueueResource("/queue/a", 2, 100, 1024, 512, false),
                                new QueueResource("orders", "/queue/b", 5, 300, 1024, 512, true)
                        ))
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
                        skipped(7),
                        new JmxDispatcherQueueCollector(() -> {
                            throw new IllegalStateException("queue MBean unavailable");
                        })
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
                        skipped(7)
                )
        );

        assertThat(values(reader.collectAllMetrics())).containsExactly(Map.entry("titan.delivery.skipped", 7L));
    }

    @Test
    void records_dispatch_counts_with_a_reason_for_refusals_and_export_failures() {
        Meters meters = new Meters();
        DispatchMetrics dispatch = new DispatchMetrics(meters);
        times(20, dispatch::recordReceived);
        times(1, () -> dispatch.recordRefused(DispatchResult.FULL));
        times(2, () -> dispatch.recordRefused(DispatchResult.PAUSED));
        times(3, () -> dispatch.recordRefused(DispatchResult.TOO_LARGE));
        times(4, () -> dispatch.recordRefused(DispatchResult.CLOSED));
        times(5, dispatch::recordFlowControlRefused);
        dispatch.recordDispatched(19);
        dispatch.recordDropped(1);
        dispatch.recordDeliveryAttempts(38);
        times(6, dispatch::recordExportTimeout);
        times(7, dispatch::recordExportError);

        TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), List.of(new MeterCollector(meters)));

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
        Meters meters = new Meters();
        StompProtocolMetrics stomp = new StompProtocolMetrics(meters);
        times(3, () -> stomp.errorSent(StompErrorCode.INVALID_FRAME));
        stomp.errorSent(null);

        TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), List.of(new MeterCollector(meters)));

        MetricData metric = reader.collectAllMetrics().iterator().next();
        assertThat(metric.getName()).isEqualTo("titan.stomp.error.sent");
        assertThat(metric.getLongSumData().getPoints())
                .extracting(point -> point.getAttributes().get(AttributeKey.stringKey("reason")), LongPointData::getValue)
                .hasSize(24)
                .contains(tuple("invalid_frame", 3L), tuple("other", 1L), tuple("too_many_subscriptions", 0L));
    }

    @Test
    void definitions_sharing_a_name_record_one_instrument_by_attribute() {
        MetricCollector<MeterValues> refusals = new MetricCollector<>() {
            @Override
            public MeterValues collect() {
                return new MeterValues(Map.of("value", 5L));
            }

            @Override
            public List<MetricDefinition<MeterValues>> metrics() {
                return List.of(
                        refused("full", model -> model.value("value")),
                        refused("paused", model -> model.value("value") * 2)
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
    void a_gauge_definition_records_a_long_gauge() {
        Meters meters = new Meters();
        meters.gauge("titan.test.depth", "{task}", "Depth", Map.of("loop", "0"), () -> 12);

        TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), List.of(new MeterCollector(meters)));

        MetricData metric = reader.collectAllMetrics().iterator().next();
        assertThat(metric.getName()).isEqualTo("titan.test.depth");
        assertThat(metric.getUnit()).isEqualTo("{task}");
        assertThat(metric.getLongGaugeData().getPoints())
                .extracting(point -> point.getAttributes().get(AttributeKey.stringKey("loop")), LongPointData::getValue)
                .containsExactly(tuple("0", 12L));
    }

    @Test
    void definitions_sharing_a_name_must_agree_on_kind() {
        MetricCollector<MeterValues> conflicting = new MetricCollector<>() {
            @Override
            public MeterValues collect() {
                return new MeterValues(Map.of("value", 1L));
            }

            @Override
            public List<MetricDefinition<MeterValues>> metrics() {
                return List.of(
                        MetricDefinition.counter("titan.conflict", "{message}", "", model -> model.value("value")),
                        MetricDefinition.upDownCounter("titan.conflict", "{message}", "", model -> model.value("value"))
                );
            }
        };

        assertThatThrownBy(() -> TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), List.of(conflicting)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("titan.conflict");
    }

    private static MetricDefinition<MeterValues> refused(
            String reason,
            ToLongFunction<MeterValues> value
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

    private static void times(int count, Runnable action) {
        for (int i = 0; i < count; i++) {
            action.run();
        }
    }

    private static MeterCollector skipped(long count) {
        Meters meters = new Meters();
        meters.counter("titan.delivery.skipped", "{message}", "Skipped", Map.of()).add(count);
        return new MeterCollector(meters);
    }
}
