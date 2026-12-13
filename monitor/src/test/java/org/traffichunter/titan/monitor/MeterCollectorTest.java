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
package org.traffichunter.titan.monitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Meters;
import org.traffichunter.titan.dispatch.SlowConsumerMetrics;
import org.traffichunter.titan.monitor.model.MeterValues;

/**
 * @author yun
 */
class MeterCollectorTest {

    @Test
    void define_one_metric_per_meter_with_its_kind_and_attributes() {
        Meters meters = new Meters();
        meters.counter("titan.test.refused", "{message}", "Refused", Map.of("reason", "full"));
        meters.upDownCounter("titan.test.sessions", "{session}", "Sessions", Map.of());
        meters.gauge("titan.test.depth", "{task}", "Depth", Map.of(), () -> 0);

        MeterCollector collector = new MeterCollector(meters);

        assertThat(collector.metrics())
                .extracting(MetricDefinition::name, MetricDefinition::kind, MetricDefinition::unit,
                        MetricDefinition::attributes)
                .containsExactly(
                        tuple("titan.test.refused", MetricDefinition.Kind.COUNTER, "{message}",
                                Map.of("reason", "full")),
                        tuple("titan.test.sessions", MetricDefinition.Kind.UP_DOWN_COUNTER, "{session}", Map.of()),
                        tuple("titan.test.depth", MetricDefinition.Kind.GAUGE, "{task}", Map.of()));
    }

    @Test
    void collect_the_current_value_of_every_meter() {
        Meters meters = new Meters();
        Counter refused = meters.counter("titan.test.refused", "{message}", "Refused", Map.of("reason", "full"));
        meters.gauge("titan.test.depth", "{task}", "Depth", Map.of(), () -> 9);
        MeterCollector collector = new MeterCollector(meters);

        refused.add(4);
        MeterValues values = collector.collect();

        assertThat(values.value("titan.test.refused{reason=full}")).isEqualTo(4);
        assertThat(values.value("titan.test.depth")).isEqualTo(9);
        assertThat(collector.metrics().getFirst().value().applyAsLong(values)).isEqualTo(4);
        assertThatThrownBy(() -> values.value("titan.test.unknown"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void the_default_collector_reads_the_process_wide_meters() {
        MeterCollector collector = new MeterCollector();
        long before = collector.collect().value("titan.delivery.skipped");

        SlowConsumerMetrics.global().recordSkippedMessage();

        assertThat(collector.collect().value("titan.delivery.skipped")).isEqualTo(before + 1);
        assertThat(collector.metrics()).extracting(MetricDefinition::name)
                .contains("titan.message.received", "titan.message.refused", "titan.export.failed",
                        "titan.connection.count", "titan.session.count", "titan.stomp.error.sent",
                        "titan.channel.write.pending.bytes", "titan.eventloop.count",
                        "titan.eventloop.pending.tasks.max", "titan.eventloop.busy.time");
    }
}
