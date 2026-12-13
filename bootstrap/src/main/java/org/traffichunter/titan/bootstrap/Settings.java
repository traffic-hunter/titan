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
package org.traffichunter.titan.bootstrap;

import org.jspecify.annotations.Nullable;

/**
 * Immutable runtime settings resolved from the bootstrap environment.
 *
 * <p>The server definition is separate from process-wide monitoring and flow
 * control settings. Omitted sections are replaced with disabled or default values.</p>
 */
public record Settings(
        ServerSettings server,
        MonitorSettings monitor,
        FlowControlSettings flowControl
) {

    public Settings(
            ServerSettings server,
            @Nullable MonitorSettings monitor,
            @Nullable FlowControlSettings flowControl
    ) {
        this.server = server;
        this.monitor = monitor == null ? MonitorSettings.disabled() : monitor;
        this.flowControl = flowControl == null ? FlowControlSettings.disabled() : flowControl;
    }

    public record MonitorSettings(
            boolean enabled,
            String host,
            int port,
            String token,
            int threadPoolSize,
            OtelSettings otel,
            ServerSettings.TlsSettings tls
    ) {

        public MonitorSettings(
                boolean enabled,
                @Nullable String host,
                int port,
                @Nullable String token,
                int threadPoolSize
        ) {
            this(enabled, host, port, token, threadPoolSize, null, null);
        }

        public MonitorSettings(
                boolean enabled,
                @Nullable String host,
                int port,
                @Nullable String token,
                int threadPoolSize,
                @Nullable OtelSettings otel,
                ServerSettings.@Nullable TlsSettings tls
        ) {
            this.enabled = enabled;
            this.host = host == null || host.isBlank() ? "127.0.0.1" : host;
            this.port = port <= 0 || port > 65535 ? 7777 : port;
            this.token = token == null ? "" : token;
            this.threadPoolSize = threadPoolSize <= 0 ? 8 : threadPoolSize;
            this.otel = otel == null ? OtelSettings.disabled() : otel;
            this.tls = tls == null ? ServerSettings.TlsSettings.disabled() : tls;
        }

        public static MonitorSettings disabled() {
            return new MonitorSettings(false, "127.0.0.1", 7777, "", 8);
        }
    }

    /**
     * OTLP metrics export. It does not depend on the monitor HTTP server being enabled.
     * Exporter details come from the standard {@code OTEL_*} environment variables.
     */
    public record OtelSettings(boolean enabled) {

        public static OtelSettings disabled() {
            return new OtelSettings(false);
        }
    }

    /**
     * Process-wide admission control settings.
     *
     * <p>Each resource has its own nested record, {@code heap} and {@code queue},
     * so another control such as CPU or thread pressure can be added without
     * mixing its thresholds into this record.</p>
     */
    public record FlowControlSettings(
            HeapFlowControlSettings heap,
            QueueFlowControlSettings queue
    ) {

        public FlowControlSettings(
                @Nullable HeapFlowControlSettings heap,
                @Nullable QueueFlowControlSettings queue
        ) {
            this.heap = heap == null ? HeapFlowControlSettings.defaults() : heap;
            this.queue = queue == null ? QueueFlowControlSettings.defaults() : queue;
        }

        public static FlowControlSettings disabled() {
            return new FlowControlSettings(
                    HeapFlowControlSettings.defaults(),
                    QueueFlowControlSettings.defaults()
            );
        }
    }

    /** Destination queue admission limit measured in queued payload bytes. */
    public record QueueFlowControlSettings(
            boolean enabled,
            long maxPendingBytes,
            long resumePendingBytes
    ) {

        private static final long DEFAULT_MAX_PENDING_BYTES = 64L * 1024 * 1024;
        private static final long DEFAULT_RESUME_PENDING_BYTES = 48L * 1024 * 1024;

        public QueueFlowControlSettings {
            if (maxPendingBytes <= 0) {
                throw new IllegalArgumentException("Queue max pending bytes must be greater than zero");
            }
            if (resumePendingBytes < 0 || resumePendingBytes >= maxPendingBytes) {
                throw new IllegalArgumentException(
                        "Queue resume pending bytes must be at least zero and lower than max pending bytes"
                );
            }
        }

        public static QueueFlowControlSettings defaults() {
            return new QueueFlowControlSettings(
                    false,
                    DEFAULT_MAX_PENDING_BYTES,
                    DEFAULT_RESUME_PENDING_BYTES
            );
        }
    }

    /** Heap usage hysteresis used to close and reopen message admission. */
    public record HeapFlowControlSettings(
            boolean enabled,
            double highWatermark,
            double lowWatermark
    ) {

        private static final double DEFAULT_HIGH_WATERMARK = 0.90;
        private static final double DEFAULT_LOW_WATERMARK = 0.70;

        public HeapFlowControlSettings {
            if (highWatermark <= 0.0 || highWatermark > 1.0) {
                throw new IllegalArgumentException("Heap high watermark must be greater than 0 and at most 1");
            }
            if (lowWatermark < 0.0 || lowWatermark >= highWatermark) {
                throw new IllegalArgumentException("Heap low watermark must be at least 0 and lower than high watermark");
            }
        }

        public static HeapFlowControlSettings defaults() {
            return new HeapFlowControlSettings(
                    false,
                    DEFAULT_HIGH_WATERMARK,
                    DEFAULT_LOW_WATERMARK
            );
        }
    }
}
