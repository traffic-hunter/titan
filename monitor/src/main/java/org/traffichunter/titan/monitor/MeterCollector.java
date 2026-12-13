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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.traffichunter.titan.core.channel.AggregateChannelWriteBufferMetrics;
import org.traffichunter.titan.core.channel.EventLoopMetrics;
import org.traffichunter.titan.core.channel.stomp.StompConnectionMetrics;
import org.traffichunter.titan.core.channel.stomp.StompProtocolMetrics;
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Gauge;
import org.traffichunter.titan.core.util.management.instrument.Meter;
import org.traffichunter.titan.core.util.management.instrument.Meters;
import org.traffichunter.titan.core.util.management.instrument.UpDownCounter;
import org.traffichunter.titan.dispatch.DispatchMetrics;
import org.traffichunter.titan.dispatch.SlowConsumerMetrics;
import org.traffichunter.titan.monitor.model.MeterValues;

/**
 * Reads every meter of a {@link Meters} and defines one metric for each.
 *
 * <p>The meters are listed once, when the collector is created. A meter registered later is
 * not collected.</p>
 *
 * @author yun
 */
public final class MeterCollector implements MetricCollector<MeterValues> {

    private final List<Meter> meters;
    private final List<MetricDefinition<MeterValues>> metrics;

    public MeterCollector() {
        this(loadedGlobal());
    }

    public MeterCollector(Meters meters) {
        this.meters = meters.meters();
        this.metrics = this.meters.stream().map(MeterCollector::definition).toList();
    }

    @Override
    public MeterValues collect() {
        Map<String, Long> values = new LinkedHashMap<>();
        for (Meter meter : meters) {
            values.put(meter.id(), meter.value());
        }
        return new MeterValues(values);
    }

    @Override
    public List<MetricDefinition<MeterValues>> metrics() {
        return metrics;
    }

    private static MetricDefinition<MeterValues> definition(Meter meter) {
        MetricDefinition.Kind kind = switch (meter) {
            case Counter ignored -> MetricDefinition.Kind.COUNTER;
            case UpDownCounter ignored -> MetricDefinition.Kind.UP_DOWN_COUNTER;
            case Gauge ignored -> MetricDefinition.Kind.GAUGE;
        };
        String id = meter.id();
        return new MetricDefinition<>(meter.name(), kind, meter.unit(), meter.description(), meter.attributes(),
                values -> values.value(id));
    }

    private static Meters loadedGlobal() {
        // Each class registers its meters when it loads, so load them all before the meters are listed.
        AggregateChannelWriteBufferMetrics.processWide();
        EventLoopMetrics.processWide();
        SlowConsumerMetrics.global();
        DispatchMetrics.global();
        StompConnectionMetrics.processWide();
        StompProtocolMetrics.processWide();
        return Meters.global();
    }
}
