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
package org.traffichunter.titan.core.channel;

import java.util.Map;
import org.traffichunter.titan.core.util.management.instrument.Meters;
import org.traffichunter.titan.core.util.management.instrument.UpDownCounter;

/**
 * Aggregates write buffer state without retaining channel references.
 *
 * @author yun
 */
public final class AggregateChannelWriteBufferMetrics {

    private static final AggregateChannelWriteBufferMetrics PROCESS_WIDE =
            new AggregateChannelWriteBufferMetrics(Meters.global());

    private final UpDownCounter activeBuffers;
    private final UpDownCounter pendingBytes;
    private final UpDownCounter nonWritableBuffers;

    AggregateChannelWriteBufferMetrics(Meters meters) {
        activeBuffers = meters.upDownCounter("titan.channel.write.buffer.count", "{buffer}",
                "Open channel write buffers", Map.of());
        pendingBytes = meters.upDownCounter("titan.channel.write.pending.bytes", "By",
                "Bytes waiting to be written to sockets", Map.of());
        nonWritableBuffers = meters.upDownCounter("titan.channel.write.non_writable.count", "{buffer}",
                "Write buffers above their high watermark", Map.of());
    }

    public static AggregateChannelWriteBufferMetrics processWide() {
        return PROCESS_WIDE;
    }

    void open(long initialPendingBytes, boolean writable) {
        activeBuffers.increment();
        pendingBytes.add(initialPendingBytes);
        if (!writable) {
            nonWritableBuffers.increment();
        }
    }

    void close(long remainingBytes, boolean writable) {
        pendingBytes.subtract(remainingBytes);
        if (!writable) {
            nonWritableBuffers.decrement();
        }
        activeBuffers.decrement();
    }

    void addPendingBytes(long bytes) {
        pendingBytes.add(bytes);
    }

    void removePendingBytes(long bytes) {
        pendingBytes.subtract(bytes);
    }

    void becameNonWritable() {
        nonWritableBuffers.increment();
    }

    void becameWritable() {
        nonWritableBuffers.decrement();
    }
}
