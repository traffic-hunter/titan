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

import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

/**
 * A count that grows and shrinks, such as open sessions.
 *
 * @author yun
 */
public final class UpDownCounter extends Meter {

    private final LongAdder count = new LongAdder();

    UpDownCounter(String name, String unit, String description, Map<String, String> attributes) {
        super(name, unit, description, attributes);
    }

    public void increment() {
        count.increment();
    }

    public void decrement() {
        count.decrement();
    }

    public void add(long amount) {
        count.add(amount);
    }

    public void subtract(long amount) {
        count.add(-amount);
    }

    @Override
    public long value() {
        return count.sum();
    }
}
