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
package org.traffichunter.titan.monitor.http;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricDefinition;
import org.traffichunter.titan.monitor.model.MetricModel;

/**
 * Writes the metrics of a list of collectors in the Prometheus text format 0.0.4.
 *
 * <p>Names follow the OpenTelemetry rules for exporting OTLP metrics to Prometheus, so a
 * metric is named the same here as after an OpenTelemetry collector or Prometheus's own OTLP
 * receiver: {@code titan.message.refused} becomes {@code titan_message_refused_total}.</p>
 *
 * @author yun
 */
final class PrometheusText {

    static final String CONTENT_TYPE = "text/plain; version=0.0.4; charset=utf-8";

    // Units in braces are dropped; every other unit Titan uses must be listed here.
    private static final Map<String, String> UNITS = Map.of(
            "By", "bytes",
            "ns", "nanoseconds"
    );

    private final List<MetricCollector<?>> collectors;
    private final Map<String, Family> families = new LinkedHashMap<>();

    /**
     * @throws IllegalArgumentException if a unit has no Prometheus name, or two definitions
     *                                  share a name but not their kind and unit
     */
    PrometheusText(List<MetricCollector<?>> collectors) {
        this.collectors = List.copyOf(collectors);
        for (MetricCollector<?> collector : this.collectors) {
            for (MetricDefinition<?> definition : collector.metrics()) {
                Family existing = families.get(definition.name());
                if (existing == null) {
                    families.put(definition.name(), new Family(definition));
                } else if (existing.kind != definition.kind() || !existing.unit.equals(definition.unit())) {
                    throw new IllegalArgumentException("Metric " + definition.name() + " has different kinds or units");
                }
            }
        }
    }

    /** Collects every collector once and returns the whole response body. */
    String write() {
        Map<String, StringBuilder> samples = new LinkedHashMap<>();
        for (MetricCollector<?> collector : collectors) {
            sample(collector, samples);
        }

        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Family> entry : families.entrySet()) {
            Family family = entry.getValue();
            if (!family.help.isEmpty()) {
                out.append("# HELP ").append(family.name).append(' ').append(family.help).append('\n');
            }
            out.append("# TYPE ").append(family.name).append(' ').append(family.type).append('\n');
            out.append(samples.getOrDefault(entry.getKey(), new StringBuilder()));
        }
        return out.toString();
    }

    private <T extends MetricModel> void sample(MetricCollector<T> collector, Map<String, StringBuilder> samples) {
        T value = collector.collect();
        for (MetricDefinition<T> definition : collector.metrics()) {
            StringBuilder line = samples.computeIfAbsent(definition.name(), name -> new StringBuilder());
            // The constructor adds a family for every definition.
            line.append(Objects.requireNonNull(families.get(definition.name())).name);
            appendLabels(line, definition.attributes());
            line.append(' ').append(definition.value().applyAsLong(value)).append('\n');
        }
    }

    private static void appendLabels(StringBuilder line, Map<String, String> attributes) {
        if (attributes.isEmpty()) {
            return;
        }
        line.append('{');
        String separator = "";
        for (Map.Entry<String, String> attribute : new TreeMap<>(attributes).entrySet()) {
            line.append(separator)
                    .append(sanitize(attribute.getKey(), "[^a-zA-Z0-9_]"))
                    .append("=\"")
                    .append(attribute.getValue().replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n"))
                    .append('"');
            separator = ",";
        }
        line.append('}');
    }

    private static String metricName(String name, String unit, MetricDefinition.Kind kind) {
        String result = sanitize(name, "[^a-zA-Z0-9_:]");
        String suffix = unitSuffix(name, unit);
        if (!suffix.isEmpty() && !result.endsWith(suffix)) {
            result += "_" + suffix;
        }
        if (kind == MetricDefinition.Kind.COUNTER && !result.endsWith("_total")) {
            result += "_total";
        }
        return result;
    }

    private static String unitSuffix(String name, String unit) {
        String stripped = unit.replaceAll("\\{[^}]*}", "");
        if (stripped.isEmpty()) {
            return "";
        }
        String suffix = UNITS.get(stripped);
        if (suffix == null) {
            throw new IllegalArgumentException("Metric " + name + " has unit " + unit + " with no Prometheus name");
        }
        return suffix;
    }

    private static String sanitize(String name, String invalid) {
        return name.replaceAll(invalid, "_").replaceAll("_{2,}", "_");
    }

    private static final class Family {

        private final String name;
        private final String type;
        private final String help;
        private final MetricDefinition.Kind kind;
        private final String unit;

        private Family(MetricDefinition<?> definition) {
            this.name = metricName(definition.name(), definition.unit(), definition.kind());
            this.type = definition.kind() == MetricDefinition.Kind.COUNTER ? "counter" : "gauge";
            this.help = definition.description().replace("\\", "\\\\").replace("\n", "\\n");
            this.kind = definition.kind();
            this.unit = definition.unit();
        }
    }
}
