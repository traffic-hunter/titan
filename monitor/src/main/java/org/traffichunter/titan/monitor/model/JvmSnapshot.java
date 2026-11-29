package org.traffichunter.titan.monitor.model;

public record JvmSnapshot(CpuMetricModel cpu, HeapMetricModel heap, ThreadMetricModel thread) {
}
