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

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.checkerframework.checker.mustcall.qual.MustCall;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.monitor.MetricCollector;
import org.traffichunter.titan.monitor.MetricsExporter;

/**
 * Exports Titan metrics over OTLP. The monitor starts it when {@code titan.monitor.otel.enabled} is set.
 *
 * <p>Exporter settings come from the standard {@code OTEL_*} environment variables and
 * {@code otel.*} system properties. Titan only supplies defaults for them.</p>
 */
public final class OtelMetricsExporter implements MetricsExporter {

    private static final Logger log = LoggerFactory.getLogger(OtelMetricsExporter.class);

    private static final Map<String, String> DEFAULTS = Map.of(
            "otel.metrics.exporter", "otlp",
            "otel.traces.exporter", "none",
            "otel.logs.exporter", "none",
            "otel.exporter.otlp.protocol", "http/protobuf",
            "otel.service.name", "titan"
    );

    private final Map<String, String> overrides;

    public OtelMetricsExporter() {
        this(Map.of());
    }

    OtelMetricsExporter(Map<String, String> overrides) {
        this.overrides = overrides;
    }

    @Override
    public @MustCall("close") AutoCloseable start(List<MetricCollector<?>> collectors) {
        String version = version();
        Map<String, String> properties = new HashMap<>(DEFAULTS);
        properties.putAll(overrides);
        OpenTelemetrySdk sdk = AutoConfiguredOpenTelemetrySdk.builder()
                .addPropertiesSupplier(() -> properties)
                // OTEL_RESOURCE_ATTRIBUTES still wins over the JAR version.
                .addResourceCustomizer((resource, config) -> Resource.builder()
                        .put(AttributeKey.stringKey("service.version"), version)
                        .build()
                        .merge(resource))
                .disableShutdownHook()
                .build()
                .getOpenTelemetrySdk();

        TitanMetrics.register(
                sdk.getMeterProvider().meterBuilder(TitanMetrics.SCOPE).setInstrumentationVersion(version).build(),
                collectors
        );
        log.info("Started OpenTelemetry metrics export");
        return sdk;
    }

    private static String version() {
        Package pkg = OtelMetricsExporter.class.getPackage();
        if (pkg == null) {
            return "unknown";
        }
        String version = pkg.getImplementationVersion();
        return version == null || version.isBlank() ? "unknown" : version;
    }
}
