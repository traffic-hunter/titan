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

import io.opentelemetry.api.metrics.BatchCallback;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.metrics.ObservableLongMeasurement;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.monitor.jmx.channel.JmxChannelWriteBufferCollector;
import org.traffichunter.titan.monitor.jmx.channel.JmxSlowConsumerCollector;
import org.traffichunter.titan.monitor.jmx.queue.JmxDispatcherQueueCollector;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.QueueSnapshot;

/**
 * Registers Titan's process-wide totals as asynchronous instruments.
 *
 * <p>One batch callback reads each monitor collector once per collection. Values are
 * recorded only after every collector succeeds, so a failed read skips the whole cycle.</p>
 */
final class TitanMetrics {

    static final String SCOPE = "org.traffichunter.titan";

    private static final Logger log = LoggerFactory.getLogger(TitanMetrics.class);

    private TitanMetrics() {
    }

    static BatchCallback register(
            Meter meter,
            JmxChannelWriteBufferCollector channelWriteCollector,
            JmxSlowConsumerCollector slowConsumerCollector,
            JmxDispatcherQueueCollector queueCollector
    ) {
        ObservableLongMeasurement writeBuffers = upDownCounter(meter,
                "titan.channel.write.buffer.count", "{buffer}", "Open channel write buffers");
        ObservableLongMeasurement writePendingBytes = upDownCounter(meter,
                "titan.channel.write.pending.bytes", "By", "Bytes waiting to be written to sockets");
        ObservableLongMeasurement nonWritableBuffers = upDownCounter(meter,
                "titan.channel.write.non_writable.count", "{buffer}", "Write buffers above their high watermark");
        ObservableLongMeasurement skippedDeliveries = meter.counterBuilder("titan.delivery.skipped")
                .setUnit("{message}")
                .setDescription("Deliveries skipped because the subscriber channel was not writable")
                .buildObserver();
        ObservableLongMeasurement queues = upDownCounter(meter,
                "titan.queue.count", "{queue}", "Destination queues");
        ObservableLongMeasurement pausedQueues = upDownCounter(meter,
                "titan.queue.paused.count", "{queue}", "Queues refusing new messages");
        ObservableLongMeasurement queuedMessages = upDownCounter(meter,
                "titan.queue.pending.messages", "{message}", "Messages waiting in all queues");
        ObservableLongMeasurement queuedBytes = upDownCounter(meter,
                "titan.queue.pending.bytes", "By", "Payload bytes waiting in all queues");

        return meter.batchCallback(() -> {
            ChannelWriteSnapshot channelWrites;
            long skipped;
            List<QueueSnapshot> queueSnapshots;
            try {
                channelWrites = channelWriteCollector.collect();
                skipped = slowConsumerCollector.collect();
                queueSnapshots = queueCollector.collect();
            } catch (RuntimeException e) {
                log.warn("Skipped Titan metrics collection", e);
                return;
            }

            writeBuffers.record(channelWrites.activeBuffers());
            writePendingBytes.record(channelWrites.pendingBytes());
            nonWritableBuffers.record(channelWrites.nonWritableBuffers());
            skippedDeliveries.record(skipped);
            queues.record(queueSnapshots.size());
            pausedQueues.record(queueSnapshots.stream().filter(QueueSnapshot::paused).count());
            queuedMessages.record(queueSnapshots.stream().mapToLong(QueueSnapshot::size).sum());
            queuedBytes.record(queueSnapshots.stream().mapToLong(QueueSnapshot::pendingBytes).sum());
        }, writeBuffers, writePendingBytes, nonWritableBuffers, skippedDeliveries,
                queues, pausedQueues, queuedMessages, queuedBytes);
    }

    private static ObservableLongMeasurement upDownCounter(Meter meter, String name, String unit, String description) {
        return meter.upDownCounterBuilder(name)
                .setUnit(unit)
                .setDescription(description)
                .buildObserver();
    }
}
