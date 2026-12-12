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
package org.traffichunter.titan.core.util.management.meter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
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
public final class Meters {

    public static final String OBJECT_NAME = "org.traffichunter.titan:type=Metrics";

    private static final Meters GLOBAL = createGlobal();

    // Not synchronized: a virtual thread waiting for a monitor holds its carrier thread.
    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, Meter> meters = new LinkedHashMap<>();

    public static Meters global() {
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

    public List<Meter> meters() {
        lock.lock();
        try {
            return List.copyOf(meters.values());
        } finally {
            lock.unlock();
        }
    }

    @Nullable Meter meter(String id) {
        lock.lock();
        try {
            return meters.get(id);
        } finally {
            lock.unlock();
        }
    }

    private <M extends Meter> M register(M meter) {
        lock.lock();
        try {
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
        } finally {
            lock.unlock();
        }
    }

    private static Meters createGlobal() {
        Meters meters = new Meters();
        Mbeans.register(Mbeans.objectName(OBJECT_NAME), new MetersMbean(meters));
        return meters;
    }
}
