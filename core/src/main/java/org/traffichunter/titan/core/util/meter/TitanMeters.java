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
package org.traffichunter.titan.core.util.meter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.util.management.Mbeans;

/**
 * The meters Titan modules record into.
 *
 * <p>{@link #global()} holds the process-wide meters and is exposed over JMX as one MBean,
 * {@value #OBJECT_NAME}. Tests create their own instance.</p>
 *
 * @author yun
 */
public final class TitanMeters {

    public static final String OBJECT_NAME = "org.traffichunter.titan:type=Metrics";

    private static final TitanMeters GLOBAL = createGlobal();

    private final Map<String, Meter> meters = new LinkedHashMap<>();

    public static TitanMeters global() {
        return GLOBAL;
    }

    public Counter counter(String name, String unit, String description, Map<String, String> attributes) {
        return register(new Counter(name, unit, description, attributes));
    }

    public UpDownCounter upDownCounter(String name, String unit, String description, Map<String, String> attributes) {
        return register(new UpDownCounter(name, unit, description, attributes));
    }

    public Gauge gauge(
            String name,
            String unit,
            String description,
            Map<String, String> attributes,
            LongSupplier value
    ) {
        return register(new Gauge(name, unit, description, attributes, value));
    }

    public synchronized List<Meter> meters() {
        return List.copyOf(meters.values());
    }

    synchronized @Nullable Meter meter(String id) {
        return meters.get(id);
    }

    private synchronized <M extends Meter> M register(M meter) {
        if (meters.containsKey(meter.id())) {
            throw new IllegalArgumentException("Meter already registered: " + meter.id());
        }
        for (Meter existing : meters.values()) {
            if (existing.name().equals(meter.name())
                    && (existing.getClass() != meter.getClass() || !existing.unit().equals(meter.unit()))) {
                throw new IllegalArgumentException("Meter " + meter.name() + " is already registered as "
                        + existing.getClass().getSimpleName() + " in " + existing.unit());
            }
        }
        meters.put(meter.id(), meter);
        return meter;
    }

    private static TitanMeters createGlobal() {
        TitanMeters meters = new TitanMeters();
        Mbeans.register(Mbeans.objectName(OBJECT_NAME), new TitanMetersMbean(meters));
        return meters;
    }
}
