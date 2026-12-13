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
package org.traffichunter.titan.monitor.otel;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.metrics.BatchCallback;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.metrics.ObservableLongMeasurement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.model.MetricModel;

/**
 * Registers the metrics each collector defines as asynchronous instruments.
 *
 * <p>One batch callback reads each collector once per collection. Values are recorded only
 * after every collector succeeds, so a failed read skips the whole cycle. Collectors that
 * define no metrics are never read.</p>
 */
final class TitanMetrics {

    private static final Logger log = LoggerFactory.getLogger(TitanMetrics.class);

    static final String SCOPE = "org.traffichunter.titan";

    private TitanMetrics() {
    }

    static BatchCallback register(Meter meter, List<MetricCollector<?>> collectors) {
        List<MetricCollector<?>> exported = collectors.stream()
                .filter(collector -> !collector.metrics().isEmpty())
                .toList();
        if (exported.isEmpty()) {
            throw new IllegalArgumentException("No collector defines a metric");
        }

        // Definitions sharing a name differ only in attributes and record into one instrument.
        Map<String, MetricDefinition<?>> first = new LinkedHashMap<>();
        Map<String, ObservableLongMeasurement> instruments = new LinkedHashMap<>();
        for (MetricCollector<?> collector : exported) {
            for (MetricDefinition<?> definition : collector.metrics()) {
                MetricDefinition<?> existing = first.putIfAbsent(definition.name(), definition);
                if (existing == null) {
                    instruments.put(definition.name(), instrument(meter, definition));
                } else if (existing.kind() != definition.kind() || !existing.unit().equals(definition.unit())) {
                    throw new IllegalStateException("Metric " + definition.name() + " has different kinds or units");
                }
            }
        }

        List<ObservableLongMeasurement> measurements = List.copyOf(instruments.values());
        return meter.batchCallback(() -> {
            List<Runnable> recordings = new ArrayList<>(exported.size());
            try {
                for (MetricCollector<?> collector : exported) {
                    recordings.add(read(collector, instruments));
                }
            } catch (RuntimeException e) {
                log.warn("Skipped Titan metrics collection", e);
                return;
            }
            recordings.forEach(Runnable::run);
        }, measurements.getFirst(), measurements.subList(1, measurements.size()).toArray(ObservableLongMeasurement[]::new));
    }

    /** Reads the collector now and returns what records its values. */
    private static <T extends MetricModel> Runnable read(
            MetricCollector<T> collector,
            Map<String, ObservableLongMeasurement> instruments
    ) {
        T value = collector.collect();
        return () -> {
            for (MetricDefinition<T> definition : collector.metrics()) {
                // register() created an instrument for every definition.
                ObservableLongMeasurement instrument = Objects.requireNonNull(instruments.get(definition.name()));
                instrument.record(definition.value().applyAsLong(value), attributes(definition));
            }
        };
    }

    private static ObservableLongMeasurement instrument(Meter meter, MetricDefinition<?> definition) {
        return switch (definition.kind()) {
            case COUNTER -> meter.counterBuilder(definition.name())
                    .setUnit(definition.unit())
                    .setDescription(definition.description())
                    .buildObserver();
            case UP_DOWN_COUNTER -> meter.upDownCounterBuilder(definition.name())
                    .setUnit(definition.unit())
                    .setDescription(definition.description())
                    .buildObserver();
            case GAUGE -> meter.gaugeBuilder(definition.name())
                    .ofLongs()
                    .setUnit(definition.unit())
                    .setDescription(definition.description())
                    .buildObserver();
        };
    }

    private static Attributes attributes(MetricDefinition<?> definition) {
        AttributesBuilder builder = Attributes.builder();
        definition.attributes().forEach(builder::put);
        return builder.build();
    }
}
