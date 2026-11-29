package org.traffichunter.titan.monitor.otel;

import static org.assertj.core.api.Assertions.assertThat;

import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.monitor.MetricsSource;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.QueueSnapshot;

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
    void records_process_wide_totals_from_the_metrics_source() {
        TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), new FakeMetricsSource(List.of(
                new QueueSnapshot("default", "/queue/a", 2, 100, 1024, 512, false),
                new QueueSnapshot("orders", "/queue/b", 5, 300, 1024, 512, true)
        )));

        assertThat(values(reader.collectAllMetrics())).containsExactlyInAnyOrderEntriesOf(Map.of(
                "titan.channel.write.buffer.count", 3L,
                "titan.channel.write.pending.bytes", 4096L,
                "titan.channel.write.non_writable.count", 1L,
                "titan.delivery.skipped", 7L,
                "titan.queue.count", 2L,
                "titan.queue.paused.count", 1L,
                "titan.queue.pending.messages", 7L,
                "titan.queue.pending.bytes", 400L
        ));
    }

    @Test
    void skips_the_whole_cycle_when_a_read_fails() {
        TitanMetrics.register(meterProvider.get(TitanMetrics.SCOPE), new FakeMetricsSource(List.of()) {
            @Override
            public List<QueueSnapshot> queues() {
                throw new IllegalStateException("queue MBean unavailable");
            }
        });

        assertThat(reader.collectAllMetrics()).isEmpty();
    }

    private static Map<String, Long> values(Collection<MetricData> metrics) {
        return metrics.stream().collect(Collectors.toMap(
                MetricData::getName,
                metric -> metric.getLongSumData().getPoints().iterator().next().getValue()
        ));
    }

    private static class FakeMetricsSource implements MetricsSource {

        private final List<QueueSnapshot> queues;

        FakeMetricsSource(List<QueueSnapshot> queues) {
            this.queues = queues;
        }

        @Override
        public ChannelWriteSnapshot channelWrites() {
            return new ChannelWriteSnapshot(3, 4096, 1);
        }

        @Override
        public long skippedMessages() {
            return 7;
        }

        @Override
        public List<QueueSnapshot> queues() {
            return queues;
        }
    }
}
