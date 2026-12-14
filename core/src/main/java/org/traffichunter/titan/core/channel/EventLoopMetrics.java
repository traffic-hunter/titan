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

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Meters;
import org.traffichunter.titan.core.util.management.instrument.UpDownCounter;

/**
 * Counts running event loops, reads their task queues and adds up the time they spend working,
 * one set of meters per loop type.
 *
 * <p>A loop is held from the moment its thread starts until it begins to shut down. Loops of
 * one type are reported together, so the values do not say which loop is behind.</p>
 *
 * @author yun
 */
public final class EventLoopMetrics {

    private static final EventLoopMetrics PROCESS_WIDE = new EventLoopMetrics(Meters.global());

    private final Map<Type, TypeMeters> types = new EnumMap<>(Type.class);

    EventLoopMetrics(Meters meters) {
        for (Type type : Type.values()) {
            types.put(type, new TypeMeters(meters, type));
        }
    }

    public static EventLoopMetrics processWide() {
        return PROCESS_WIDE;
    }

    void started(SingleThreadEventLoop eventLoop) {
        TypeMeters type = meters(eventLoop);
        if (type.eventLoops.add(eventLoop)) {
            type.count.increment();
        }
    }

    void stopped(SingleThreadEventLoop eventLoop) {
        TypeMeters type = meters(eventLoop);
        if (type.eventLoops.remove(eventLoop)) {
            type.count.decrement();
        }
    }

    void busy(SingleThreadEventLoop eventLoop, long nanos) {
        meters(eventLoop).busyTime.add(nanos);
    }

    private TypeMeters meters(SingleThreadEventLoop eventLoop) {
        // The constructor fills every type.
        return Objects.requireNonNull(types.get(eventLoop.metricType()));
    }

    enum Type {
        PRIMARY,
        SECONDARY,
        TASK
    }

    private static final class TypeMeters {

        private final Set<SingleThreadEventLoop> eventLoops = ConcurrentHashMap.newKeySet();
        private final UpDownCounter count;
        private final Counter busyTime;

        private TypeMeters(Meters meters, Type type) {
            Map<String, String> attributes = Map.of("type", type.name().toLowerCase(Locale.ROOT));
            count = meters.upDownCounter("titan.eventloop.count", "{loop}",
                    "Running event loops", attributes);
            meters.gauge("titan.eventloop.pending.tasks.max", "{task}",
                    "Tasks waiting in the longest event loop queue", attributes, this::maxPendingTasks);
            busyTime = meters.counter("titan.eventloop.busy.time", "ns",
                    "Time event loops spent running tasks and I/O instead of waiting", attributes);
        }

        private long maxPendingTasks() {
            long max = 0;
            for (SingleThreadEventLoop eventLoop : eventLoops) {
                max = Math.max(max, eventLoop.pendingTasks());
            }
            return max;
        }
    }
}
