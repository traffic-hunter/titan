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
package org.traffichunter.titan.core.util.management.instrument;

import java.util.Collections;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * One named value with fixed attributes. Meters sharing a name differ only in attributes.
 *
 * @author yun
 */
public abstract sealed class Meter permits Counter, UpDownCounter, Gauge {

    private final String name;
    private final String unit;
    private final String description;
    private final SortedMap<String, String> attributes;
    private final String id;

    Meter(String name, String unit, String description, Map<String, String> attributes) {
        this.name = name;
        this.unit = unit;
        this.description = description;
        this.attributes = Collections.unmodifiableSortedMap(new TreeMap<>(attributes));
        this.id = this.attributes.isEmpty() ? name : this.attributes.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining(",", name + "{", "}"));
    }

    public String name() {
        return name;
    }

    public String unit() {
        return unit;
    }

    public String description() {
        return description;
    }

    public Map<String, String> attributes() {
        return attributes;
    }

    /** The name with its attributes, such as {@code titan.message.refused{reason=full}}. */
    public String id() {
        return id;
    }

    public abstract long value();
}
