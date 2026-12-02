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

import java.util.List;
import org.traffichunter.titan.monitor.jmx.JmxChannelWriteBufferCollector;
import org.traffichunter.titan.monitor.jmx.JmxConnectionCollector;
import org.traffichunter.titan.monitor.jmx.JmxDispatchCollector;
import org.traffichunter.titan.monitor.jmx.JmxSlowConsumerCollector;
import org.traffichunter.titan.monitor.jmx.JmxStompCollector;
import org.traffichunter.titan.monitor.jmx.JmxCpuMbeanCollector;
import org.traffichunter.titan.monitor.jmx.JmxHeapMbeanCollector;
import org.traffichunter.titan.monitor.jmx.JmxDispatcherQueueCollector;
import org.traffichunter.titan.monitor.jmx.JmxThreadMbeanCollector;

/**
 * The collectors the monitor snapshot and the OpenTelemetry export read.
 *
 * @author yun
 */
public final class MetricCollectors {

    private MetricCollectors() {
    }

    public static List<MetricCollector<?>> defaults() {
        return List.of(
                new JmxCpuMbeanCollector(),
                new JmxHeapMbeanCollector(),
                new JmxThreadMbeanCollector(),
                new JmxChannelWriteBufferCollector(),
                new JmxSlowConsumerCollector(),
                new JmxDispatcherQueueCollector(),
                new JmxConnectionCollector(),
                new JmxDispatchCollector(),
                new JmxStompCollector()
        );
    }
}
