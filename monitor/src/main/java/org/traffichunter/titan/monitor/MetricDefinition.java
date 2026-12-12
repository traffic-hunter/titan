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

import java.util.Map;
import java.util.function.ToLongFunction;
import org.traffichunter.titan.monitor.model.MetricModel;

/**
 * One exported metric and how to read it from a collected value.
 *
 * <p>Definitions that share a name become one instrument. They must then agree on kind and
 * unit and differ only in {@code attributes}, whose values are fixed in code.</p>
 *
 * @author yun
 */
public record MetricDefinition<T extends MetricModel>(
        String name,
        Kind kind,
        String unit,
        String description,
        Map<String, String> attributes,
        ToLongFunction<T> value
) {

    public static <T extends MetricModel> MetricDefinition<T> counter(
            String name, String unit, String description, ToLongFunction<T> value) {
        return new MetricDefinition<>(name, Kind.COUNTER, unit, description, Map.of(), value);
    }

    public static <T extends MetricModel> MetricDefinition<T> upDownCounter(
            String name, String unit, String description, ToLongFunction<T> value) {
        return new MetricDefinition<>(name, Kind.UP_DOWN_COUNTER, unit, description, Map.of(), value);
    }

    public enum Kind {
        COUNTER,
        UP_DOWN_COUNTER,
        GAUGE
    }
}
