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
package org.traffichunter.titan.monitor.model;

import java.util.List;

/**
 * Every dispatcher queue in the process.
 *
 * @author yun
 */
public record QueueMetricModel(List<QueueSnapshot> queues) implements MetricModel {

    public static final QueueMetricModel EMPTY = new QueueMetricModel(List.of());

    public long pausedQueues() {
        return queues.stream().filter(QueueSnapshot::paused).count();
    }

    public long pendingMessages() {
        return queues.stream().mapToLong(QueueSnapshot::size).sum();
    }

    public long pendingBytes() {
        return queues.stream().mapToLong(QueueSnapshot::pendingBytes).sum();
    }
}
