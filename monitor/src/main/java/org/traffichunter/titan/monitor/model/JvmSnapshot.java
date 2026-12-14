package org.traffichunter.titan.monitor.model;

import org.jspecify.annotations.Nullable;

/** A part is null when no collector reports it. */
public record JvmSnapshot(
        @Nullable CpuMetricModel cpu,
        @Nullable HeapMetricModel heap,
        @Nullable ThreadMetricModel thread
) {
}
